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
package cn.pingyuanren.teavm;

import cn.pingyuanren.bs.common.PlatformStatic;
import cn.pingyuanren.bs.game.CodeSkinDemoApp;
import cn.pingyuanren.teavm.font.BsJsGlyphRasterizer;
import cn.pingyuanren.teavm.platform.TeaVmPlatform;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplication;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplicationConfiguration;

/**
 * 网页字体版的启动器（2026-12-16）：<b>不带字体文件、不带 freetype.js</b>，字由浏览器画。
 * 同一个演示应用（{@link CodeSkinDemoApp}）在网页上跑，{@code BsCodeSkin.build(主题)} 不给字体——
 * 和 {@link TeaVMLauncher}（皮肤从 TTF 增量生成，靠 freetype.js）是两条并行的路，别的工程照这个抄。
 *
 * <p>和 {@link TeaVMLauncher} 只差三处：登记浏览器光栅器（{@link BsJsGlyphRasterizer#register()}）、
 * 不在启动前加载 freetype.js、打包的时候不带皮肤目录（{@code TeaVMBuilder} 的 {@code webfont} 参数）。</p>
 *
 * <p>构建：{@code ./gradlew :teavm:buildWebFont}（产出 build/dist/webapp）；{@code :teavm:runWebFont} 起 Jetty 边看边改。</p>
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
        new WebApplication(new CodeSkinDemoApp(), config);
    }

    private static void registerPlatform() {
        // 直接 new 实例注入，绕开反射 —— TeaVM wasm-gc 下 Class.getConstructors()[0].newInstance() 会 array index out of bounds。
        PlatformStatic.registerInstance(new TeaVmPlatform());
    }
}
