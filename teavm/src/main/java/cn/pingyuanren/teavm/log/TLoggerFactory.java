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

import org.slf4j.ILoggerFactory;
import org.slf4j.Logger;
import org.teavm.jso.JSBody;
import org.teavm.jso.core.JSString;

import java.util.HashMap;
import java.util.Map;

/**
 * {@code org.slf4j.LoggerFactory} 在 TeaVM 下的替身（{@code BsSubstitutionPolicy} 按名替换；同 gdx-md 的 {@code TLoggerFactory}）。
 *
 * <p>官方 {@code LoggerFactory} 静态初始化要用 {@code ServiceLoader} 找 {@code SLF4JServiceProvider}，
 * TeaVM 类库没有这套；这里不找 provider，直接发 {@link TConsoleLogger}
 * （打到 System.out / System.err，浏览器里就是 console.log / console.error）。</p>
 *
 * <p>只换 {@code LoggerFactory} 这一个类，{@code org.slf4j.Logger} 等其余 API 用真的 slf4j-api——
 * 以前是 teavm 模块自带一份 {@code org.slf4j} 桩，和真 jar 同包，类路径一乱就把桌面端的 slf4j 顶掉。</p>
 *
 * <p>级别（{@link #level()}，整个运行期一个值）：地址栏 {@code ?log=trace|debug|info|warn|error} 优先
 * → 构建类型：debug 包 {@code :teavm:buildDebug} / {@code runDebug} 由 {@code TeaVMBuilder} 往 index.html
 * 写 {@code window.__bsLogLevel="debug"} → 都没有就是 {@link #DEFAULT}（正式包只出 warn / error）。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public class TLoggerFactory {
    private static final TLogLevel DEFAULT = TLogLevel.WARN;
    private static final TLogLevel LEVEL = TLogLevel.parse(str(jsQueryParam("log")),
            TLogLevel.parse(str(jsBuildLevel()), DEFAULT));
    private static final Map<String, Logger> CACHE = new HashMap<>();
    private static final ILoggerFactory FACTORY = TLoggerFactory::getLogger;

    private TLoggerFactory() {
    }

    public static Logger getLogger(String name) {
        synchronized (CACHE) {
            Logger logger = CACHE.get(name);
            if (logger == null) {
                logger = new TConsoleLogger(name);
                CACHE.put(name, logger);
            }
            return logger;
        }
    }

    public static Logger getLogger(Class<?> clazz) {
        return getLogger(clazz == null ? "null" : clazz.getName());
    }

    /** 对标官方签名；Web 上没人调，只为签名齐全。 */
    public static ILoggerFactory getILoggerFactory() {
        return FACTORY;
    }

    /** 当前日志级别；slf4j（{@link TConsoleLogger}）这条线用。 */
    public static TLogLevel level() {
        return LEVEL;
    }

    @JSBody(params = "name", script =
            "var m = new RegExp('[?&]' + name + '=([^&]*)').exec(location.search);"
            + "return m ? decodeURIComponent(m[1]) : null;")
    private static native JSString jsQueryParam(String name);

    @JSBody(script =
            "return typeof window !== 'undefined' && window.__bsLogLevel ? String(window.__bsLogLevel) : null;")
    private static native JSString jsBuildLevel();

    private static String str(JSString s) {
        return s == null ? null : s.stringValue();
    }
}
