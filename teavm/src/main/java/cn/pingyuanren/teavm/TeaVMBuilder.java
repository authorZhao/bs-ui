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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

import cn.pingyuanren.bs.res.ChaCha20Cipher;
import cn.pingyuanren.bs.res.FileResourcePack;
import cn.pingyuanren.bs.res.PakKeys;
import cn.pingyuanren.bs.res.PakWriter;
import com.badlogic.gdx.Files.FileType;
import com.github.xpenatan.gdx.teavm.backends.shared.config.AssetFileHandle;
import com.github.xpenatan.gdx.teavm.backends.shared.config.AssetFilter;
import com.github.xpenatan.gdx.teavm.backends.shared.config.ClasspathResourceWalker;
import com.github.xpenatan.gdx.teavm.backends.shared.config.builder.TeaBuilder;
import com.github.xpenatan.gdx.teavm.backends.web.config.backend.JettyServer;
import com.github.xpenatan.gdx.teavm.backends.web.config.backend.WebBackend;
import org.teavm.tooling.TeaVMSourceFilePolicy;
import org.teavm.tooling.sources.DirectorySourceFileProvider;
import org.teavm.vm.TeaVMOptimizationLevel;

/**
 * 编译 TeaVM/Web 应用（WASM）。2026-12-16 起和 gdx-md 用同一套：gdx-teavm 15de980-SNAPSHOT + TeaVM 0.17.0，
 * 构建入口是 {@link TeaBuilder} / {@link WebBackend}；反射规则见 {@link BsReflectionPolicy}，类替换见 {@link BsSubstitutionPolicy}
 * （都经 {@code META-INF/services} 走 TeaVM 0.17 的 SPI 注册）。
 *
 * <p>三样产物（gradle 任务见 teavm/build.gradle）：</p>
 * <ul>
 *   <li><b>老的 TTF 版</b>（参数不带 {@code pak} / {@code webfont}；{@code :teavm:buildRelease} / {@code runRelease} / {@code buildDebug} / {@code runDebug}）：
 *       入口 {@link TeaVMLauncher}，皮肤从 TTF 增量生成、靠 freetype.js，资源散装。{@code gdx-freetype-web} 和 {@code freetype.js} 都要带着。</li>
 *   <li><b>网页字体版</b>（参数 {@code webfont}；{@code :teavm:buildWebFont} / {@code runWebFont}，带 Debug 的加 {@code debug}）：
 *       入口 {@link BsWebFontLauncher}，字由浏览器画（{@code BsJsGlyphRasterizer}）——不带 freetype.js，也不带皮肤目录
 *       （TTF 和烘焙的皮肤文件都用不着，几十 MB）。见 {@code docs/web-fonts.md}。资源散装，开发用。</li>
 *   <li><b>发布版</b>（参数 {@code pak}；{@code :teavm:releasePak}，2026-12-17，照 java-decompile / cube-rubik 的做法）：
 *       同样是网页字体版，但运行要用的资源全在一个 {@code assets/assets.pak} 里（词表 + 这个演示要用的图 + libGDX 自带的 classpath 资源），
 *       {@code assets/} 下只有它和启动图；{@code app.wasm} 随后由 {@code :teavm:encryptWasm} 加密（gradle 那边接的）。
 *       libGDX 自带的那部分不让 gdx-teavm 再拷成散文件、也不进预加载清单（{@link PakWebBackend}），转译完折进 pak
 *       （{@link #foldGdxIntoPak}），运行时 {@code Gdx.files.classpath(...)} 由 {@code PakFiles} 从 pak 里给。</li>
 * </ul>
 * 另有 {@code serve <目录>}（{@code :teavm:serve}）：只起 Jetty 看一份现成的 webapp 目录，不转译、不出包。
 *
 * <p><b>演示哪个应用</b>（2026-12-17）：gradle {@code -Pdemo=skin|winsettings}（缺省 {@code skin}，经 {@code -Dbs.demo} 传进来），见 {@link Demo}。
 * 三样产物都认。</p>
 *
 * @author authorZhao
 */
public class TeaVMBuilder {

