/*
 * bs-ui — Bootstrap 风格的 libGDX Scene2D UI 组件库
 * Copyright (c) 2026 bs-ui contributors
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Project home: https://github.com/authorZhao/bs-ui
 */

package cn.pingyuanren.bs.game;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import cn.pingyuanren.bs.demo.BsControlsTestScreen;
import cn.pingyuanren.bs.i18n.BsI18n;
import cn.pingyuanren.bs.ui.*;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;

/**
 * Bs 控件测试 App（V2：主题切换走 setScreen 重建）。
 *
 * <p><b>皮肤是代码建的</b>（2026-12-16，照 gdx-md 的做法，见 {@link MySkin}）：不调 {@code BsUI.init()}、不加载烘焙好的皮肤文件，
 * 字体从 TTF 按需增量生成（{@link BsFonts#incremental}，不用字符表），样式由 bs-ui 程序化生成。
 * 下面的 {@code charsPath()} 那几个是给"导出皮肤"的工具用的，启动的时候不读。</p>
 *
 * <p><b>资源生命周期</b>：</p>
 * <ul>
 *  <li>字体：{@link MySkin#font} 的缓存，几套皮肤共用，应用退出才放（{@link MySkin#disposeFonts()}）；{@link #fonts} 是同一批实例按名字的一份索引</li>
 *  <li>{@link #skin}：一套主题一份（三套启动时就都建好），切主题只是换一下当前指向</li>
 *  <li>{@link #overlayStage}：旋转器专用 stage，独立于 screen，切主题时也活着</li>
 * </ul>
 *
 * <p><b>主题切换流程</b>（{@link #applyTheme(BsTheme)}）：</p>
 * <ol>
 *   <li>显示旋转器 overlay</li>
 *   <li>下一帧（postRunnable）：当前皮肤换成新主题那套，新建 screen，game.setScreen（旧 screen 暂存）</li>
 *   <li>oldScreen.dispose()（释放 actor 对旧 drawable 的引用）</li>
 *   <li>隐藏旋转器</li>
 * </ol>
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public class BsControlsTestApp extends Game {

    private static final String SKIN_CP = "cn/pingyuanren/bs/ui/skin";
    private static final String TTF = SKIN_CP + "/LXGWWenKaiScreen.ttf";
    private static final String CHARS = SKIN_CP + "/chinese.txt";
    private static final String CHARS_COMMON = SKIN_CP + "/common.txt";

    /** 启动时建好的三套主题（登记的顺序：Light / Dark / Admin，当前主题缺省 Light）。 */
    private static final BsTheme[] THEMES = {BsLightTheme.INSTANCE, BsDarkTheme.INSTANCE, BsAdminTheme.INSTANCE};

    /** 导出皮肤时复用的 TTF 文件 classpath 路径。 */
    public String ttfPath() { return TTF; }
    /** 导出皮肤时复用的完整字符集（63197 字符，含生僻字）。 */
    public String charsPath() { return CHARS; }
    /** 导出皮肤时复用的精简字符集（32870 字符，8000+ 常用汉字 + ASCII）。 */
    public String charsPathCommon() { return CHARS_COMMON; }

    /**
     * 返回实际可用的字符集条目（显示名 → classpath 路径），按优先级排序。
     * 仅返回 classpath 里真实存在的文件，避免导出对话框暴露不存在的选项。
     */
    public java.util.List<String[]> availableCharsEntries() {
        java.util.List<String[]> entries = new java.util.ArrayList<>();
        if (Gdx.files.internal(CHARS_COMMON).exists()) {
            entries.add(new String[]{BsI18n.get("app.charset_common"), CHARS_COMMON});
        }
        if (Gdx.files.internal(CHARS).exists()) {
            entries.add(new String[]{BsI18n.get("app.charset_full"), CHARS});
        }
        return entries;
    }

    /**
     * 返回当前 skin 里真实存在的字号后缀（xs/sm/md/lg/xl/xxl）。
     * 用于导出对话框的「字号多选」：让用户只勾选确实存在的档位。
     *
     * @return 有序集合（按 xs→xxl 排序），元素形如 {@code "xs"}；空集合表示 skin 里没有任何 font-* 字体
     */
    public java.util.List<String> availableFontSizes() {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (skin == null) return out;
        String[] all = {"xs", "sm", "md", "lg", "xl", "xxl"};
        for (String s : all) {
            if (skin.has("font-" + s, BitmapFont.class)) out.add(s);
        }
        return out;
    }

    /**
     * 返回 skin 里 {@code default} 字体的实际字号（px）。
     * 用于导出对话框的「独立烘焙 default-font」：让用户改了默认字号代码后，
     * 导出端能正确生成 default-font 配置（不再写死复用 md）。
     * <p>默认返回 18（与 {@link MySkin#DEFAULT_SIZE} 一致）；改了默认字号的话，这儿也要跟着改。</p>
     */
    public int defaultFontSize() {
        return MySkin.DEFAULT_SIZE;
    }

    @Getter
    private Skin skin;

    /** 应用级字体池：名字（default / font-xs … font-xxl）→ 字体。里面是 {@link MySkin#font} 缓存里的同一批实例，跨主题共用。 */
    @Getter
    private final Map<String, BitmapFont> fonts = new HashMap<>();

    /** 当前主题（默认 Light）。 */
    @Getter
    private BsTheme currentTheme = BsLightTheme.INSTANCE;

    /** 字体加载完成回调（全部完成时触发）。 */
    public interface FontsReadyListener { void onFontsReady(); }
    private FontsReadyListener fontsReadyListener;
    public void setFontsReadyListener(FontsReadyListener l) { this.fontsReadyListener = l; }

    /** 已加载完成的字号数（业务方可轮询）。 */
    private volatile int loadedCount = 0;

    /** 旋转器专用 stage（独立于 screen，切主题时也活着）。 */
    private Stage overlayStage;
    /** 旋转器容器（显示/隐藏切换可见性）。 */
    private Table loadingOverlay;
    /** 是否正在切换主题（防止重入）。 */
    private boolean themeSwitching = false;

    @Override
    public void create() {
        BsI18n.addBundle("cn/pingyuanren/bs/demo/i18n/");
        BsI18n.init();
        log.info("BsControlsTestApp: 代码建皮肤——不加载烘焙好的皮肤文件，字体从 TTF 按需增量生成（不用字符表）");
        long t0 = System.currentTimeMillis();

        // ① default + 六档字号：都是增量的（MySkin.font），几套皮肤共用
        FileHandle ttf = Gdx.files.internal(TTF);
        fonts.put("default", MySkin.font(ttf, MySkin.DEFAULT_SIZE));
        for (int i = 0; i < MySkin.SIZE_KEYS.length; i++) {
            fonts.put("font-" + MySkin.SIZE_KEYS[i], MySkin.font(ttf, MySkin.SIZE_PX[i]));
        }
        loadedCount = MySkin.SIZE_KEYS.length;

        // ② Light / Dark / Admin：都是 MySkin.build 代码建的。Light 最先登记，成为当前皮肤
        for (BsTheme theme : THEMES) {
            BsUI.registerTheme(theme.name(), theme, MySkin.build(theme, ttf));
        }
        skin = BsUI.getSkin();
        log.info("{} 套皮肤建好，耗时 {}ms", THEMES.length, System.currentTimeMillis() - t0);

        // ③ 旋转器 overlay stage（独立）
        overlayStage = new Stage(new ScreenViewport(), new BsQuadBatch());
        buildLoadingOverlay();

        // ④ 立即进入测试台
        setScreen(new BsControlsTestScreen(this));

        // ⑤ 监听主题切换（外部调 BsUI.setTheme 时触发）
        BsUI.get().addOnThemeChangeListener(theme ->
                Gdx.app.postRunnable(() -> applyTheme(theme)));
    }

    // =================== 主题切换（核心） ===================

    /**
     * 切换主题：显示旋转器 → 用新主题建新 skin + 新 screen → 切转 → 清理旧。
     * <p>必须在 GL 线程调用（内部不再 postRunnable，调用方负责）。</p>
     */
    public synchronized void applyTheme(BsTheme theme) {
        if (themeSwitching) {
            log.warn("applyTheme 重入，忽略");
            return;
        }
        if (theme == currentTheme) {
            log.info("applyTheme 主题未变化，忽略");
            return;
        }
        themeSwitching = true;
        log.info("applyTheme: 开始切换 {} -> {}", currentTheme.name(), theme.name());

        // 1. 显示旋转器
        showLoadingOverlay(true);

        // 2. 下一帧执行实际切换（让旋转器先渲染一帧）
        Gdx.app.postRunnable(() -> {
            try {
                com.badlogic.gdx.Screen oldScreen = getScreen();

                // 3. 当前皮肤换成新主题那一套（启动时三套都建好了）+ 新 screen
                this.currentTheme = theme;
                this.skin = BsUI.getSkin();

                setScreen(new BsControlsTestScreen(this));

                // 5. 释放旧 screen（actor 释放对旧 drawable 的引用）
                if (oldScreen != null) {
                    try { oldScreen.dispose(); } catch (Throwable t) { log.warn("oldScreen dispose", t); }
                }



                log.info("applyTheme: 切换完成");
            } catch (Throwable t) {
                log.error("applyTheme 失败", t);
            } finally {
                // 8. 隐藏旋转器
                showLoadingOverlay(false);
                themeSwitching = false;
            }
        });
    }

    // =================== 旋转器 overlay ===================

    private void buildLoadingOverlay() {
        loadingOverlay = new Table();
        loadingOverlay.setFillParent(true);
        // 半透明遮罩
        loadingOverlay.setBackground(new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
                makeSolidTexture(new Color(0, 0, 0, 0.5f))));
        // "切换主题中..." + 旋转点
        Label label = new Label(BsI18n.get("app.switching_theme"), new Label.LabelStyle(
                fonts.get("default"), Color.WHITE));
        loadingOverlay.add(label).padBottom(20).row();
        // 旋转点（3 个圆点循环 alpha）
        Table dots = new Table();
        for (int i = 0; i < 3; i++) {
            Label dot = new Label("•", new Label.LabelStyle(fonts.get("font-xl"), Color.WHITE));
            dot.setName("dot-" + i);
            dots.add(dot).pad(4);
        }
        loadingOverlay.add(dots);
        loadingOverlay.setVisible(false);
        overlayStage.addActor(loadingOverlay);
    }

    private void showLoadingOverlay(boolean show) {
        if (loadingOverlay != null) loadingOverlay.setVisible(show);
    }

    private static Texture makeSolidTexture(Color color) {
        com.badlogic.gdx.graphics.Pixmap pix = new com.badlogic.gdx.graphics.Pixmap(4, 4,
                com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        pix.setColor(color);
        pix.fill();
        Texture tex = new Texture(pix);
        pix.dispose();
        return tex;
    }

    // =================== render / dispose ===================

    @Override
    public void render() {
        // 用当前主题 body 底色清屏（Light #F5F6F8 / Dark #212529），切换主题后基础色调自动变
        com.badlogic.gdx.utils.ScreenUtils.clear(cn.pingyuanren.bs.ui.BsTheme.bgBodyColor(), true);
        super.render();
        // 渲染旋转器 overlay（如果可见）
        if (overlayStage != null) {
            // 更新旋转点 alpha
            if (loadingOverlay != null && loadingOverlay.isVisible()) {
                float t = (System.currentTimeMillis() % 1500) / 1500f;  // 0~1 循环
                for (int i = 0; i < 3; i++) {
                    com.badlogic.gdx.scenes.scene2d.Actor dot = loadingOverlay.findActor("dot-" + i);
                    if (dot instanceof Label) {
                        float phase = (t * 3 + i) % 3;
                        float alpha = phase < 1 ? phase : (phase < 2 ? 1 : Math.max(0.2f, 1 - (phase - 2)));
                        ((Label) dot).getColor().a = alpha;
                    }
                }
            }
            overlayStage.act(Math.min(Gdx.graphics.getDeltaTime(), 1 / 30f));
            overlayStage.draw();
        }
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        if (overlayStage != null) overlayStage.getViewport().update(width, height, true);
    }

    public int getLoadedFontCount() { return loadedCount; }
    public boolean isAllFontsReady() { return loadedCount >= MySkin.SIZE_KEYS.length; }

    @Override
    public void dispose() {
        super.dispose();
        // 先放皮肤、再放字体：皮肤放的时候先把共用的字体从自己身上摘出去（MySkin.dispose），字体留到最后
        for (Skin s : BsUI.registeredSkins()) s.dispose();
        MySkin.disposeFonts();
        fonts.clear();
        if (overlayStage != null) overlayStage.dispose();
        BsUI.dispose();
    }
}
