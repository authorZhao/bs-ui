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

import cn.pingyuanren.bs.demo.BsControlsSkinScreen;
import cn.pingyuanren.bs.game.BsSkinApp;

/**
 * 网页字体版的启动器，演示<b>皮肤 / 主题</b>（{@link BsSkinApp}，和桌面 {@code BsSkinLauncher} 同一个应用）：
 * <b>字由浏览器画</b>，不带字体文件、不带 freetype.js。同一个入口出两种包（gradle 任务见 teavm/build.gradle）：
 * <ul>
 *   <li>散装的开发版：{@code ./gradlew :teavm:buildWebFont}（资源原样散列，改了即生效）；</li>
 *   <li>发布版：{@code ./gradlew :teavm:releasePak}——运行要用的资源全在一个 {@code assets.pak} 里，{@code app.wasm} 加密。</li>
 * </ul>
 *
 * <p><b>换演示的应用</b>（2026-12-17）：{@code -Pdemo=skin|winsettings|codeskin}，缺省 {@code skin} 就是这个；
 * 另外两个的入口是 {@link WinSettingsWebFontLauncher} 和 {@link CodeSkinWebFontLauncher}。资源包里带什么跟着应用走（teavm/build.gradle 的 packResources）。</p>
 *
 * <p><b>资源包</b>：{@link BsSkinApp} 自己 {@code create()} 的头一行先 {@code PakBootstrap.init()}——产物里有 {@code assets.pak}
 * 就挂上，包里有的路径走解密、其余照旧；没有（散装的开发版）它自己跳过。别的应用照这个抄：要在读任何资源之前调。</p>
 *
 * <p>别的工程不用 TTF 的时候把这个类和 {@link WebLaunch}、{@link cn.pingyuanren.teavm.font.BsJsGlyphRasterizer} 当样板
 * （四步见 {@code docs/web-fonts.md}）。</p>
 */
public class BsWebFontLauncher {
    /** 同桌面演示窗口（{@code BsSkinLauncher}）。 */
    public static final int WIN_W = BsControlsSkinScreen.WIN_W;
    public static final int WIN_H = BsControlsSkinScreen.WIN_H;

    public static void main(String[] args) {
        WebLaunch.webFont(new BsSkinApp(), WIN_W, WIN_H);
    }
}
