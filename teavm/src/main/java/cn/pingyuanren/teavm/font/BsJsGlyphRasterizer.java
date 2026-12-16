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
package cn.pingyuanren.teavm.font;

import cn.pingyuanren.bs.ui.BsFonts;
import cn.pingyuanren.bs.ui.font.BsFontStyle;
import cn.pingyuanren.bs.ui.font.BsGlyphRasterizer;
import com.badlogic.gdx.graphics.Pixmap;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSProperty;
import org.teavm.jso.typedarrays.Uint8Array;

/**
 * 浏览器 Canvas 2D 的字形光栅器（Web 端的 {@link BsGlyphRasterizer}）：系统字体栈 {@code fillText} 画字，
 * {@code getImageData} 取像素进 Pixmap——<b>Web 包不带字体文件，也不带 freetype.js</b>，中文由浏览器所在系统的字体出
 * （缺字自动回退到系统的中文字体，同 CSS）。搬自 gdx-md 的 {@code JsGlyphRasterizer}（2026-11-30），2026-12-16 下沉到 bs-ui，
 * "按字体面取"换成了通用的 {@link BsFontStyle}。
 *
 * <p>这个模块（{@code teavm}）没有坐标、不发到仓库，别的工程用的时候<b>把这个文件拷过去</b>（它只依赖 bs-ui-core 和 TeaVM 的 jso），
 * 在自己的网页启动器里登记一句：</p>
 * <pre>{@code
 * BsJsGlyphRasterizer.register();                               // = BsFonts.setPlatformRasterizer(new BsJsGlyphRasterizer())
 * BsUI.registerTheme("dark", BsDarkTheme.INSTANCE, BsCodeSkin.build(BsDarkTheme.INSTANCE));   // 不给字体 → 浏览器字体
 * }</pre>
 * 启动器里不要再加载 freetype.js，打包资源的时候别把 {@code cn/pingyuanren/bs/ui/skin/} 带上（TTF 和烘焙的皮肤都用不着）。
 *
 * <p>度量取 {@code measureText}：字号级用 fontBoundingBox，capHeight / xHeight 取 M / x 的 actualBoundingBoxAscent。</p>
 *
 * <p>{@link #available()} 用"中"和一个未分配码位（U+0378）各画一张：像素一样 = 系统没有中文字体（都是豆腐块），
 * 这时不用本光栅器，{@code BsFonts.platformFonts()} 退回字体文件。</p>
 *
 * <p>自己的字体也行：页面上用 {@code @font-face} 登记一个网页字体（字体文件放在站点上，浏览器自己按需取、自己缓存），
 * 把名字告诉 {@link #BsJsGlyphRasterizer(String)} 或者当 {@link BsFontStyle} 的族名。要等字体加载完再画第一帧的字
 * （比如在 {@code index.html} 里先 {@code document.fonts.load} 再启动应用），不然头一批字是回退字体的。</p>
 *
 * <p>JSBody 脚本：顶层语句 + var / 具名声明，不写 IIFE；返回值是带 {@code @JSProperty} 的 JS 对象接口。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public final class BsJsGlyphRasterizer implements BsGlyphRasterizer {

    /** 验字：常用汉字有字形、且和豆腐块画得不一样才算中文字体。 */
    private static final String PROBE_ZH = Character.toString(0x4e2d);
    private static final String PROBE_MISS = Character.toString(0x0378);
    /** 位图四周留白（像素）：线性过滤不贴边，也吸收度量的四舍五入。 */
    private static final int PAD = 1;

    /** 无衬线的字体栈：拉丁优先系统界面字体，中文落到系统中文字体。 */
    public static final String STACK_SANS = "\"Segoe UI\", \"Microsoft YaHei\", \"PingFang SC\", \"Hiragino Sans GB\", "
            + "\"Noto Sans CJK SC\", \"Source Han Sans SC\", \"WenQuanYi Micro Hei\", sans-serif";
    /** 等宽的字体栈：装了 JetBrains Mono 就用它，没有就系统等宽字体。 */
    public static final String STACK_MONO = "\"JetBrains Mono\", \"Cascadia Mono\", Consolas, \"DejaVu Sans Mono\", "
            + "\"Courier New\", monospace";
    /** 衬线的字体栈。 */
    public static final String STACK_SERIF = "\"Times New Roman\", \"SimSun\", \"Songti SC\", \"Noto Serif CJK SC\", "
            + "\"Source Han Serif SC\", serif";

    private final BsFontStyle style;
    private final String stack;
    /** CSS font 的头一段：{@code italic bold} / {@code bold} / {@code italic} / {@code normal}。 */
    private final String weight;

    /** 系统字体栈、无衬线、常规字重。 */
    public BsJsGlyphRasterizer() {
        this(BsFontStyle.DEFAULT, STACK_SANS);
    }

    /**
     * 自己的字体栈（CSS {@code font-family} 的值，比如 {@code "\"LXGW WenKai\", sans-serif"}），无衬线、常规字重。
     */
    public BsJsGlyphRasterizer(String cssStack) {
        this(BsFontStyle.DEFAULT, cssStack);
    }

    /** 样式和字体栈都自己定。 */
    public BsJsGlyphRasterizer(BsFontStyle style, String cssStack) {
        this.style = style;
        this.stack = cssStack;
        this.weight = (style.italic() ? "italic " : "") + (style.bold() ? "bold" : "normal");
    }

    /**
     * 建一个系统字体栈的光栅器、登记成平台字体并返回它。之后 {@code BsCodeSkin.build(主题)} 不给字体，用的就是浏览器字体。
     * 网页启动器里调一句就行。
     */
    public static BsJsGlyphRasterizer register() {
        BsJsGlyphRasterizer rasterizer = new BsJsGlyphRasterizer();
        BsFonts.setPlatformRasterizer(rasterizer);
        return rasterizer;
    }

    /** 族 → 字体栈：三个通用的族各有各的栈；别的名字（{@code @font-face} 登记的网页字体）直接当 CSS 的 font-family 用。 */
    public static String stackFor(String family) {
        switch (family) {
            case BsFontStyle.SANS:
                return STACK_SANS;
            case BsFontStyle.MONO:
                return STACK_MONO;
            case BsFontStyle.SERIF:
                return STACK_SERIF;
            default:
                // 已经是写好的字体栈（带引号、带逗号）就原样用；只是一个名字就加上引号，后面跟一个通用字体兜底
                boolean stack = family.indexOf('"') >= 0 || family.indexOf(',') >= 0;
                return stack ? family : "\"" + family + "\", sans-serif";
        }
    }

    @Override
    public String name() {
        return "浏览器字体 " + stack.replace("\"", "") + (style.bold() ? "（粗体）" : "") + (style.italic() ? "（斜体）" : "");
    }

    @Override
    public boolean available() {
        return cjkAvailable(stack, PROBE_ZH, PROBE_MISS);
    }

    @Override
    public BsGlyphRasterizer forStyle(BsFontStyle s) {
        return new BsJsGlyphRasterizer(s, stackFor(s.family()));
    }

    @Override
    public Metrics metrics(int px) {
        JsMetrics m = metrics0(px, weight, stack, PROBE_ZH);
        return new Metrics((float) m.asc(), (float) -m.desc(), (float) (m.asc() + m.desc()),
                (float) m.cap(), (float) m.xh(), (float) m.space());
    }

    @Override
    public Raster rasterize(int codePoint, int px) {
        // 增补区的字（emoji 这些）libGDX 排文字的时候是拆成两个代理字符分别来要的（BitmapFontData.getGlyphs 按 char 走），
        // 半个代理对交给浏览器画出来是"坏字符"小方块——一个 emoji 成了两个菱形。当没字形处理，调用方会跳过（桌面 TTF 没这个字也是跳过）。
        if (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) return null;
        JsRaster r = raster0(new String(Character.toChars(codePoint)), px, weight, stack, PAD);
        if (r == null) return null;
        int advance = (int) Math.round(r.advance());
        int w = r.w();
        int h = r.h();
        if (w <= 0 || h <= 0) return new Raster(null, 0, 0, advance);   // 空白字符：只前进
        Uint8Array data = r.data();
        Pixmap pixmap = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        // 空像素填"透明白"而不是全 0（同 gdx-freetype 的位图）：线性过滤把 (255,255,255,255) 和 (0,0,0,0)
        // 一插就成 (128,128,128,128)，1 像素粗的横杠会变成灰杠；RGB 恒白只插 alpha 才是对的。
        // 这个后端的 new Pixmap 不清零（桌面 LWJGL 是零填充），所以必须显式 fill。
        pixmap.setColor(0xffffff00);
        pixmap.fill();
        for (int i = 0, n = w * h; i < n; i++) {
            int a = data.get(i * 4 + 3) & 0xff;   // 画的是白字，只取 alpha
            if (a != 0) pixmap.drawPixel(i % w, i / w, 0xffffff00 | a);
        }
        return new Raster(pixmap, r.left(), r.top(), advance);
    }

    interface JsMetrics extends JSObject {
        @JSProperty
        double asc();

        @JSProperty
        double desc();

        @JSProperty
        double cap();

        @JSProperty
        double xh();

        @JSProperty
        double space();
    }

    interface JsRaster extends JSObject {
        @JSProperty
        int w();

        @JSProperty
        int h();

        @JSProperty
        int left();

        @JSProperty
        int top();

        @JSProperty
        double advance();

        @JSProperty
        Uint8Array data();
    }

    @JSBody(params = {"px", "weight", "stack", "zh"}, script =
            "var c = window.__bsGlyphCanvas;\n"
            + "if (!c) c = window.__bsGlyphCanvas = document.createElement('canvas');\n"
            + "var ctx = c.getContext('2d', {willReadFrequently: true});\n"
            + "ctx.font = weight + ' ' + px + 'px ' + stack; ctx.textBaseline = 'alphabetic'; ctx.textAlign = 'left';\n"
            + "var m = ctx.measureText(zh);\n"
            + "var asc = 0, desc = 0;\n"
            + "if (m.fontBoundingBoxAscent > 0) { asc = m.fontBoundingBoxAscent; desc = m.fontBoundingBoxDescent; }\n"
            + "var zhA = m.actualBoundingBoxAscent || 0, zhD = m.actualBoundingBoxDescent || 0;\n"
            + "if (asc < zhA + 1) asc = zhA + 1;\n"
            + "if (desc < zhD + 1) desc = zhD + 1;\n"
            + "var cap = ctx.measureText('M').actualBoundingBoxAscent || px * 0.72;\n"
            + "var xh = ctx.measureText('x').actualBoundingBoxAscent || px * 0.52;\n"
            + "var space = ctx.measureText(' ').width || px / 3;\n"
            + "return { asc: asc, desc: desc, cap: cap, xh: xh, space: space };")
    private static native JsMetrics metrics0(int px, String weight, String stack, String zh);

    @JSBody(params = {"text", "px", "weight", "stack", "pad"}, script =
            "var c = window.__bsGlyphCanvas;\n"
            + "if (!c) c = window.__bsGlyphCanvas = document.createElement('canvas');\n"
            + "var ctx = c.getContext('2d', {willReadFrequently: true});\n"
            + "var font = weight + ' ' + px + 'px ' + stack;\n"
            + "ctx.font = font; ctx.textBaseline = 'alphabetic'; ctx.textAlign = 'left';\n"
            + "var m = ctx.measureText(text);\n"
            + "var aL = m.actualBoundingBoxLeft || 0, aR = m.actualBoundingBoxRight || 0;\n"
            + "var aA = m.actualBoundingBoxAscent || 0, aD = m.actualBoundingBoxDescent || 0;\n"
            + "var l = Math.round(aL), a = Math.round(aA);\n"
            + "var w = Math.ceil(aL + aR) + 2 * pad, h = Math.ceil(aA + aD) + 2 * pad;\n"
            + "if (aL + aR <= 0 || aA + aD <= 0) return { w: 0, h: 0, left: 0, top: 0, advance: m.width, data: null };\n"
            + "c.width = w; c.height = h;\n"
            + "ctx.font = font; ctx.textBaseline = 'alphabetic'; ctx.textAlign = 'left'; ctx.fillStyle = '#fff';\n"
            + "ctx.fillText(text, pad + l, pad + a);\n"
            + "var img = ctx.getImageData(0, 0, w, h);\n"
            + "return { w: w, h: h, left: -(pad + l), top: pad + a, advance: m.width, data: img.data };")
    private static native JsRaster raster0(String text, int px, String weight, String stack, int pad);

    @JSBody(params = {"stack", "zh", "miss"}, script =
            "var c = document.createElement('canvas');\n"
            + "var ctx = c.getContext('2d', {willReadFrequently: true});\n"
            + "var out = [];\n"
            + "var probes = [zh, miss];\n"
            + "for (var k = 0; k < 2; k++) {\n"
            + "  c.width = 40; c.height = 40;\n"
            + "  ctx.font = '20px ' + stack; ctx.textBaseline = 'alphabetic'; ctx.textAlign = 'left'; ctx.fillStyle = '#fff';\n"
            + "  ctx.fillText(probes[k], 4, 30);\n"
            + "  var d = ctx.getImageData(0, 0, 40, 40).data;\n"
            + "  var s = ''; var ink = 0;\n"
            + "  for (var i = 3; i < d.length; i += 4) { if (d[i] > 0) { ink++; s += String.fromCharCode(d[i]); } }\n"
            + "  out.push(ink + ':' + s);\n"
            + "}\n"
            + "return out[0].indexOf('0:') !== 0 && out[0] !== out[1];")
    private static native boolean cjkAvailable(String stack, String zh, String miss);
}
