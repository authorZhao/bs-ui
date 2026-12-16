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

package cn.pingyuanren.bs.test;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import cn.pingyuanren.bs.common.PlatformStatic;
import cn.pingyuanren.bs.common.impl.DeskPlatform;
import cn.pingyuanren.bs.game.CodeSkinDemoApp;

/**
 * 「用代码建皮肤」示例的启动器（见 {@link CodeSkinDemoApp}）。
 * <p>用法（IDEA）：右键 Run；或命令行
 * {@code ./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher}。
 * 用系统里的字体：加 {@code -Ddemo.font=C:/Windows/Fonts/msyh.ttc}。</p>
 * @author authorZhao
 * @since 2026-12-16
 */
public class CodeSkinLauncher {

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("bs-ui：用代码建皮肤");
        config.setWindowedMode(720, 520);
        config.useVsync(true);
        config.setSamples(4);
        PlatformStatic.registerImpl(DeskPlatform.class);
        new Lwjgl3Application(new CodeSkinDemoApp(), config);
    }
}
