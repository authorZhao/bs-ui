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
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用代码建的皮肤（2026-12-16）：不调 {@code BsUI.init()}、不加载烘焙好的皮肤文件；字体放进皮肤，再让
 * {@link BsSkinFactory#augmentWithBsStyles} 把 90 多个组件的样式程序化生成出来——这套皮肤<b>不需要任何图片资源</b>。
 * 演示里的 {@code MySkin}（{@code demo} 模块）是同一个东西的手写版，这个是库里现成的，不用再往自己工程里抄。
 *
 * <p>三步：</p>
 * <pre>{@code
 * BsCodeSkin skin = BsCodeSkin.build(BsDarkTheme.INSTANCE);                         // ① 不给字体：见下
 * // 或者给一份 TTF：BsCodeSkin.build(BsDarkTheme.INSTANCE, Gdx.files.internal("my-font.ttf"))
 * BsUI.registerTheme("dark", BsDarkTheme.INSTANCE, skin);                           // ② 登记；最先登记的那套自动成为当前主题
 * Skin s = BsUI.getSkin();                                                          // ③ 组件照常从这儿拿
 * }</pre>
 *
 * <p><b>字体从哪儿来</b>（{@code BsFonts} 里的字体来源）：</p>
 * <ul>
 *   <li>{@link #build(BsTheme)} <b>不给字体</b>：平台的光栅器登记了就用它（{@code BsFonts.setPlatformRasterizer}）——
 *       网页上是浏览器字体，<b>Web 包不带字体文件</b>；没登记、或者它显示不了汉字，退到 bs-ui 自带的那份 TTF，
 *       再没有就 libGDX 默认字体。实际用的是哪个：{@code BsFonts.platformFonts().name()}。</li>
 *   <li>{@link #build(BsTheme, FileHandle)} 给一份 TTF：FreeType 按需增量，用到哪个字才生成，不用给字符表。</li>
 *   <li>{@link #build(BsTheme, BsFontSource)} 来源自己定。</li>
 * </ul>
 *
 * <p>字体是<b>几套皮肤共用</b>的（{@link #font}：同一个来源、同一个字号只生成一份），所以皮肤放的时候要先把字体从自己身上摘出去
 * （{@link #dispose()}），字体留到最后由应用统一放（{@link #disposeFonts()}）：</p>
 * <pre>{@code
 * for (Skin s : BsUI.registeredSkins()) s.dispose();
 * BsCodeSkin.disposeFonts();
 * BsUI.dispose();
 * }</pre>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public final class BsCodeSkin extends Skin {

    /** 尺寸档 → 字号。皮肤里放的是 {@code default} / {@code font} / {@code font-xs} … {@code font-xxl}，组件按档取。 */
    public static final String[] SIZE_KEYS = {"xs", "sm", "md", "lg", "xl", "xxl"};
    public static final int[] SIZE_PX = {12, 14, 18, 24, 32, 48};

    /** default 字体的字号。 */
    public static final int DEFAULT_SIZE = 18;

    /** 字体缓存：来源 → {字号 → 字体}。几套皮肤共用，应用退出时 {@link #disposeFonts()} 放。 */
    private static final Map<BsFontSource, Map<Integer, BitmapFont>> FONTS = new IdentityHashMap<>();

    /** 这份皮肤里放进去的字体叫什么（都是缓存里共用的实例，释放皮肤的时候要先把它们摘出去）。 */
    private final List<String> fontKeys = new ArrayList<>();

    private BsCodeSkin() {
        super();
    }

    /**
     * 建一套主题的皮肤，<b>不给字体</b>：default + 六档尺寸都从 {@code BsFonts.platformFonts()} 来
     * （平台登记了光栅器就是它——网页上是浏览器字体，不带字体文件；不然是 bs-ui 自带的 TTF），再加 bs-ui 的程序化样式。
     */
    public static BsCodeSkin build(BsTheme theme) {
        return build(theme, BsFonts.platformFonts());
    }

    /** 建一套主题的皮肤，字体从一份 TTF 按需增量生成（随包带的、系统里的都行，不用给字符表）。 */
    public static BsCodeSkin build(BsTheme theme, FileHandle ttf) {
        return build(theme, BsFonts.fromTtf(ttf));
    }

    /** 建一套主题的皮肤，字体来源自己定：default + 六档尺寸 + bs-ui 的程序化样式。 */
    public static BsCodeSkin build(BsTheme theme, BsFontSource source) {
        BsCodeSkin skin = new BsCodeSkin();
        BitmapFont base = font(source, DEFAULT_SIZE);
        skin.addFont("default", base);
        skin.addFont("font", base);
        for (int i = 0; i < SIZE_KEYS.length; i++) {
            skin.addFont("font-" + SIZE_KEYS[i], font(source, SIZE_PX[i]));
        }
        BsSkinFactory.augmentWithBsStyles(skin, theme);
        return skin;
    }

    /** 某个来源某个字号的字体：第一次要的时候才生成，以后都给同一份（几套皮肤共用）。 */
    public static BitmapFont font(BsFontSource source, int px) {
        return FONTS.computeIfAbsent(source, key -> new HashMap<>())
                .computeIfAbsent(px, key -> source.font(px));
    }

    /**
     * 往这套皮肤里再加一个字体（比如给 KPI 大数字用的 {@code font-big-num}）。最好用 {@link #font} 从缓存里拿，
     * 这样几套皮肤共用同一份；皮肤放的时候会把它一起摘出去，不会连带放掉别的主题还在用的字体。
     */
    public BsCodeSkin addFont(String name, BitmapFont font) {
        add(name, font, BitmapFont.class);
        fontKeys.add(name);
        return this;
    }

    /**
     * 先摘掉共用的字体再放皮肤：libGDX 的 {@code Skin.dispose()} 会把它里面的 Disposable 都放掉，
     * 不摘的话一套皮肤放了，别的主题还在用的字体也跟着没了。
     */
    @Override
    public void dispose() {
        for (String key : fontKeys) {
            try {
                remove(key, BitmapFont.class);
            } catch (Throwable ignored) {
            }
        }
        // 皮肤自己的小纹理（圆角九宫格、勾选框、箭头那些）：包在 Drawable 里头，Skin.dispose() 只放实现了 Disposable 的，
        // 这些要单独放
        BsSkinFactory.disposeSkinTextures(this);
        super.dispose();
    }

    /** 放掉全部字体（应用退出、皮肤都放完了以后调）。光栅字体连它打包字形的那几页位图一起放。 */
    public static void disposeFonts() {
        for (Map<Integer, BitmapFont> fonts : FONTS.values()) {
            for (BitmapFont font : fonts.values()) {
                try {
                    BsFonts.dispose(font);
                } catch (Throwable ignored) {
                }
            }
        }
        FONTS.clear();
    }
}
