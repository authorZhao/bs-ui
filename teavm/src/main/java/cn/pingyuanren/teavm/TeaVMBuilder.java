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

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import cn.pingyuanren.bs.demo.BsControlsTestScreen;
import com.badlogic.gdx.Files.FileType;
import com.github.xpenatan.gdx.teavm.backends.shared.config.AssetFileHandle;
import com.github.xpenatan.gdx.teavm.backends.shared.config.AssetFilter;
import com.github.xpenatan.gdx.teavm.backends.shared.config.builder.TeaBuilder;
import com.github.xpenatan.gdx.teavm.backends.web.config.backend.WebBackend;
import org.teavm.tooling.TeaVMSourceFilePolicy;
import org.teavm.tooling.sources.DirectorySourceFileProvider;
import org.teavm.vm.TeaVMOptimizationLevel;

/**
 * 编译 TeaVM/Web 应用（WASM）。2026-12-16 起和 gdx-md 用同一套：gdx-teavm 15de980-SNAPSHOT + TeaVM 0.17.0，
 * 构建入口是 {@link TeaBuilder} / {@link WebBackend}；反射规则见 {@link BsReflectionPolicy}，类替换见 {@link BsSubstitutionPolicy}
 * （都经 {@code META-INF/services} 走 TeaVM 0.17 的 SPI 注册）。
 * <p>Gradle 任务：{@code :teavm:runRelease}（起 Jetty 调试）、{@code :teavm:buildRelease}（产出 build/dist）；
 * 带 {@code debug} 的（{@code runDebug} / {@code buildDebug}）不混淆 + 带源码映射 + 默认 DEBUG 日志；
 * {@code releasePak} 传 {@code "pak"}，资源走 assets.pak（见 teavm/build.gradle）。</p>
 * <p>皮肤是代码建的（{@code MySkin}）：字体在浏览器里靠 freetype.js 按需增量生成，所以 {@code gdx-freetype-web} 和
 * {@code freetype.js} 都要带着（TeaVMLauncher 启动时先加载它）。</p>
 *
 * <p><b>网页字体版</b>（参数 {@code "webfont"}，2026-12-16；任务 {@code :teavm:buildWebFont} / {@code :teavm:runWebFont}）：
 * 入口换成 {@link BsWebFontLauncher}，字由浏览器画（{@code BsJsGlyphRasterizer}）——不带 freetype.js，也不带皮肤目录
 * （TTF 和烘焙的皮肤文件都用不着，几十 MB）。见 {@code docs/web-fonts.md}。</p>
 */
public class TeaVMBuilder {

    /** classpath 上各资源目录（开发 / buildRelease 时原样散列；发布线上时打进 assets.pak）。 */
    private static final String[][] CP_DIRS = {
            {"cn/pingyuanren/bs/ui/skin/", "皮肤：三套烘焙皮肤 + TTF（代码建皮肤的时候用到的是那份 TTF）"},
            {"cn/pingyuanren/bs/ui/icons/", "icons：bootstrap-icons 图标集（atlas + png）"},
            {"cn/pingyuanren/bs/ui/emoji/", "emoji：彩色 emoji + 头像图集（BsIcon.loadEmoji / loadHeads）"},
            {"cn/pingyuanren/bs/i18n/", "i18n：core 通用翻译包（properties）"},
            {"cn/pingyuanren/bs/demo/i18n/", "i18n：演示的业务翻译包（properties）"},
    };
    /** 网页字体版（{@code webfont}）不带的那个目录：皮肤（TTF 和烘焙的皮肤文件）。 */
    private static final AssetFilter NO_SKIN = file -> !file.contains("/cn/pingyuanren/bs/ui/skin/");

