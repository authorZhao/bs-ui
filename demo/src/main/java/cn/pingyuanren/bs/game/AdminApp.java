/*
 * bs-ui — Bootstrap 风格的 libGDX Scene2D UI 组件库
 * Copyright (c) 2026 bs-ui contributors
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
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
import cn.pingyuanren.bs.admin.AdminLoginScreen;
import cn.pingyuanren.bs.ui.BsAdminTheme;
import cn.pingyuanren.bs.ui.BsDarkTheme;
import cn.pingyuanren.bs.ui.BsLightTheme;
import cn.pingyuanren.bs.ui.BsQuadBatch;
import cn.pingyuanren.bs.ui.BsTheme;
import cn.pingyuanren.bs.ui.BsUI;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * Admin 模板入口 App，骨架同 {@link BsSkinApp}：代码建皮肤（{@link MySkin}）、主题切换、applyTheme 重建 screen，
 * 唯一差别是进入 {@link AdminLoginScreen} 而非 BsControlsSkinScreen。
 *
 * <p><b>皮肤是代码建的</b>（2026-12-16，照 gdx-md 的做法）：不调 {@code BsUI.init()}、不加载烘焙好的皮肤文件，
 * 字体从 TTF 按需增量生成（不用字符表）。{@code charsPath()} 那几个是给"导出皮肤"的工具用的，启动的时候不读。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public class AdminApp extends Game {

    private static final String SKIN_CP = "cn/pingyuanren/bs/ui/skin";
    private static final String TTF = SKIN_CP + "/LXGWWenKaiScreen.ttf";
    private static final String CHARS = SKIN_CP + "/chinese.txt";
    private static final String CHARS_COMMON = SKIN_CP + "/common.txt";

    /** 启动时建好的三套主题（登记的顺序：Light / Dark / Admin；当前主题另见 {@link #currentTheme}）。 */
    private static final BsTheme[] THEMES = {BsLightTheme.INSTANCE, BsDarkTheme.INSTANCE, BsAdminTheme.INSTANCE};

    /** 导出皮肤时复用的 TTF 文件 classpath 路径。 */
    public String ttfPath() { return TTF; }
    /** 导出皮肤时复用的完整字符集（含生僻字）。 */
    public String charsPath() { return CHARS; }
    /** 导出皮肤时复用的精简字符集（8000+ 常用汉字 + ASCII）。 */
    public String charsPathCommon() { return CHARS_COMMON; }

    /**
     * 返回实际可用的字符集条目（显示名 → classpath 路径），按优先级排序。
     * 仅返回 classpath 里真实存在的文件，避免导出对话框暴露不存在的选项。
     */
    public java.util.List<String[]> availableCharsEntries() {
        java.util.List<String[]> entries = new java.util.ArrayList<>();
        if (Gdx.files.internal(CHARS_COMMON).exists()) {
            entries.add(new String[]{"精简字符集 (common.txt)", CHARS_COMMON});
        }
        if (Gdx.files.internal(CHARS).exists()) {
            entries.add(new String[]{"完整字符集 (chinese.txt)", CHARS});
        }
        return entries;
    }

    @Getter
    private Skin skin;

    /** 当前主题（默认 Admin）。 */
    @Getter
    private BsTheme currentTheme = BsAdminTheme.INSTANCE;

    public interface FontsReadyListener { void onFontsReady(); }
    private FontsReadyListener fontsReadyListener;
    public void setFontsReadyListener(FontsReadyListener l) { this.fontsReadyListener = l; }

    private volatile int loadedCount = 0;

    private Stage overlayStage;
    private Table loadingOverlay;
    private boolean themeSwitching = false;

    @Override
    public void create() {
        long t0 = System.currentTimeMillis();
        log.info("AdminApp: 代码建皮肤——不加载烘焙好的皮肤文件，字体从 TTF 按需增量生成");

        // 三套主题的皮肤：都是 MySkin.build 代码建的，字体共用 MySkin 里那一份缓存
        FileHandle ttf = Gdx.files.internal(TTF);
        for (BsTheme theme : THEMES) {
            BsUI.registerTheme(theme.name(), theme, MySkin.build(theme, ttf));
        }
        loadedCount = MySkin.SIZE_KEYS.length;

        // 当前主题：缺省 Admin。登记的第一套是 Light（BsUI 把它当当前），所以切一下；这会儿还没有监听器，不会重建界面
        BsUI.setTheme(currentTheme);
        skin = BsUI.getSkin();
        log.info("{} 套皮肤建好，耗时 {}ms", THEMES.length, System.currentTimeMillis() - t0);

        overlayStage = new Stage(new ScreenViewport(), new BsQuadBatch());
        buildLoadingOverlay();

        // 进入登录页（与 BsSkinApp 的唯一差别）
        setScreen(new AdminLoginScreen(this));

        BsUI.get().addOnThemeChangeListener(theme ->
                Gdx.app.postRunnable(() -> applyTheme(theme)));
    }

    /** 主题切换：重建 screen。必须在 GL 线程调用。 */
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

        showLoadingOverlay(true);

        Gdx.app.postRunnable(() -> {
            try {
                com.badlogic.gdx.Screen oldScreen = getScreen();

                // 当前皮肤换成新主题那一套（启动时三套都建好了，各档字体都在里面）
                this.currentTheme = theme;
                this.skin = BsUI.getSkin();

                // 切换后根据登录态决定进入哪个 screen
                com.badlogic.gdx.Screen next = cn.pingyuanren.bs.admin.AdminContext.get().isLogged()
                        ? new cn.pingyuanren.bs.admin.BsAdminShell(this)
                        : new AdminLoginScreen(this);
                setScreen(next);

                if (oldScreen != null) {
                    try { oldScreen.dispose(); } catch (Throwable t) { log.warn("oldScreen dispose", t); }
                }

                log.info("applyTheme: 切换完成");
            } catch (Throwable t) {
                log.error("applyTheme 失败", t);
            } finally {
                showLoadingOverlay(false);
                themeSwitching = false;
            }
        });
    }

    private void buildLoadingOverlay() {
        FileHandle ttf = Gdx.files.internal(TTF);
        loadingOverlay = new Table();
        loadingOverlay.setFillParent(true);
        loadingOverlay.setBackground(new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
                makeSolidTexture(new Color(0, 0, 0, 0.5f))));
        Label label = new Label("正在切换主题", new Label.LabelStyle(
                MySkin.font(ttf, MySkin.DEFAULT_SIZE), Color.WHITE));
        loadingOverlay.add(label).padBottom(20).row();
        Table dots = new Table();
        for (int i = 0; i < 3; i++) {
            Label dot = new Label("•", new Label.LabelStyle(MySkin.font(ttf, 32), Color.WHITE));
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

    @Override
    public void render() {
        // 用当前主题 body 底色清屏，不同主题基础色调自动变
        com.badlogic.gdx.utils.ScreenUtils.clear(cn.pingyuanren.bs.ui.BsTheme.bgBodyColor(), true);
        super.render();
        if (overlayStage != null) {
            if (loadingOverlay != null && loadingOverlay.isVisible()) {
                float t = (System.currentTimeMillis() % 1500) / 1500f;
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
        cn.pingyuanren.bs.ui.BsIcon.dispose();
        if (overlayStage != null) overlayStage.dispose();
        BsUI.dispose();
    }
}
