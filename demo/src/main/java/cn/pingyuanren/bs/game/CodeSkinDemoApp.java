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

import cn.pingyuanren.bs.ui.BsButton;
import cn.pingyuanren.bs.ui.BsCheckBox;
import cn.pingyuanren.bs.ui.BsCodeSkin;
import cn.pingyuanren.bs.ui.BsDarkTheme;
import cn.pingyuanren.bs.ui.BsFonts;
import cn.pingyuanren.bs.ui.BsLightTheme;
import cn.pingyuanren.bs.ui.BsSwitch;
import cn.pingyuanren.bs.ui.BsTextField;
import cn.pingyuanren.bs.ui.BsTheme;
import cn.pingyuanren.bs.ui.BsUI;
import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

/**
 * 「用代码建皮肤」的完整示例（2026-12-16，照 gdx-md 的做法）：一个小窗口，一个登录表单，一个切主题的开关。
 *
 * <p>三样东西，缺一不可：</p>
 * <ol>
 *   <li><b>字体</b>：给一份 TTF 就从它按需增量生成（随包带的、系统里的都行，<b>不用给字符表</b>）；<b>不给</b>就用平台字体
 *       ——网页上是浏览器字体（{@code ./gradlew :teavm:buildWebFont -Pdemo=codeskin}），桌面上是 bs-ui 自带的那份、或者启动器登记的光栅器
 *       （{@code AwtFontLauncher}）。窗口第二行写着实际用的是哪个。</li>
 *   <li><b>皮肤</b>：{@link BsCodeSkin#build}——字体放进皮肤，再让 {@code BsSkinFactory.augmentWithBsStyles} 把组件样式程序化生成出来。
 *       不调 {@code BsUI.init()}，不加载烘焙好的皮肤文件。</li>
 *   <li><b>登记</b>：{@code BsUI.registerTheme(...)}。组件照常从 {@code BsUI.getSkin()} 取皮肤，别的都不用改。</li>
 * </ol>
 *
 * <p>启动：桌面 {@code ./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher}（缺省不给字体，退到 bs-ui 自带的 TTF；
 * 用系统里的字体：加 {@code -Ddemo.font=C:/Windows/Fonts/msyh.ttc}）；不给字体、连字体文件都不读：
 * {@code -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher}；网页（浏览器字体、不带字体文件）：{@code ./gradlew :teavm:buildWebFont -Pdemo=codeskin}
 * （网页包缺省跑的是皮肤 / 主题演示，{@code -Pdemo=codeskin} 才是这个最小示例）。
 * 完整讲解见 {@code docs/custom-skin-from-code.md}、{@code docs/web-fonts.md}。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public class CodeSkinDemoApp extends Game {

    /**
     * 字体文件：启动参数 {@code -Ddemo.font=<文件>} 给了，就从它按需增量生成；不给（缺省）就是 null——
     * 皮肤用平台字体（{@code BsCodeSkin.build(主题)}）。
     */
    public static final String FONT = System.getProperty("demo.font");

    /** 这次启动用的字体文件（{@link #FONT} 给了才有）；null = 不给，走平台字体。 */
    private static FileHandle ttf;

    @Override
    public void create() {
        // ① 字体：给了就用它（随包带的走 internal，本地的（带盘符 / 以 / 开头的绝对路径）走 absolute）。不给就是 null
        ttf = null;
        if (FONT != null && !FONT.isBlank()) {
            ttf = FONT.matches("^[A-Za-z]:.*|^/.*") ? Gdx.files.absolute(FONT) : Gdx.files.internal(FONT);
        }

        // ② 每套主题建一份皮肤，登记进 BsUI。最先登记的那套自动成为当前主题
        BsUI.registerTheme(BsLightTheme.INSTANCE.name(), BsLightTheme.INSTANCE, build(BsLightTheme.INSTANCE, ttf));
        BsUI.registerTheme(BsDarkTheme.INSTANCE.name(), BsDarkTheme.INSTANCE, build(BsDarkTheme.INSTANCE, ttf));

        // ③ 切主题的时候重建界面：皮肤换了，旧界面上的 actor 还指着旧皮肤那批样式
        BsUI.get().addOnThemeChangeListener(theme -> Gdx.app.postRunnable(() -> setScreen(new DemoScreen())));

        setScreen(new DemoScreen());
    }

    /** 一套主题的皮肤：给了字体文件就从它生成，不给就走平台字体。 */
    private static BsCodeSkin build(BsTheme theme, FileHandle ttf) {
        return ttf == null ? BsCodeSkin.build(theme) : BsCodeSkin.build(theme, ttf);
    }

    /** 现在字体从哪儿来（窗口上那一行说明用）。 */
    private static String fontSource(FileHandle ttf) {
        return ttf == null ? BsFonts.platformFonts().name() : "TTF " + ttf.path();
    }

    @Override
    public void dispose() {
        super.dispose();
        // 先放皮肤（共用的字体它会先从自己身上摘出去），再放字体，最后清全局状态
        for (Skin s : BsUI.registeredSkins()) s.dispose();
        BsCodeSkin.disposeFonts();
        BsUI.dispose();
    }

    /** 一屏：标题 + 登录表单 + 按钮 + 切主题的开关。每回切主题都新建一份。 */
    private final class DemoScreen implements Screen {
        private final Skin skin = BsUI.getSkin();
        private final Stage stage = BsUI.newStage(new ScreenViewport());

        DemoScreen() {
            Table root = new Table();
            root.setFillParent(true);
            root.pad(28);
            root.left().top();
            stage.addActor(root);

            root.add(new Label("用代码建的皮肤", style("font-xxl", "bs-text-primary"))).row();
            // 这一行会很长（网页字体那一串字体栈有一百多个字符）：折行、占满一栏，不然整栏被它撑宽、上面的标题都挤到右边去了
            Label about = new Label("字体：" + fontSource(ttf) + "。用到哪个字才画，不用给字符表。",
                    style("font-md", "bs-text-secondary"));
            about.setWrap(true);
            root.add(about).growX().padTop(8).row();

            // 表单：两行输入
            Table form = new Table();
            form.left();
            form.add(new Label("用户名", style("font-md", "bs-text-primary"))).padBottom(4).row();
            BsTextField user = new BsTextField("", skin);
            form.add(user).width(280).row();
            form.add(new Label("密码", style("font-md", "bs-text-primary"))).padTop(10).padBottom(4).row();
            form.add(new BsTextField("", skin)).width(280).row();
            form.add(new BsCheckBox("记住我", skin)).padTop(10).row();
            root.add(form).left().padTop(20).row();     // 这几行都靠左：上面那行说明折行以后整栏有窗口那么宽，不写 left 就居中了

            // 按钮
            Table buttons = new Table();
            buttons.add(new BsButton("确定", skin,
                    BsButton.Variant.PRIMARY, BsButton.Style.SOLID, BsButton.Size.MD)).padRight(8);
            buttons.add(new BsButton("取消", skin,
                    BsButton.Variant.SECONDARY, BsButton.Style.OUTLINE, BsButton.Size.MD));
            root.add(buttons).left().padTop(16).row();

            // 切主题：开关变了就 BsUI.setTheme，界面由上面登记的监听器重建
            BsTheme now = BsUI.currentTheme();
            BsSwitch dark = new BsSwitch(skin).setLabel("深色主题");
            dark.setChecked(now.isDark());
            dark.setOnChange(on -> {
                BsTheme next = on ? BsDarkTheme.INSTANCE : BsLightTheme.INSTANCE;
                if (next != BsUI.currentTheme()) BsUI.setTheme(next);
            });
            root.add(dark).left().padTop(20).row();

            Gdx.input.setInputProcessor(stage);
        }

        /** 一个文字样式：皮肤里某一档字体 + 皮肤里的某个颜色。 */
        private Label.LabelStyle style(String fontKey, String colorKey) {
            return new Label.LabelStyle(skin.get(fontKey, BitmapFont.class), skin.getColor(colorKey));
        }

        @Override
        public void show() {
            Gdx.input.setInputProcessor(stage);
        }

        @Override
        public void resize(int width, int height) {
            stage.getViewport().update(width, height, true);
        }

        @Override
        public void render(float delta) {
            ScreenUtils.clear(skin.getColor("bs-bg-body"), true);     // 当前主题的页面底色
            stage.act(Math.min(delta, 1 / 30f));
            stage.draw();
        }

        private boolean released;

        /** 放这一屏的 stage。换主题、退出各会调一回，只放一次。 */
        private void release() {
            if (released) return;
            released = true;
            stage.dispose();
        }

        @Override
        public void hide() {
            release();                // 换主题的时候旧界面整个不要了
        }

        @Override
        public void pause() { }

        @Override
        public void resume() { }

        @Override
        public void dispose() {
            release();
        }
    }
}