    /** classpath 上各资源目录（开发 / 老 buildRelease 时原样散列）。 */
    private static final String[][] CP_DIRS = {
            {"cn/pingyuanren/bs/ui/skin/", "皮肤：三套烘焙皮肤 + TTF（代码建皮肤的时候用到的是那份 TTF）"},
            {"cn/pingyuanren/bs/ui/icons/", "icons：bootstrap-icons 图标集（atlas + png）"},
            {"cn/pingyuanren/bs/ui/emoji/", "emoji：彩色 emoji + 头像图集（BsIcon.loadEmoji / loadHeads）"},
            {"cn/pingyuanren/bs/i18n/", "i18n：core 通用翻译包（properties）"},
            {"cn/pingyuanren/bs/demo/i18n/", "i18n：演示的业务翻译包（properties）"},
    };
    /** 网页字体版不带的那两样：皮肤目录（TTF 和烘焙的皮肤文件）。 */
    private static final AssetFilter NO_SKIN = file -> !file.contains("/cn/pingyuanren/bs/ui/skin/");

    /** libGDX 自带 classpath 资源的根（gdx-teavm 默认会把它下面的非 class 文件拷进产物并登记预加载清单）。 */
    private static final String GDX_CLASSPATH = "com/badlogic/gdx";

    /** 发布版 pak 重新写出来用的 salt（16 字节，固定的）：libGDX 的资源折进去以后整个 pak 重写一遍，固定 salt → 资源不变 pak 字节就不变。 */
    private static final byte[] PAK_SALT = "bs-ui-web-pak-v1".getBytes(StandardCharsets.US_ASCII);

    /**
     * 演示哪个应用（gradle {@code -Pdemo=…} → {@code -Dbs.demo=…}，缺省 {@code skin}）。TeaVM 不认反射，演示哪个应用只能靠
     * "入口类是哪一个"来选——每种字体来源（网页字体 / TTF）各有一个入口类，没选中的那个应用不会进 wasm。
     * 加一个演示：写入口类（十几行，照 {@link BsWebFontLauncher}；要 TTF 版的再写一个），这儿添一行，
     * 再在 teavm/build.gradle 的 packResources 上头写上它要带什么资源。
     */
    private enum Demo {
        /** 皮肤 / 主题演示（{@code BsSkinApp}，和桌面 {@code BsSkinLauncher} 同一个应用）。TTF 版的页面标题沿用老的 {@code bs-demo}。 */
        SKIN("skin", "bs-ui", "bs-demo", BsWebFontLauncher.WIN_W, BsWebFontLauncher.WIN_H,
                BsWebFontLauncher.class.getName(), TeaVMLauncher.class.getName()),
        /** Windows 设置复刻（{@code WinSettingsApp}，和桌面 {@code WinSettingsLauncher} 同一个应用）。 */
        WINSETTINGS("winsettings", "Windows 设置 (bs-ui)", "Windows 设置 (bs-ui)",
                WinSettingsWebFontLauncher.WIN_W, WinSettingsWebFontLauncher.WIN_H,
                WinSettingsWebFontLauncher.class.getName(), WinSettingsTtfLauncher.class.getName()),
        /** 「用代码建皮肤」那个最小示例（{@code CodeSkinDemoApp}，登录表单）。只有网页字体版——它演示的就是不带字体。 */
        CODESKIN("codeskin", "bs-ui code skin", null, CodeSkinWebFontLauncher.WIN_W, CodeSkinWebFontLauncher.WIN_H,
                CodeSkinWebFontLauncher.class.getName(), null);

        final String key;
        /** 网页字体版 / 发布版的页面标题。 */
        final String title;
        /** 老的 TTF 版的页面标题；null = 这个演示没有 TTF 版。 */
        final String ttfTitle;
        final int width, height;
        final String webFontMain;
        /** 老的 TTF 版的入口类；null = 这个演示没有 TTF 版。 */
        final String ttfMain;

        Demo(String key, String title, String ttfTitle, int width, int height, String webFontMain, String ttfMain) {
            this.key = key;
            this.title = title;
            this.ttfTitle = ttfTitle;
            this.width = width;
            this.height = height;
            this.webFontMain = webFontMain;
            this.ttfMain = ttfMain;
        }

        static Demo of(String key) {
            for (Demo d : values()) {
                if (d.key.equals(key)) return d;
            }
            StringBuilder keys = new StringBuilder();
            for (Demo d : values()) {
                keys.append(keys.length() == 0 ? "" : " / ").append(d.key);
            }
            throw new IllegalArgumentException("不认识的演示：" + key + "（-Pdemo= 后面可以写 " + keys + "）");
        }
    }