    public static void main(String[] args) throws Exception {

        // Typically set by the Gradle task, but can also be set here or with the command-line arg "debug"
        boolean debug = false;
        // Typically set by the Gradle task, but can also be set here or with the command-line arg "run"
        boolean startJetty = false;
        // releasePak 任务传 "pak"：资源打进 assets.pak（发布线上）；不传则开发 / 原 buildRelease 走散列资源
        boolean pak = false;
        // buildWebFont / runWebFont 任务传 "webfont"：网页字体版（见类注释）
        boolean webFont = false;
        for (String arg : args) {
            if ("debug".equals(arg)) debug = true;
            else if ("run".equals(arg)) startJetty = true;
            else if ("pak".equals(arg)) pak = true;
            else if ("webfont".equals(arg)) webFont = true;
        }
        if (webFont && pak) {
            throw new IllegalArgumentException("webfont 和 pak 不能一起用（网页字体版没有自己的资源包）");
        }

        WebBackend webBackend = new WebBackend()
                .setHtmlWidth(webFont ? BsWebFontLauncher.WIN_W : BsControlsTestScreen.WIN_W) /* 与桌面演示窗口一致 */
                .setHtmlHeight(webFont ? BsWebFontLauncher.WIN_H : BsControlsTestScreen.WIN_H)
                .setHtmlTitle(webFont ? "bs-ui web fonts" : "bs-demo")
                .setWebAssembly(true) /* WASM 输出 */
                .setStartJettyAfterBuild(startJetty)
                .setJettyPort(Integer.getInteger("teavm.jettyPort", 8080));
        if (webFont) {
            // 不带 1MB 的 freetype.js：字体走浏览器（BsJsGlyphRasterizer），不走 FreeType
            webBackend.setScriptFilter(file -> !file.endsWith("freetype.js"));
        }
        // 平时不过滤脚本：freetype.js 要跟着走（皮肤是代码建的，字体靠它在浏览器里增量生成）
        TeaBuilder builder = new TeaBuilder(webBackend);
        for (AssetFileHandle handle : getAssetFileHandles(pak)) {
            // 网页字体版不带皮肤目录（TTF + 烘焙的皮肤文件，字由浏览器画）：磁盘上的（根 assets 目录）、classpath 里的
            // （bs-assets-skin）都不带。gdx-teavm 给每个资源句柄留了过滤器，收到的路径是 "/cn/pingyuanren/bs/ui/skin/…"
            if (webFont) handle.filter = NO_SKIN;
            builder.addAssets(handle);
        }
        builder
                .setMaxHeapSize(1024 * 1024 * 1024)
                .setOptimizationLevel(debug ? TeaVMOptimizationLevel.SIMPLE : TeaVMOptimizationLevel.ADVANCED)
                .setMainClass(webFont ? BsWebFontLauncher.class.getName() : TeaVMLauncher.class.getName())
                .setObfuscated(!debug)
                .setDebugInformationGenerated(debug)
                .setSourceMapsFileGenerated(debug)
                .setSourceFilePolicy(TeaVMSourceFilePolicy.COPY)
                .addSourceFileProvider(new DirectorySourceFileProvider(new File("../core/src/main/java/")))
                .build(new File("build/dist"));

        if (debug) {
            // debug 包默认 DEBUG 日志：往页面写一个全局，运行时 log.TLoggerFactory 读（正式包不写 = 默认 WARN；
            // 任何包都能用地址栏 ?log=trace|debug|info|warn|error 临时覆盖）
            File html = new File("build/dist/webapp/index.html");
            String text = Files.readString(html.toPath(), StandardCharsets.UTF_8);
            String marker = "<script>";
            if (!text.contains(marker)) {
                throw new IllegalStateException("index.html 模板变了：找不到注入点 " + marker);
            }
            text = text.replace(marker, "<script>window.__bsLogLevel = \"debug\";</script>\n        " + marker);
            Files.writeString(html.toPath(), text, StandardCharsets.UTF_8);
        }
        System.out.println("[teavm] 转译完成：" + Paths.get("build/dist/webapp").toAbsolutePath());
    }

    private static List<AssetFileHandle> getAssetFileHandles(boolean pak) {
        var list = new ArrayList<AssetFileHandle>();
        // 外部 assets 目录（运行时通过 Gdx.files.internal("...") 加载的路径）
        list.add(new AssetFileHandle("../assets"));
        list.add(new AssetFileHandle("bs/test/img", FileType.Classpath));

        if (pak) {
            // 发布线上：skin/icons/emoji/core-i18n/demo-i18n 全打进 assets.pak（单文件 HTTP + 加密）。
            // 运行时由 PakBootstrap（BsSkinApp.create() 里接的）加载；assets.pak 由 releasePak 任务的 packResources 产出、
            // 路径经 -Dbs.pak.file 传进来。这儿把它当成一个普通资源交给 gdx-teavm：它自己拷进成品的 assets 目录，
            // 并编进随 app.wasm 走的资源清单，启动时预加载。
            String pakPath = System.getProperty("bs.pak.file");
            if (pakPath == null || pakPath.isBlank()) {
                throw new IllegalStateException("pak 模式要 -Dbs.pak.file=<assets.pak 的路径>（releasePak 任务会传）");
            }
            File pakFile = new File(pakPath);
            if (!pakFile.isFile()) {
                throw new IllegalStateException("找不到 assets.pak：" + pakFile.getAbsolutePath());
            }
            list.add(new AssetFileHandle(pakFile.getAbsolutePath()));   // 单个文件也认：拷到成品的 assets/ 下，名字不变
            return list;
        }
        // 开发 / 原 buildRelease：资源原样散列（免打包，改了即生效）
        for (String[] dir : CP_DIRS) {
            list.add(new AssetFileHandle(dir[0], FileType.Classpath));
        }
        return list;
    }
}
