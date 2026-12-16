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

import org.slf4j.Logger;
import org.slf4j.Marker;
import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.MessageFormatter;

/**
 * TeaVM 下的 slf4j 控制台实现（同 gdx-md 的 {@code TConsoleLogger}）：{@code info} 及以下走 System.out，
 * {@code warn} / {@code error} 走 System.err——浏览器里就是 console.log / console.error。
 * <p>不读配置、不开线程；门槛 = {@link TLoggerFactory#level()}（低于门槛的在格式化之前就丢掉），
 * 格式化走真 slf4j 的 {@link MessageFormatter}。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public class TConsoleLogger implements Logger {

    private static final int THRESHOLD = TLoggerFactory.level().value;

    private final String name;

    public TConsoleLogger(String name) {
        this.name = name == null ? "null" : name;
    }

    @Override
    public String getName() {
        return name;
    }

    // ---- trace ----
    @Override public boolean isTraceEnabled() { return THRESHOLD <= TLogLevel.TRACE.value; }
    @Override public void trace(String msg) { out(TLogLevel.TRACE, msg, null); }
    @Override public void trace(String format, Object arg) { if (isTraceEnabled()) out(TLogLevel.TRACE, fmt(format, arg)); }
    @Override public void trace(String format, Object arg1, Object arg2) { if (isTraceEnabled()) out(TLogLevel.TRACE, fmt(format, arg1, arg2)); }
    @Override public void trace(String format, Object... arguments) { if (isTraceEnabled()) out(TLogLevel.TRACE, fmt(format, arguments)); }
    @Override public void trace(String msg, Throwable t) { out(TLogLevel.TRACE, msg, t); }
    @Override public boolean isTraceEnabled(Marker marker) { return isTraceEnabled(); }
    @Override public void trace(Marker marker, String msg) { out(TLogLevel.TRACE, msg, null); }
    @Override public void trace(Marker marker, String format, Object arg) { trace(format, arg); }
    @Override public void trace(Marker marker, String format, Object arg1, Object arg2) { trace(format, arg1, arg2); }
    @Override public void trace(Marker marker, String format, Object... argArray) { trace(format, argArray); }
    @Override public void trace(Marker marker, String msg, Throwable t) { out(TLogLevel.TRACE, msg, t); }

    // ---- debug ----
    @Override public boolean isDebugEnabled() { return THRESHOLD <= TLogLevel.DEBUG.value; }
    @Override public void debug(String msg) { out(TLogLevel.DEBUG, msg, null); }
    @Override public void debug(String format, Object arg) { if (isDebugEnabled()) out(TLogLevel.DEBUG, fmt(format, arg)); }
    @Override public void debug(String format, Object arg1, Object arg2) { if (isDebugEnabled()) out(TLogLevel.DEBUG, fmt(format, arg1, arg2)); }
    @Override public void debug(String format, Object... arguments) { if (isDebugEnabled()) out(TLogLevel.DEBUG, fmt(format, arguments)); }
    @Override public void debug(String msg, Throwable t) { out(TLogLevel.DEBUG, msg, t); }
    @Override public boolean isDebugEnabled(Marker marker) { return isDebugEnabled(); }
    @Override public void debug(Marker marker, String msg) { out(TLogLevel.DEBUG, msg, null); }
    @Override public void debug(Marker marker, String format, Object arg) { debug(format, arg); }
    @Override public void debug(Marker marker, String format, Object arg1, Object arg2) { debug(format, arg1, arg2); }
    @Override public void debug(Marker marker, String format, Object... argArray) { debug(format, argArray); }
    @Override public void debug(Marker marker, String msg, Throwable t) { out(TLogLevel.DEBUG, msg, t); }

    // ---- info ----
    @Override public boolean isInfoEnabled() { return THRESHOLD <= TLogLevel.INFO.value; }
    @Override public void info(String msg) { out(TLogLevel.INFO, msg, null); }
    @Override public void info(String format, Object arg) { if (isInfoEnabled()) out(TLogLevel.INFO, fmt(format, arg)); }
    @Override public void info(String format, Object arg1, Object arg2) { if (isInfoEnabled()) out(TLogLevel.INFO, fmt(format, arg1, arg2)); }
    @Override public void info(String format, Object... arguments) { if (isInfoEnabled()) out(TLogLevel.INFO, fmt(format, arguments)); }
    @Override public void info(String msg, Throwable t) { out(TLogLevel.INFO, msg, t); }
    @Override public boolean isInfoEnabled(Marker marker) { return isInfoEnabled(); }
    @Override public void info(Marker marker, String msg) { out(TLogLevel.INFO, msg, null); }
    @Override public void info(Marker marker, String format, Object arg) { info(format, arg); }
    @Override public void info(Marker marker, String format, Object arg1, Object arg2) { info(format, arg1, arg2); }
    @Override public void info(Marker marker, String format, Object... argArray) { info(format, argArray); }
    @Override public void info(Marker marker, String msg, Throwable t) { out(TLogLevel.INFO, msg, t); }

    // ---- warn ----
    @Override public boolean isWarnEnabled() { return THRESHOLD <= TLogLevel.WARN.value; }
    @Override public void warn(String msg) { err(TLogLevel.WARN, msg, null); }
    @Override public void warn(String format, Object arg) { if (isWarnEnabled()) err(TLogLevel.WARN, fmt(format, arg)); }
    @Override public void warn(String format, Object... arguments) { if (isWarnEnabled()) err(TLogLevel.WARN, fmt(format, arguments)); }
    @Override public void warn(String format, Object arg1, Object arg2) { if (isWarnEnabled()) err(TLogLevel.WARN, fmt(format, arg1, arg2)); }
    @Override public void warn(String msg, Throwable t) { err(TLogLevel.WARN, msg, t); }
    @Override public boolean isWarnEnabled(Marker marker) { return isWarnEnabled(); }
    @Override public void warn(Marker marker, String msg) { err(TLogLevel.WARN, msg, null); }
    @Override public void warn(Marker marker, String format, Object arg) { warn(format, arg); }
    @Override public void warn(Marker marker, String format, Object arg1, Object arg2) { warn(format, arg1, arg2); }
    @Override public void warn(Marker marker, String format, Object... argArray) { warn(format, argArray); }
    @Override public void warn(Marker marker, String msg, Throwable t) { err(TLogLevel.WARN, msg, t); }

    // ---- error ----
    @Override public boolean isErrorEnabled() { return THRESHOLD <= TLogLevel.ERROR.value; }
    @Override public void error(String msg) { err(TLogLevel.ERROR, msg, null); }
    @Override public void error(String format, Object arg) { if (isErrorEnabled()) err(TLogLevel.ERROR, fmt(format, arg)); }
    @Override public void error(String format, Object arg1, Object arg2) { if (isErrorEnabled()) err(TLogLevel.ERROR, fmt(format, arg1, arg2)); }
    @Override public void error(String format, Object... arguments) { if (isErrorEnabled()) err(TLogLevel.ERROR, fmt(format, arguments)); }
    @Override public void error(String msg, Throwable t) { err(TLogLevel.ERROR, msg, t); }
    @Override public boolean isErrorEnabled(Marker marker) { return isErrorEnabled(); }
    @Override public void error(Marker marker, String msg) { err(TLogLevel.ERROR, msg, null); }
    @Override public void error(Marker marker, String format, Object arg) { error(format, arg); }
    @Override public void error(Marker marker, String format, Object arg1, Object arg2) { error(format, arg1, arg2); }
    @Override public void error(Marker marker, String format, Object... argArray) { error(format, argArray); }
    @Override public void error(Marker marker, String msg, Throwable t) { err(TLogLevel.ERROR, msg, t); }

    private static FormattingTuple fmt(String format, Object arg) {
        return MessageFormatter.format(format, arg);
    }

    private static FormattingTuple fmt(String format, Object arg1, Object arg2) {
        return MessageFormatter.format(format, arg1, arg2);
    }

    private static FormattingTuple fmt(String format, Object[] args) {
        return MessageFormatter.arrayFormat(format, args);
    }

    private void out(TLogLevel level, String msg, Throwable t) {
        if (level.value < THRESHOLD) return;
        System.out.println("[" + level + "] " + name + " - " + msg);
        if (t != null) t.printStackTrace(System.out);
    }

    private void out(TLogLevel level, FormattingTuple ft) {
        out(level, ft.getMessage(), ft.getThrowable());
    }

    private void err(TLogLevel level, String msg, Throwable t) {
        if (level.value < THRESHOLD) return;
        System.err.println("[" + level + "] " + name + " - " + msg);
        if (t != null) t.printStackTrace(System.err);
    }

    private void err(TLogLevel level, FormattingTuple ft) {
        err(level, ft.getMessage(), ft.getThrowable());
    }
}
