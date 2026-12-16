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

/**
 * 字形光栅器（平台 SPI）：把码点画成位图 + 度量。{@link BsRasterFontData} 拿它<b>懒生成</b> {@code BitmapFont} 的字形——
 * 用到哪个字才画哪个，不需要字体文件，也不需要字符表。搬自 gdx-md 的 {@code GlyphRasterizer}（2026-11-30），2026-12-16 下沉到这儿。
 *
 * <p>谁来实现：</p>
 * <ul>
 *   <li><b>网页</b>（TeaVM）：{@code BsJsGlyphRasterizer}——浏览器 Canvas 2D 的 {@code fillText} 画字、系统字体栈出字，
 *       <b>Web 包不带字体文件、不带 freetype.js</b>（在 bs-ui 仓库的 {@code teavm} 模块里，照抄进你的工程就行）。</li>
 *   <li><b>桌面</b>：想不读字体文件也行，拿 Java2D 画（仓库里有个演示用的 {@code AwtGlyphRasterizer}）；
 *       不注册光栅器就是老样子——FreeType 读 TTF。</li>
 * </ul>
 *
 * <p>位图与偏移量的约定同 gdx-freetype 的 {@code bitmap_left} / {@code bitmap_top}：位图行 0 = 字形顶，
 * 这样 {@link BsRasterFontData} 可以直接套 FreeType 非翻转字体的度量公式，Label / BitmapFontCache 一行都不用改。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public interface BsGlyphRasterizer {

    /** 字体描述（日志 / 界面展示用），比如"浏览器字体 Segoe UI / Microsoft YaHei"。 */
    String name();

    /**
     * 能不能显示常用汉字。false = 这个平台没有中文字体，调用方该退回自带的字体文件
     * （{@code BsFonts.platform()} 就是这么判的）。只做西文界面的可以不管它。
     */
    default boolean available() {
        return true;
    }

    /**
     * 换一个样式的光栅器（同一套画法，换一个字体栈 / 字重 / 斜体）。
     *
     * @return 对应 {@code style} 的光栅器；平台给不出这个样式返回 null（调用方退回常规样式或者别的来源）
     */
    default BsGlyphRasterizer forStyle(BsFontStyle style) {
        return null;
    }

    /** 字号级度量（像素）：ascent = 基线到字体顶，descent 为负数，lineHeight = ascent − descent。 */
    Metrics metrics(int px);

    /**
     * 单个码点的位图（行 0 = 字形顶）。
     *
     * @return null = 没有字形（调用方跳过这个字、或者换回退字体）；{@link Raster#pixmap()} 为 null = 空白字符（只前进，不画）
     */
    Raster rasterize(int codePoint, int px);

    /**
     * @param ascent        基线到字体顶
     * @param descent       基线到字体底，负数
     * @param lineHeight    行高 = ascent − descent
     * @param capHeight     大写字母的高
     * @param xHeight      小写 x 的高
     * @param spaceAdvance  空格的前进宽度
     */
    record Metrics(float ascent, float descent, float lineHeight, float capHeight, float xHeight, float spaceAdvance) {
    }

    /**
     * @param pixmap   字形位图（RGBA8888，白色 + alpha 覆盖度；RGB 恒白、只让 alpha 变——线性过滤才不会把细横杠插成灰杠）
     * @param left     位图左边相对笔位置的水平偏移（FreeType bitmap_left；通常 ≤ 0）
     * @param top      位图顶边到基线的距离（FreeType bitmap_top；通常 &gt; 0）
     * @param advance  笔的前进宽度
     */
    record Raster(Pixmap pixmap, int left, int top, int advance) {
    }
}
