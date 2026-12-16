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
package cn.pingyuanren.bs.ui;

import cn.pingyuanren.bs.ui.font.BsFontSource;
import cn.pingyuanren.bs.ui.font.BsFontStyle;
import cn.pingyuanren.bs.ui.font.BsGlyphRasterizer;
import cn.pingyuanren.bs.ui.font.BsRasterFontData;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeBitmapFontData;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.Hinting;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * <b>增量</b>的 FreeType 字体（2026-12-11，用户的建议："把那边的字体加载方式改改，改为增量"）：
 * 启动的时候只烘焙参数里 {@code characters} 的那一些（不给就是 libGDX 的缺省字符集，ASCII 加几个常用的），
 * 别的字头一回画到的时候才现画进贴图页。以前演示应用一上来就把整份汉字表按五档字号各烘焙一遍，启动慢；
 * 增量以后这笔账摊到用的时候。
 *
 * <p>用 libGDX 的增量字体有两条规矩，这个类替你守着：</p>
 * <ul>
 *   <li><b>生成完 generator 不能放</b>：往后遇到没烘焙的字还要用它。这儿的 generator 跟着字体走——{@code font.dispose()} 的时候才放，
 *       所以别再自己去放它。</li>
 *   <li><b>字距调整关着</b>：增量字体每加一个新字形，libGDX 都让它和已有字形两两算一遍字距，中文几千个字就是几百万次调用，越往后每个新字越卡
 *       （gdx-md 那边 12-01 就吃过这个亏）。</li>
 * </ul>
 *
 * <p><b>不读字体文件的那条路</b>（2026-12-16，搬自 gdx-md 的 Web 版）：字形交给平台的 {@link BsGlyphRasterizer} 现画
 * （{@link #raster}），用到哪个字才生成——网页上是浏览器 Canvas 画、系统字体栈出字，<b>Web 包不带字体文件、也不带 freetype.js</b>。
 * 平台的光栅器由启动器登记（{@link #setPlatformRasterizer}）；之后 {@link BsCodeSkin#build(BsTheme)} 不给字体，用的就是它。
 * 不登记就是老样子，桌面上一行都不用改。细的见 {@code docs/web-fonts.md}。</p>
 *
 * <p>没有 GL 的地方（无头自检）别调：烘焙要显卡的贴图。</p>
 *
 * @author authorZhao
 * @since 2026-12-11
 */
public final class BsFonts {

    /** bs-ui 自带的那份 TTF（在 {@code bs-assets-skin} 里的 classpath 路径）。{@link #platformFonts()} 退到它的时候用。 */
    public static final String BUNDLED_TTF = "cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf";

    /** 平台的光栅器：启动器登记（网页上是浏览器那个）。没登记是 null = 不走这条路。 */
    private static volatile BsGlyphRasterizer platformRasterizer;

    /** 同一个字体文件给同一个来源（几套皮肤共用它缓存的字体）。键是路径。 */
    private static final Map<String, BsFontSource> TTF_SOURCES = new HashMap<>();

    /** 同一个光栅器给同一个来源。 */
    private static final Map<BsGlyphRasterizer, BsFontSource> RASTER_SOURCES = new IdentityHashMap<>();

    /** {@link #platformFonts()} 定下来的那一个；换了光栅器就作废、下回重新定。 */
    private static volatile BsFontSource platformSource;

    private BsFonts() {
    }

    /** 增量字体：线性过滤、libGDX 缺省的描边方式（同演示应用以前用的），只预烘焙缺省字符集。 */
    public static BitmapFont incremental(FileHandle ttf, int size) {
        FreeTypeFontGenerator generator = new FreeTypeFontGenerator(ttf);
        try {
            FreeTypeFontParameter p = new FreeTypeFontParameter();
            p.size = size;
            p.minFilter = Texture.TextureFilter.Linear;
            p.magFilter = Texture.TextureFilter.Linear;
            p.hinting = Hinting.AutoMedium;
            return incremental(generator, p);
        } catch (RuntimeException e) {
            generator.dispose();
            throw e;
        }
    }

    /**
     * 拿现成的 generator 和参数生成一份增量字体：{@code size}、{@code characters}、过滤、描边都听参数的，
     * 这儿只把 {@code incremental} 打开、字距调整关上。
     *
     * @return 字体；generator 归它管，字体 {@code dispose()} 的时候才放
     */
    public static BitmapFont incremental(FreeTypeFontGenerator generator, FreeTypeFontParameter parameter) {
        parameter.incremental = true;
        parameter.kerning = false;
        return generator.generateFont(parameter, new Owned(generator));
    }

    // ===================== 不读字体文件：光栅字体 =====================

    /**
     * 光栅字体：字形由 {@code rasterizer} 现画现打包（{@link BsRasterFontData}），用到哪个字才生成。
     * 线性过滤，贴图页归字体管（{@code font.dispose()} 会放）。放的时候用 {@link #dispose(BitmapFont)}。
     *
     * @param rasterizer 光栅器（比如 {@link #platformRasterizer()}，或它的 {@code forStyle(...)}）
     * @param px         字号（像素）
     */
    public static BitmapFont raster(BsGlyphRasterizer rasterizer, int px) {
        BsRasterFontData data = new BsRasterFontData(rasterizer, px);
        BitmapFont font = new BitmapFont(data, data.regions(), false);
        font.setOwnsTexture(true);
        return font;
    }

    /**
     * 放一份字体。是光栅字体的话，连它打包字形的那几页位图一起放——{@code BitmapFont.dispose()} 只放得上显卡的贴图页。
     * FreeType 增量字体照旧（generator 本来就跟着字体走）。
     */
    public static void dispose(BitmapFont font) {
        if (font == null) return;
        try {
            if (font.getData() instanceof BsRasterFontData raster) raster.dispose();
        } catch (Throwable ignored) {
        }
        font.dispose();
    }

    /**
     * 登记平台的光栅器（网页启动器里调：{@code BsFonts.setPlatformRasterizer(new BsJsGlyphRasterizer())}）。
     * 传 null 取消。登记不等于生效：{@link #platformFonts()} 还会问它一句 {@link BsGlyphRasterizer#available()}。
     */
    public static void setPlatformRasterizer(BsGlyphRasterizer rasterizer) {
        platformRasterizer = rasterizer;
        platformSource = null;
    }

    /** 登记过的平台光栅器；没登记是 null。 */
    public static BsGlyphRasterizer platformRasterizer() {
        return platformRasterizer;
    }

    /**
     * 平台光栅器的某一个样式（{@link BsGlyphRasterizer#forStyle}）。
     *
     * @return 那个样式的光栅器；没登记、或者平台给不出这个样式 → null（调用方退回 {@link #platformRasterizer()} 或者别的来源）
     */
    public static BsGlyphRasterizer platformRasterizer(BsFontStyle style) {
        BsGlyphRasterizer root = platformRasterizer;
        if (root == null) return null;
        return style == null ? root : root.forStyle(style);
    }

    // ===================== 字体来源（给 BsCodeSkin 用） =====================

    /** 一份 TTF 的来源：FreeType 按需增量（{@link #incremental(FileHandle, int)}）。同一个文件给同一个来源。 */
    public static synchronized BsFontSource fromTtf(FileHandle ttf) {
        return TTF_SOURCES.computeIfAbsent(ttf.path(), key -> new BsFontSource() {
            @Override
            public BitmapFont font(int px) {
                return BsFonts.incremental(ttf, px);
            }

            @Override
            public String name() {
                return "TTF " + ttf.path();
            }
        });
    }

    /** 一个光栅器的来源（{@link #raster(BsGlyphRasterizer, int)}）。同一个光栅器给同一个来源。 */
    public static synchronized BsFontSource fromRasterizer(BsGlyphRasterizer rasterizer) {
        return RASTER_SOURCES.computeIfAbsent(rasterizer, key -> new BsFontSource() {
            @Override
            public BitmapFont font(int px) {
                return BsFonts.raster(rasterizer, px);
            }

            @Override
            public String name() {
                return "平台字体 " + rasterizer.name();
            }
        });
    }

    /**
     * <b>不给字体</b>时用的来源（{@link BsCodeSkin#build(BsTheme)} 走的就是它），按这个次序定，定了就不再变：
     * <ol>
     *   <li>登记过的平台光栅器，并且它 {@link BsGlyphRasterizer#available()}（网页上 = 浏览器字体，<b>不带字体文件</b>）；</li>
     *   <li>不然：bs-ui 自带的那份 TTF（{@link #BUNDLED_TTF}，要 {@code bs-assets-skin} 在 classpath 上）；</li>
     *   <li>再不然：libGDX 的默认字体（只有英文）。</li>
     * </ol>
     * 第 2 条就是桌面上一直以来的样子——没登记光栅器的工程，行为一个字不变。
     */
    public static synchronized BsFontSource platformFonts() {
        BsFontSource source = platformSource;
        if (source != null) return source;
        BsGlyphRasterizer rasterizer = platformRasterizer;
        if (rasterizer != null) {
            boolean usable;
            try {
                usable = rasterizer.available();
            } catch (Throwable t) {
                usable = false;
            }
            if (usable) {
                source = fromRasterizer(rasterizer);
            }
        }
        if (source == null && bundledTtfExists()) {
            source = fromTtf(Gdx.files.internal(BUNDLED_TTF));
        }
        if (source == null) {
            BitmapFont fallback = new BitmapFont();   // 默认字体不分字号，共一份
            source = new BsFontSource() {
                @Override
                public BitmapFont font(int px) {
                    return fallback;
                }

                @Override
                public String name() {
                    return "libGDX 默认字体（只有英文）";
                }
            };
        }
        platformSource = source;
        return source;
    }

    /** 自带的那份 TTF 在不在 classpath 上（要应用起来了才问得到：用 Gdx.files）。 */
    private static boolean bundledTtfExists() {
        if (Gdx.files == null) return false;
        try {
            return Gdx.files.internal(BUNDLED_TTF).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 字体数据：放的时候连 generator 一起放。 */
    private static final class Owned extends FreeTypeBitmapFontData {
        private final FreeTypeFontGenerator generator;

        Owned(FreeTypeFontGenerator generator) {
            this.generator = generator;
        }

        @Override
        public void dispose() {
            super.dispose();
            generator.dispose();
        }
    }
}
