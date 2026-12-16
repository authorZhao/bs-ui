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

import cn.pingyuanren.bs.game.CodeSkinDemoApp;

/**
 * 网页字体版的启动器，跑「用代码建皮肤」那个最小示例（{@link CodeSkinDemoApp}，一个登录表单，和桌面 {@code CodeSkinLauncher}
 * 同一个应用；{@code docs/custom-skin-from-code.md} 讲的就是它）。字由浏览器画，不带字体文件、不带 freetype.js；
 * 发布包最小（约 1.1 MB，资源只有词表）。
 *
 * <p>和另外两个演示差一处：这个应用自己不挂资源包，由启动器挂（{@code WebLaunch.webFontWithPak}）。
 * 怎么选到它：{@code ./gradlew :teavm:releasePak -Pdemo=codeskin}。只有网页字体版，没有 TTF 版（它演示的就是不带字体）。</p>
 */
public class CodeSkinWebFontLauncher {
    /** 同桌面演示窗口（{@code CodeSkinLauncher}）。 */
    public static final int WIN_W = 720;
    public static final int WIN_H = 520;

    public static void main(String[] args) {
        WebLaunch.webFontWithPak(new CodeSkinDemoApp(), WIN_W, WIN_H);
    }
}
