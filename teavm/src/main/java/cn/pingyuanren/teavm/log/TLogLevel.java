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

package cn.pingyuanren.teavm.log;

/**
 * Web 端日志级别，来源见 {@link TLoggerFactory#level()}。
 * <p>{@code value} 同 slf4j 的数值（TRACE 0 … ERROR 40），{@link TConsoleLogger} 用。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public enum TLogLevel {
    TRACE(0),
    DEBUG(10),
    INFO(20),
    WARN(30),
    ERROR(40);

    public final int value;

    TLogLevel(int value) {
        this.value = value;
    }

    /** 大小写不敏感；认不出来（含 null）给默认值。 */
    public static TLogLevel parse(String text, TLogLevel fallback) {
        if (text != null) {
            String t = text.trim();
            for (TLogLevel level : values()) {
                if (level.name().equalsIgnoreCase(t)) return level;
            }
        }
        return fallback;
    }
}
