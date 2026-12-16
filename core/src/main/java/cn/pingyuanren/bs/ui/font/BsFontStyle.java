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

/**
 * 字体样式：一个"族"加字重、斜不斜体。向 {@link BsGlyphRasterizer} 要某个样式的光栅器时用
 * （{@link BsGlyphRasterizer#forStyle}）。
 *
 * <p>"族"是约定，不是字体名：{@link #SANS} / {@link #SERIF} / {@link #MONO} 三个是每个平台的光栅器都该认得的；
 * 别的名字（{@code "LXGW WenKai"}、{@code "JetBrains Mono"} 这些）光栅器认不认看它自己——网页那个直接把它当 CSS 的
 * font-family 用，所以页面上用 {@code @font-face} 登记过的网页字体，写名字就能用；认不出返回 null，调用方自己退回别的样式。</p>
 *
 * @param family  族（见上）
 * @param weight  字重（CSS 的那套数：400 常规、700 粗）；{@link #bold()} 是 600 起算粗
 * @param italic  斜体
 * @author authorZhao
 * @since 2026-12-16
 */
public record BsFontStyle(String family, int weight, boolean italic) {

    /** 无衬线（正文字体）。 */
    public static final String SANS = "sans";
    /** 衬线。 */
    public static final String SERIF = "serif";
    /** 等宽（代码字体）。 */
    public static final String MONO = "mono";

    /** 常规字重。 */
    public static final int NORMAL = 400;
    /** 粗体字重。 */
    public static final int BOLD = 700;

    /** 缺省样式：无衬线、常规、不斜。 */
    public static final BsFontStyle DEFAULT = new BsFontStyle(SANS, NORMAL, false);

    public BsFontStyle {
        if (family == null || family.isBlank()) {
            throw new IllegalArgumentException("family 不能为空");
        }
    }

    /** 常规字重、不斜。 */
    public BsFontStyle(String family) {
        this(family, NORMAL, false);
    }

    /** 不斜。 */
    public BsFontStyle(String family, int weight) {
        this(family, weight, false);
    }

    /** 算不算粗体（600 起）。 */
    public boolean bold() {
        return weight >= 600;
    }

    @Override
    public String toString() {
        return family + (bold() ? " bold" : " normal") + (italic ? " italic" : "");
    }
}
