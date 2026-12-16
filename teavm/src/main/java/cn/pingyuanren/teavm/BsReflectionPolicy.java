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

import com.github.xpenatan.gdx.teavm.backends.shared.config.reflection.GdxReflectionHelper;
import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

/**
 * TeaVM 反射规则，经 {@code META-INF/services/org.teavm.extension.spi.reflection.ReflectionPolicy} 注册：
 * gdx-teavm 的默认集（scene2d / gdx 集合类）：名字查找 + 全部成员。
 * 外加以前 {@code TeaVMBuilder} 里点名要反射的三个类（FreeType 的两个 + 平台实现），照旧留着。
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public class BsReflectionPolicy extends SimpleReflectionPolicy {
    @Override
    protected void setup() {
        GdxReflectionHelper.applyDefaults(this::selectClasses);
        selectClass("com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator").foundByName();
        selectClass("com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator$FreeTypeFontParameter").foundByName();
        selectClass("cn.pingyuanren.teavm.platform.TeaVmPlatform").foundByName();
    }
}
