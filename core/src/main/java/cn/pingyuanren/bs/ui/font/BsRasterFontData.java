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
package cn.pingyuanren.bs.ui.font;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.BitmapFont.BitmapFontData;
import com.badlogic.gdx.graphics.g2d.BitmapFont.Glyph;
import com.badlogic.gdx.graphics.g2d.PixmapPacker;
import com.badlogic.gdx.graphics.g2d.PixmapPacker.PixmapPackerRectangle;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntSet;
import lombok.extern.slf4j.Slf4j;

/**
 * 字形<b>懒生成</b>的 {@link BitmapFontData}：字形由平台 {@link BsGlyphRasterizer} 现画现打包进 {@link PixmapPacker} 的纹理页，
 * 首次画到才光栅化——同 FreeType 增量字体，只是不读字体文件。度量约定同 FreeType 非翻转字体，
 * 所以 Label / BitmapFontCache 不用改。搬自 gdx-md 的 {@code RasterBitmapFontData}（2026-11-30），2026-12-16 下沉到这儿。
 *
 * <p>用法走 {@code BsFonts.raster(光栅器, 字号)}，别自己 new：
 * {@code data = new BsRasterFontData(r, px); font = new BitmapFont(data, data.regions(), false); font.setOwnsTexture(true);}
 * 放的时候 {@code BsFonts.dispose(font)}——{@code BitmapFont.dispose()} 只放得上显卡的贴图页，页的位图要 {@link #dispose()}。</p>
 *
 * <p>纹理页更新同 FreeType 增量字体那条路：pack 只把位图画进页、标脏，新字形进来就整页 {@code glTexImage2D} 重传。
 * 不开 {@code PixmapPacker.packToTexture}（子图 {@code glTexSubImage2D} 上传）——TeaVM 后端那条路传上去的是花屏。</p>
 *
 * <p>只认基本平面里的字（{@code char}），同 libGDX 的增量字体。没有 GL 的地方（无头自检）别用：要建贴图。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
@Slf4j
public final class BsRasterFontData extends BitmapFontData implements Disposable {

    /** 页尺寸（像素）：每来一个新字形就整页重传一次，页太大首屏会卡；512 ≈ 1MB / 次。 */
    public static final int PAGE_PX = 512;

    private static final Texture.TextureFilter MIN = Texture.TextureFilter.Linear;
    private static final Texture.TextureFilter MAG = Texture.TextureFilter.Linear;

    private final BsGlyphRasterizer rasterizer;
    private final int px;
    /** 字体顶到基线的距离（FreeType 的 baseLine；yoffset 公式要用减掉 capHeight 之前的 ascent）。 */
    private final float ascender;
    private final PixmapPacker packer = new PixmapPacker(PAGE_PX, PAGE_PX, Pixmap.Format.RGBA8888, 1, false,
            new PixmapPacker.GuillotineStrategy());
    private final Array<TextureRegion> regions = new Array<>();
    private boolean warnedMissing;
    /** 问过、确认没有字形的字（别每次都重新画一遍去试）。 */
    private final IntSet missing = new IntSet();
    /** 已经画出来、确定有字形的字。 */
    private final IntSet have = new IntSet();

    public BsRasterFontData(BsGlyphRasterizer rasterizer, int px) {
        this.rasterizer = rasterizer;
        this.px = px;
        BsGlyphRasterizer.Metrics m = rasterizer.metrics(px);
        ascender = m.ascent();
        flipped = false;
        ascent = m.ascent();
        descent = m.descent();
        lineHeight = m.lineHeight();
        capHeight = m.capHeight();
        xHeight = m.xHeight();
        spaceXadvance = m.spaceAdvance();
        ascent -= capHeight;   // 同 FreeType：ascent = cap 行到字形顶
        down = -lineHeight;
        // 先塞一个 1×1 透明位图：packer 要有东西才建页，BitmapFont 构造又要求至少一页纹理
        Pixmap seed = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        seed.setColor(0);
        seed.fill();           // TeaVM 后端的 new Pixmap 不清零（桌面 LWJGL 是零填充），种子位图得自己抹透明
        packer.pack(seed);
        seed.dispose();
        packer.updateTextureRegions(regions, MIN, MAG, false);
    }

    /** 画字的那个光栅器。 */
    public BsGlyphRasterizer rasterizer() {
        return rasterizer;
    }

    /** 字号（像素）。 */
    public int px() {
        return px;
    }

    /** 纹理页（给 {@code BitmapFont} 构造用，页数会随字形增长）。 */
    public Array<TextureRegion> regions() {
        return regions;
    }

    @Override
    public Glyph getGlyph(char ch) {
        Glyph glyph = super.getGlyph(ch);
        if (glyph != null) return glyph;
        BsGlyphRasterizer.Raster r = rasterizer.rasterize(ch, px);
        glyph = new Glyph();
        glyph.id = ch;
        if (r == null) {
            // 没字形（豆腐块）：不画、不前进，等同跳过；只提示一次，免得刷屏
            missing.add(ch & 0xffff);
            if (!warnedMissing) {
                warnedMissing = true;
                log.warn("字体缺字，已跳过：U+{}（{}px）", Integer.toHexString(ch).toUpperCase(), px);
            }
        } else {
            have.add(ch & 0xffff);
            glyph.xadvance = r.advance();
            Pixmap pixmap = r.pixmap();
            if (pixmap != null) {   // 空白字符 pixmap 为 null：宽高 0，只前进
                glyph.width = pixmap.getWidth();
                glyph.height = pixmap.getHeight();
                glyph.xoffset = r.left();
                glyph.yoffset = -(glyph.height - r.top()) - (int) ascender;   // 同 FreeType createGlyph（非翻转）
                PixmapPackerRectangle rect = packer.pack(pixmap);
                glyph.page = packer.getPages().indexOf(rect.page, true);
                glyph.srcX = rect.getX();
                glyph.srcY = rect.getY();
                // pack 已把位图画进页位图并标脏：这里整页重传（同 FreeType 增量），新页也在这里补 region
                packer.updateTextureRegions(regions, MIN, MAG, false);
                setGlyphRegion(glyph, regions.get(glyph.page));
                pixmap.dispose();
            }
        }
        setGlyph(ch, glyph);
        return glyph;
    }

    /**
     * 这个字有没有字形（没有的，排版的一方该换回退字体，不会画成豆腐块）。不建纹理，只要光栅器画一遍。
     * 只认基本平面里的字。
     */
    public boolean hasGlyph(char ch) {
        if (missing.contains(ch & 0xffff)) return false;
        if (have.contains(ch & 0xffff)) return true;
        return rasterizer.rasterize(ch, px) != null;
    }

    /** 放打包器（没上显卡的那些页位图）；上显卡的贴图页由 {@code BitmapFont.dispose()} 放。走 {@code BsFonts.dispose(font)} 一起放。 */
    @Override
    public void dispose() {
        packer.dispose();
    }
}
