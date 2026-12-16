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

import org.teavm.extension.spi.substitution.SimpleSubstitutionPolicy;
import org.teavm.extension.spi.substitution.SubstitutionSink;

/**
 * Web 端类替换，经 {@code META-INF/services/org.teavm.extension.spi.substitution.SubstitutionPolicy} 注册
 * （同 gdx-md 的 {@code MdSubstitutionPolicy}）。
 * <ul>
 *   <li>{@code org.slf4j.LoggerFactory} → {@code log.TLoggerFactory}（官方的要走 ServiceLoader 找 provider，
 *       TeaVM 类库没有；Logger 等其余 API 用真 slf4j-api，只换这一个类）</li>
 * </ul>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public class BsSubstitutionPolicy extends SimpleSubstitutionPolicy {
    @Override
    public void contribute(SubstitutionSink sink) {
        sink.selectClasses(named("org.slf4j.LoggerFactory"))
                .replacePackage("org.slf4j", "cn.pingyuanren.teavm.log")
                .simpleNamePrefix("T");
    }
}
