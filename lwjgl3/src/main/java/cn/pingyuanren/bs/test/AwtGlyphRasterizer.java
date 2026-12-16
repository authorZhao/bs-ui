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

import cn.pingyuanren.bs.ui.font.BsFontStyle;
import cn.pingyuanren.bs.ui.font.BsGlyphRasterizer;
import com.badlogic.gdx.graphics.Pixmap;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.Set;

/**
 * 桌面上"不读字体文件"的演示：拿 Java2D 画字的 {@link BsGlyphRasterizer}（系统字体，不用 FreeType、不带字体文件）。
 * 和网页那个（{@code teavm} 模块的 {@code BsJsGlyphRasterizer}）是同一个接口的两个实现，好让"不给字体"这条路在桌面上也跑得通、
 * 看得见。真实项目要不要这么干自己定：桌面上一贯的做法还是 FreeType 读 TTF（{@code BsFonts.incremental}）。
 *
 * <p>只在这个演示模块（{@code lwjgl3}）里：它用了 {@code java.desktop}，进 native-image 的包会带一串 awt 的东西。</p>
 *
 * <p>族 → 系统字体：sans / serif / mono 各有一串候选，装了哪个用哪个，都没装用 Java2D 的通用字体；别的名字直接当字体族名找。
 * 挑出来的字体里没有的字（等宽、衬线字体里的汉字）回退到能显示汉字的那个无衬线字体，同浏览器的做法。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public final class AwtGlyphRasterizer implements BsGlyphRasterizer {

    private static final String PROBE_CJK = Character.toString(0x4e2d);
    /** 位图四周留白（像素）：同网页那个。 */
    private static final int PAD = 1;

    private static final String[] SANS_CANDIDATES = {"Microsoft YaHei", "PingFang SC", "Hiragino Sans GB",
            "Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei", "Segoe UI", "Arial", Font.SANS_SERIF};
    private static final String[] SERIF_CANDIDATES = {"SimSun", "Songti SC", "Noto Serif CJK SC", "Source Han Serif SC",
            "Times New Roman", Font.SERIF};
    private static final String[] MONO_CANDIDATES = {"JetBrains Mono", "Cascadia Mono", "Consolas", "DejaVu Sans Mono",
            Font.MONOSPACED};

    /** 量字形用的上下文：同一张 1×1 图上的，和真画的时候一致。 */
    private static final FontRenderContext FRC;

    static {
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = probe.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        FRC = g.getFontRenderContext();
        g.dispose();
    }

    private final BsFontStyle style;
    /** 这个样式的字体。 */
    private final Font font;
    /** 它显示不了的汉字回退到这个（同字重 / 斜体的无衬线字体）；自己就显示得了汉字的话和 {@link #font} 是同一个。 */
    private final Font cjk;

    /** 系统的无衬线、常规字重。 */
    public AwtGlyphRasterizer() {
        this(BsFontStyle.DEFAULT);
    }

    public AwtGlyphRasterizer(BsFontStyle style) {
        this.style = style;
        this.font = pick(style);
        Font sans = pick(new BsFontStyle(BsFontStyle.SANS, style.weight(), style.italic()));
        this.cjk = font.canDisplay(PROBE_CJK.charAt(0)) ? font : sans;
    }

    @Override
    public String name() {
        String base = "系统字体 " + font.getFontName(Locale.ROOT);
        return cjk == font ? base : base + " + " + cjk.getFontName(Locale.ROOT) + "（汉字）";
    }

    @Override
    public boolean available() {
        return font.canDisplay(PROBE_CJK.charAt(0)) || cjk.canDisplay(PROBE_CJK.charAt(0));
    }

    @Override
    public BsGlyphRasterizer forStyle(BsFontStyle s) {
        return new AwtGlyphRasterizer(s);
    }

    @Override
    public Metrics metrics(int px) {
        Font f = font.deriveFont((float) px);
        Font c = cjk.deriveFont((float) px);
        LineMetrics lm = f.getLineMetrics(PROBE_CJK, FRC);
        LineMetrics lmCjk = c.getLineMetrics(PROBE_CJK, FRC);
        Rectangle ink = inkBounds(c, PROBE_CJK);
        // 字号级的 ascent / descent：字体自己报的（两种字体里大的；Java2D 的 descent 和 Canvas 不一样，是正的），
        // 和"中"实际露出来的范围（上下各多留 1 像素）取大的——有的字体报的 ascent 偏小，汉字却顶到基线上头老高，
        // 照它报的排行就叠在一起了。网页那个（fontBoundingBox 和"中"的 actualBoundingBox 取大的）是同一个意思。
        float ascent = Math.max(lm.getAscent(), lmCjk.getAscent());
        float descent = Math.max(lm.getDescent(), lmCjk.getDescent());
        if (!ink.isEmpty()) {
            ascent = Math.max(ascent, -ink.y + 1);
            descent = Math.max(descent, ink.y + ink.height + 1);
        }
        float cap = inkAscent(f, "M", px * 0.72f);
        float xh = inkAscent(f, "x", px * 0.52f);
        float space = f.createGlyphVector(FRC, " ").getGlyphMetrics(0).getAdvance();
        if (space <= 0) space = px / 3f;
        return new Metrics(ascent, -descent, ascent + descent, cap, xh, space);
    }

    @Override
    public Raster rasterize(int codePoint, int px) {
        Font f = font.deriveFont((float) px);
        if (!f.canDisplay(codePoint) && cjk.canDisplay(codePoint)) {
            f = cjk.deriveFont((float) px);   // 这个字体里没有的字（多半是汉字）：换能显示汉字的那个
        }
        if (!f.canDisplay(codePoint)) {
            return null;                       // 谁都没有：没有字形
        }
        GlyphVector gv = f.createGlyphVector(FRC, Character.toChars(codePoint));
        Rectangle pb = gv.getPixelBounds(FRC, 0, 0);
        int advance = Math.round(gv.getGlyphMetrics(0).getAdvance());
        if (pb.isEmpty()) {
            return new Raster(null, 0, 0, advance);   // 空白字符：只前进
        }
        int w = pb.width + 2 * PAD, h = pb.height + 2 * PAD;
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(java.awt.Color.WHITE);
            g.drawGlyphVector(gv, PAD - pb.x, PAD - pb.y);
        } finally {
            g.dispose();
        }
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        Pixmap pixmap = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        pixmap.setColor(0xffffff00);   // 透明白：RGB 恒白、只让 alpha 变（同 FreeType 的位图）
        pixmap.fill();
        for (int i = 0; i < argb.length; i++) {
            int a = argb[i] >>> 24;
            if (a != 0) pixmap.drawPixel(i % w, i / w, 0xffffff00 | a);
        }
        return new Raster(pixmap, pb.x, -pb.y, advance);
    }

    /** 一个字露在基线上头多高（取字形的像素框；量不出来用 {@code fallback}）。 */
    private static float inkAscent(Font font, String text, float fallback) {
        Rectangle pb = inkBounds(font, text);
        return pb.isEmpty() ? fallback : -pb.y;
    }

    /** 一串字相对基线（原点）的像素框：y 往下为正。 */
    private static Rectangle inkBounds(Font font, String text) {
        return font.createGlyphVector(FRC, text).getPixelBounds(FRC, 0, 0);
    }

    /** 调试用：这个字号下字体自己报的行度量和"中"露出来的范围（AwtFontLauncher 的自检会打出来）。 */
    public String debugMetrics(int px) {
        Font f = font.deriveFont((float) px);
        LineMetrics lm = f.getLineMetrics(PROBE_CJK, FRC);
        return "font=" + f.getFontName(Locale.ROOT) + " " + f.getSize2D()
                + "; lm(a=" + lm.getAscent() + ", d=" + lm.getDescent() + ", lead=" + lm.getLeading() + ")"
                + "; 中=" + inkBounds(f, PROBE_CJK)
                + "; M=" + inkBounds(f, "M")
                + "; A=" + inkBounds(f, "A")
                + "; g=" + inkBounds(f, "g");
    }

    /** 这个样式在系统里的字体。 */
    private static Font pick(BsFontStyle style) {
        int awtStyle = (style.bold() ? Font.BOLD : Font.PLAIN) | (style.italic() ? Font.ITALIC : Font.PLAIN);
        String[] candidates;
        String generic;
        switch (style.family()) {
            case BsFontStyle.SANS:
                candidates = SANS_CANDIDATES;
                generic = Font.SANS_SERIF;
                break;
            case BsFontStyle.SERIF:
                candidates = SERIF_CANDIDATES;
                generic = Font.SERIF;
                break;
            case BsFontStyle.MONO:
                candidates = MONO_CANDIDATES;
                generic = Font.MONOSPACED;
                break;
            default:
                // 别的名字：直接当字体族名找，找不到退到无衬线
                candidates = new String[]{style.family()};
                generic = Font.SANS_SERIF;
        }
        Set<String> installed = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames(Locale.ROOT));
        for (String name : candidates) {
            if (installed.contains(name)) {
                return new Font(name, awtStyle, 12);
            }
        }
        return new Font(generic, awtStyle, 12);
    }
}
