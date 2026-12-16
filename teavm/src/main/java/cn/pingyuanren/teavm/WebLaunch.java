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

package cn.pingyuanren.teavm;

import cn.pingyuanren.bs.common.PlatformStatic;
import cn.pingyuanren.bs.res.PakBootstrap;
import cn.pingyuanren.teavm.font.BsJsGlyphRasterizer;
import cn.pingyuanren.teavm.ime.BsJsImeBridge;
import cn.pingyuanren.teavm.platform.TeaVmPlatform;
import com.badlogic.gdx.ApplicationListener;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplication;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplicationConfiguration;

/**
 * 网页启动器的公共部分（2026-12-17）：登记平台、按字体来源起 {@link WebApplication}。
 * 一个演示应用两个入口类（各是一个十几行的 {@code main}）：网页字体版一个、老的 TTF 版一个——TeaVM 不认反射，
 * 演示哪个应用只能靠"入口类是哪一个"来选（gradle {@code -Pdemo=…} → {@code TeaVMBuilder} 挑入口类）。
 *
 * @author authorZhao
 * @since 2026-12-17
 */
final class WebLaunch {

    private WebLaunch() {}

    /**
     * 网页字体版（散装的开发版和发布版 pak 都是它）：<b>字由浏览器画</b>，不带字体文件、不带 freetype.js。
     * 登记了浏览器光栅器以后，{@code MySkin.build(主题, ttf)} / {@code BsCodeSkin.build(主题)} 用的就是它。
     * 发布版的资源包由应用自己挂（{@code create()} 的头一行 {@code PakBootstrap.init()}，比如 {@code BsSkinApp} / {@code WinSettingsApp}）；
     * 不自己挂的应用用 {@link #webFontWithPak}。
     */
    static void webFont(ApplicationListener app, int width, int height) {
        start(app, width, height, false, false);
    }

    /** 同 {@link #webFont}，只是资源包由启动器先挂上再交给应用（得在任何资源加载之前）。 */
    static void webFontWithPak(ApplicationListener app, int width, int height) {
        start(app, width, height, false, true);
    }

    /** 老的 TTF 版：皮肤从 TTF 增量生成，靠 freetype.js（应用起来之前先把它加载进来）。 */
    static void ttf(ApplicationListener app, int width, int height) {
        start(app, width, height, true, false);
    }

    private static void start(ApplicationListener app, int width, int height, boolean freetype, boolean pak) {
        WebApplicationConfiguration config = new WebApplicationConfiguration("canvas");
        config.width = width;
        config.height = height;
        if (freetype) {
            config.preloadListener = assetLoader -> assetLoader.loadScript("freetype.js");
        }
        // 直接 new 实例注入，绕开反射 —— TeaVM wasm-gc 下 Class.getConstructors()[0].newInstance() 会 array index out of bounds。
        PlatformStatic.registerInstance(new TeaVmPlatform());
        if (!freetype) {
            // 字体：浏览器画（系统字体栈）
            BsJsGlyphRasterizer.register();
        }
        // 输入法：隐藏的 textarea 顶替 canvas 当输入法目标，文字框里能输中文（canvas 得叫 "canvas"）
        BsJsImeBridge.register();
        new WebApplication(pak ? new WithPak(app) : app, config);
    }

    /** 挂上资源包再交给应用：产物里有 assets.pak 就挂上，没有（散装的开发版）它自己跳过。 */
    private static final class WithPak implements ApplicationListener {
        private final ApplicationListener app;

        WithPak(ApplicationListener app) {
            this.app = app;
        }

        @Override
        public void create() {
            PakBootstrap.init();
            app.create();
        }

        @Override
        public void resize(int width, int height) {
            app.resize(width, height);
        }

        @Override
        public void render() {
            app.render();
        }

        @Override
        public void pause() {
            app.pause();
        }

        @Override
        public void resume() {
            app.resume();
        }

        @Override
        public void dispose() {
            app.dispose();
        }
    }
}
