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

package cn.pingyuanren.bs.winsettings;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import cn.pingyuanren.bs.game.MySkin;
import cn.pingyuanren.bs.i18n.BsI18n;
import cn.pingyuanren.bs.ui.BsAdminTheme;
import cn.pingyuanren.bs.ui.BsDarkTheme;
import cn.pingyuanren.bs.ui.BsLightTheme;
import cn.pingyuanren.bs.ui.BsTheme;
import cn.pingyuanren.bs.ui.BsUI;
import lombok.extern.slf4j.Slf4j;

/**
 * Windows 设置（bs-ui 复刻）入口：代码建皮肤（{@link MySkin}）+ Dark 主题。
 *
 * <p>2026-12-16 起和别的演示一样不加载烘焙皮肤：字体从 TTF 按需增量生成（不用字符表），
 * 不调 {@code BsUI.init()}。网页字体版（{@code :teavm:releasePak -Pdemo=winsettings}，启动器 {@code WinSettingsWebFontLauncher}）
 * 上不带 TTF，字体是浏览器画的（{@link MySkin#font}）；彩色 emoji / 头像图集不在包里的时候退成文字 emoji、纯色圆。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public class WinSettingsApp extends Game {

    /** bs-ui 自带的那份 TTF（在 bs-assets-skin 里）。 */
    private static final String TTF = "cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf";

    @Override
    public void create() {
        // 资源 pak 加解密（要在读 TTF 之前；无 pak 时自动跳过，走明文 classpath）
        cn.pingyuanren.bs.res.PakBootstrap.init();

        // 三套主题的皮肤：都是 MySkin.build 代码建的
        FileHandle ttf = Gdx.files.internal(TTF);
        BsUI.registerTheme(BsLightTheme.INSTANCE.name(), BsLightTheme.INSTANCE, MySkin.build(BsLightTheme.INSTANCE, ttf));
        BsUI.registerTheme(BsDarkTheme.INSTANCE.name(), BsDarkTheme.INSTANCE, MySkin.build(BsDarkTheme.INSTANCE, ttf));
        BsUI.registerTheme(BsAdminTheme.INSTANCE.name(), BsAdminTheme.INSTANCE, MySkin.build(BsAdminTheme.INSTANCE, ttf));

        // 注册 winsettings 业务翻译包（core 自带的通用 key 之外，业务专属 key 在这里）
        BsI18n.addBundle("cn/pingyuanren/bs/demo/i18n/");
        BsI18n.init();                          // i18n：加载 core + demo 业务包，默认 zh_cn
        cn.pingyuanren.bs.ui.BsIcon.loadEmoji();      // 加载 emoji atlas（WinRow/NavItem 用彩色 emoji 替代文字 emoji）
        cn.pingyuanren.bs.ui.BsIcon.loadHeads();      // 加载头像 atlas（左导航栏默认头像）
        BsUI.setTheme(BsDarkTheme.INSTANCE);   // Win11 设置亮色风格
        setScreen(new WinSettingsScreen());
        // 主题切换（个性化卡「色彩模式」选亮/暗）→ 重建 screen，让所有 actor 用新 skin。
        // 重建时传入当前页 key，保持页面不跳回主页。
        BsUI.get().addOnThemeChangeListener(theme ->
                Gdx.app.postRunnable(() -> {
                    String key = (getScreen() instanceof WinSettingsScreen)
                            ? ((WinSettingsScreen) getScreen()).currentKey() : "home";
                    setScreen(new WinSettingsScreen(key));
                }));
        // 语言切换 → 同样重建 screen，让所有 actor 用新语言文案（仿主题切换）
        BsI18n.addListener(() -> Gdx.app.postRunnable(() -> {
            String key = (getScreen() instanceof WinSettingsScreen)
                    ? ((WinSettingsScreen) getScreen()).currentKey() : "home";
            setScreen(new WinSettingsScreen(key));
        }));
    }

    @Override
    public void dispose() {
        super.dispose();
        // 先放皮肤、再放字体：皮肤放的时候先把共用的字体从自己身上摘出去（MySkin.dispose），字体留到最后
        for (Skin s : BsUI.registeredSkins()) s.dispose();
        MySkin.disposeFonts();
        cn.pingyuanren.bs.ui.BsIcon.dispose();
        BsUI.dispose();
    }
}
