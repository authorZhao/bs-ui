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
 * 老的 TTF 版的启动器，演示 <b>Windows 设置</b>：皮肤从 TTF 增量生成、靠 freetype.js，资源散装
 * （{@code ./gradlew :teavm:buildRelease -Pdemo=winsettings}）。皮肤演示那一个还是 {@link TeaVMLauncher}。
 */
public class WinSettingsTtfLauncher {

    public static void main(String[] args) {
        WebLaunch.ttf(new WinSettingsApp(), WinSettingsWebFontLauncher.WIN_W, WinSettingsWebFontLauncher.WIN_H);
    }
}
