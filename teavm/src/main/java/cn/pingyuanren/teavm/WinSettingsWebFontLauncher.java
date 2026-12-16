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

import cn.pingyuanren.bs.winsettings.WinSettingsApp;

/**
 * 网页字体版的启动器，演示<b>Windows 设置</b>（{@link WinSettingsApp}，和桌面 {@code WinSettingsLauncher} 同一个应用）：
 * 字由浏览器画，不带字体文件、不带 freetype.js。和 {@link BsWebFontLauncher} 只差启动的应用和窗口大小。
 *
 * <p>怎么选到它：{@code ./gradlew :teavm:releasePak -Pdemo=winsettings}（要长期换，改 teavm/build.gradle 里 {@code demo}
 * 那一行的默认值）。发布包里带不带彩色 emoji 图集也是那边定。</p>
 */
public class WinSettingsWebFontLauncher {
    /** 同桌面演示窗口（{@code WinSettingsLauncher}）。 */
    public static final int WIN_W = 1100;
    public static final int WIN_H = 720;

    public static void main(String[] args) {
        WebLaunch.webFont(new WinSettingsApp(), WIN_W, WIN_H);
    }
}
