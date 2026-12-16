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
import cn.pingyuanren.bs.game.CodeSkinDemoApp;
import cn.pingyuanren.bs.res.PakBootstrap;
import cn.pingyuanren.teavm.font.BsJsGlyphRasterizer;
import cn.pingyuanren.teavm.platform.TeaVmPlatform;
import com.badlogic.gdx.ApplicationListener;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplication;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplicationConfiguration;

/**
 * 网页字体版的启动器（2026-12-16）：<b>字由浏览器画</b>，不带字体文件、不带 freetype.js。
 * 同一个演示应用（{@link CodeSkinDemoApp}）在网页上跑，{@code BsCodeSkin.build(主题)} 不给字体——别的工程照这个抄
 * （四步见 {@code docs/web-fonts.md}）。
 *
 * <p>和 {@link TeaVMLauncher}（老的 TTF 版：皮肤从 TTF 增量生成，靠 freetype.js）只差两处：登记浏览器光栅器
 * （{@link BsJsGlyphRasterizer#register()}）、不在启动前加载 freetype.js。</p>
 *
 * <p><b>资源包</b>（2026-12-17）：应用 {@code create()} 的头一行先 {@link PakBootstrap#init()}——产物里有 {@code assets.pak}
 * （发布版 {@code ./gradlew :teavm:releasePak}：词表和 libGDX 自带的资源全在里头）就挂上，包里有的路径走解密、其余照旧；
 * 没有（散装的开发版 {@code :teavm:buildWebFont}）它自己跳过。</p>
 */
public class BsWebFontLauncher {
    /** 同桌面演示窗口（{@code CodeSkinLauncher}）。 */
    public static final int WIN_W = 720;
    public static final int WIN_H = 520;

    public static void main(String[] args) {
        WebApplicationConfiguration config = new WebApplicationConfiguration("canvas");
        config.width = WIN_W;
        config.height = WIN_H;
        // 不加载 freetype.js：字体不走 FreeType
        registerPlatform();
        // 字体：浏览器画（系统字体栈）。登记了以后 BsCodeSkin.build(主题) 不给字体，用的就是它
        BsJsGlyphRasterizer.register();
        new WebApplication(new WithPak(new CodeSkinDemoApp()), config);
    }

    /** 挂上资源包再交给应用（得在任何资源加载之前）。 */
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

    private static void registerPlatform() {
        // 直接 new 实例注入，绕开反射 —— TeaVM wasm-gc 下 Class.getConstructors()[0].newInstance() 会 array index out of bounds。
        PlatformStatic.registerInstance(new TeaVmPlatform());
    }
}