    public static void main(String[] args) throws Exception {

        // Typically set by the Gradle task, but can also be set here or with the command-line arg "debug"
        boolean debug = false;
        // Typically set by the Gradle task, but can also be set here or with the command-line arg "run"
        boolean startJetty = false;
        // releasePak 任务传 "pak"：发布版（资源只在 assets.pak 里 + 网页字体），见类注释
        boolean pak = false;
        // buildWebFont / runWebFont 任务传 "webfont"：网页字体版、资源散装，见类注释
        boolean webFont = false;
        // serve <目录>（:teavm:serve）：只起 Jetty 看一份现成的 webapp 目录，不转译、不出包
        boolean serve = false;
        String serveDir = null;
        for (String arg : args) {
            if ("debug".equals(arg)) debug = true;
            else if ("run".equals(arg)) startJetty = true;
            else if ("pak".equals(arg)) pak = true;
            else if ("webfont".equals(arg)) webFont = true;
            else if ("serve".equals(arg)) serve = true;
            else serveDir = arg;
        }
        if (serve) {
            if (serveDir == null) throw new IllegalArgumentException("serve 要给目录：TeaVMBuilder serve <webapp 目录>");
            int port = Integer.getInteger("teavm.jettyPort", 8080);
            File dir = new File(serveDir).getAbsoluteFile();
            System.out.println("[teavm] 起 Jetty 看 " + dir + "：http://localhost:" + port + "/（Ctrl+C 停）");
            new JettyServer().startServer(port, dir.getPath(), false);
            return;
        }
        webFont = webFont || pak;             // 发布版也是网页字体（不带 freetype.js、不带皮肤目录）
        Demo demo = Demo.of(System.getProperty("bs.demo", Demo.SKIN.key));
        if (!webFont && demo.ttfMain == null) {
            throw new IllegalArgumentException("演示 " + demo.key + " 只有网页字体版（它演示的就是不带字体）：用 :teavm:buildWebFont / :teavm:releasePak");
        }

        WebBackend webBackend = (pak ? new PakWebBackend() : new WebBackend())
                .setHtmlWidth(demo.width) /* 与桌面演示窗口一致 */
                .setHtmlHeight(demo.height)
                .setHtmlTitle(!webFont ? demo.ttfTitle : pak ? demo.title : demo.title + " web fonts")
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
            // 网页字体版（散装）不带皮肤目录（TTF + 烘焙的皮肤文件，字由浏览器画）：磁盘上的（根 assets 目录）、classpath 里的
            // （bs-assets-skin）都不带。gdx-teavm 给每个资源句柄留了过滤器，收到的路径是 "/cn/pingyuanren/bs/ui/skin/…"
            if (webFont && !pak) handle.filter = NO_SKIN;
            builder.addAssets(handle);
        }
        builder
                .setMaxHeapSize(1024 * 1024 * 1024)
                .setOptimizationLevel(debug ? TeaVMOptimizationLevel.SIMPLE : TeaVMOptimizationLevel.ADVANCED)
                .setMainClass(webFont ? demo.webFontMain : demo.ttfMain)
                .setObfuscated(!debug)
                .setDebugInformationGenerated(debug)
                .setSourceMapsFileGenerated(debug)
                .setSourceFilePolicy(TeaVMSourceFilePolicy.COPY)
                .addSourceFileProvider(new DirectorySourceFileProvider(new File("../core/src/main/java/")))
                .build(new File("build/dist"));
        if (pak) foldGdxIntoPak(new File("build/dist/webapp/assets"));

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
        System.out.println("[teavm] 转译完成（演示 " + demo.key + "，"
                + (pak ? "发布版：资源只在 assets.pak 里" : webFont ? "网页字体版，资源散装" : "TTF 版，资源散装")
                + "）：" + Paths.get("build/dist/webapp").toAbsolutePath());
    }

    private static List<AssetFileHandle> getAssetFileHandles(boolean pak) {
        var list = new ArrayList<AssetFileHandle>();
        if (pak) {
            // 发布版：只带加密的资源包（releasePak 任务的 packResources 产出：词表 + 这个演示要用的图；libGDX 自带的资源转译完折进去）。
            // 运行时由 PakBootstrap 加载（演示应用自己 create() 的头一行调）；路径经 -Dbs.pak.file 传进来。这儿把它当成一个普通资源
            // 交给 gdx-teavm：它自己拷进成品的 assets 目录，并编进随 app.wasm 走的资源清单，启动时预加载。
            // 皮肤（TTF 和烘焙的皮肤文件）和演示用不上的图集都不带——哪些用得上见 gradle 的 packResources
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
        // 开发 / 老 buildRelease：资源原样散列（免打包，改了即生效）
        // 外部 assets 目录（运行时通过 Gdx.files.internal("...") 加载的路径）
        list.add(new AssetFileHandle("../assets"));
        list.add(new AssetFileHandle("bs/test/img", FileType.Classpath));
        for (String[] dir : CP_DIRS) {
            list.add(new AssetFileHandle(dir[0], FileType.Classpath));
        }
        return list;
    }

    /**
     * 把 libGDX 自带的 classpath 资源折进发布版那一份 {@code assets.pak}（2026-12-17，照 cube-rubik 的二次打包）：
     * 条目清单用 gdx-teavm 自己的扫描器 {@link ClasspathResourceWalker} 列（= 它本来要拷成散文件的那几条：着色器、默认字体），
     * 直接从 gdx jar 里读出来并进 pak，整个 pak 重写一遍（固定的 salt）。运行时 gdx 走 {@code Gdx.files.classpath(...)}，
     * {@code PakFiles.classpath} 认得 pak 里的路径，库和应用代码都不用改。
     *
     * <p>只改 dist 里那一份 pak；回读校验折进去的每一条和 classpath 里的逐字节一致。dist 里没有 pak（没走 pak 模式）就跳过。</p>
     */
    private static void foldGdxIntoPak(File assets) throws IOException {
        File pakFile = new File(assets, "assets.pak");
        if (!pakFile.isFile()) {
            System.out.println("[teavm] 跳过二次打包：dist 里没有 " + pakFile);
            return;
        }
        ClassLoader cl = TeaVMBuilder.class.getClassLoader();
        List<String> gdxRes = new ArrayList<>(
                ClasspathResourceWalker.listResources(cl, GDX_CLASSPATH, ClasspathResourceWalker.DEFAULT_FILTER));
        gdxRes.sort(String::compareTo);
        ChaCha20Cipher cipher = new ChaCha20Cipher(PakKeys.KEY);
        FileResourcePack pack = FileResourcePack.open(Files.readAllBytes(pakFile.toPath()), cipher);
        LinkedHashMap<String, byte[]> entries = new LinkedHashMap<>();
        for (String p : pack.paths()) entries.put(p, pack.read(p));
        int before = entries.size();
        for (String path : gdxRes) {
            String rel = path.substring(1);
            try (InputStream in = cl.getResourceAsStream(rel)) {
                if (in == null) throw new IllegalStateException("classpath 里读不到 libGDX 的资源：" + rel);
                entries.put(rel, in.readAllBytes());
            }
        }
        byte[] pak = PakWriter.write(entries, cipher, PAK_SALT);
        Files.write(pakFile.toPath(), pak);
        FileResourcePack check = FileResourcePack.open(Files.readAllBytes(pakFile.toPath()), cipher);
        for (String path : gdxRes) {
            String rel = path.substring(1);
            try (InputStream in = cl.getResourceAsStream(rel)) {
                if (!Arrays.equals(check.read(rel), in.readAllBytes())) {
                    throw new IllegalStateException("二次打包校验失败：" + rel);
                }
            }
        }
        System.out.printf("[teavm] 二次打包：assets.pak %d 条 + libGDX 自带资源 %d 条 → %d 条（%,d 字节）%n",
                before, gdxRes.size(), check.size(), pak.length);
    }

    /**
     * 发布版的后端：libGDX 自带的 classpath 资源不拷散文件、也不进预加载清单（不然启动时浏览器逐个请求、404）——
     * 它们在 pak 里（{@link #foldGdxIntoPak}），运行时 {@code Gdx.files.classpath(...)} 由 {@code PakFiles} 拦下来。
     */
    private static final class PakWebBackend extends WebBackend {
        PakWebBackend() {
            assetFilter = file -> !file.contains(GDX_CLASSPATH + "/");
        }
    }
}
