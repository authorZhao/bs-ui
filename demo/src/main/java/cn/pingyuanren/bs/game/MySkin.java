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

package cn.pingyuanren.bs.game;

import cn.pingyuanren.bs.ui.BsFonts;
import cn.pingyuanren.bs.ui.BsSkinFactory;
import cn.pingyuanren.bs.ui.BsTheme;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用代码建出来的皮肤（2026-12-16，照 gdx-md 的 {@code MdSkin}）：不调 {@code BsUI.init()}、不加载烘焙好的皮肤文件，
 * 字体从一份 TTF <b>按需增量</b>生成，样式由 {@link BsSkinFactory#augmentWithBsStyles} 程序化生成。
 * 真实项目里照这个类写自己的就行，名字随便起。
 *
 * <p>三步：</p>
 * <pre>{@code
 * FileHandle ttf = Gdx.files.internal("my-font.ttf");          // 自己的字体：随包带的、系统里的都行，不用给字符集
 * BsUI.registerTheme("dark", BsDarkTheme.INSTANCE, MySkin.build(BsDarkTheme.INSTANCE, ttf));
 * BsUI.setTheme("dark");
 * Skin skin = BsUI.getSkin();                                    // 组件照常从这儿拿
 * }</pre>
 *
 * <p>字体是<b>几套皮肤共用</b>的（{@link #font}：同一个字号只生成一份），所以皮肤放的时候要先把字体从自己身上摘出去
 * （{@link #dispose()}），字体留到最后由应用统一放（{@link #disposeFonts()}）。</p>
 *
 * <p>增量字体（{@link BsFonts#incremental}）：启动只烘焙缺省字符集（ASCII 加几个常用的），汉字这些头一回画到才生成——
 * 所以不用给字符表，启动也不慢。generator 跟着字体走，{@code font.dispose()} 的时候才放。</p>
 *
 * <p>网页字体版上（Web 启动器登记了平台光栅器：字由浏览器画，不带字体文件和 freetype.js）{@code ttf} 给不给都走平台字体，
 * 所以用这个类的演示应用在 {@code :teavm:buildWebFont} / {@code :teavm:releasePak} 里不用改，见 {@link #font}。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public final class MySkin extends Skin {

    /** 尺寸档 → 字号。皮肤里放的是 {@code default} / {@code font} / {@code font-xs} … {@code font-xxl}，组件按档取。 */
    public static final String[] SIZE_KEYS = {"xs", "sm", "md", "lg", "xl", "xxl"};
    public static final int[] SIZE_PX = {12, 14, 18, 24, 32, 48};

    /** default 字体的字号。 */
    public static final int DEFAULT_SIZE = 18;

    /** 字体缓存：{@code 字体文件:字号} → 字体。几套皮肤共用，应用退出时 {@link #disposeFonts()} 放。 */
    private static final Map<String, BitmapFont> FONTS = new HashMap<>();

    /** 这份皮肤里放进去的字体叫什么（都是缓存里共用的实例，释放皮肤的时候要先把它们摘出去）。 */
    private final List<String> fontKeys = new ArrayList<>();

    private MySkin() {
        super();
    }

    /** 建一套主题的皮肤：default + 六档尺寸的增量字体 + bs-ui 的程序化样式。 */
    public static MySkin build(BsTheme theme, FileHandle ttf) {
        MySkin skin = new MySkin();
        BitmapFont base = font(ttf, DEFAULT_SIZE);
        skin.addFont("default", base);
        skin.addFont("font", base);
        for (int i = 0; i < SIZE_KEYS.length; i++) {
            skin.addFont("font-" + SIZE_KEYS[i], font(ttf, SIZE_PX[i]));
        }
        BsSkinFactory.augmentWithBsStyles(skin, theme);
        return skin;
    }

    /**
     * 某个字号的字体：第一次要的时候才生成，以后都给同一份。给了 TTF 就从它增量生成；<b>不给</b>（null），或者启动器登记了
     * 平台光栅器（{@link BsFonts#platformRasterizer()}：网页字体版，字由浏览器画，包里不带字体文件和 freetype.js），
     * 就走平台字体（{@link BsFonts#platformFonts()}）——这时候给了 TTF 也不用，所以演示应用在网页字体版上不用改。
     */
    public static BitmapFont font(FileHandle ttf, int size) {
        boolean platform = ttf == null || BsFonts.platformRasterizer() != null;
        return FONTS.computeIfAbsent((platform ? "platform" : ttf.path()) + ":" + size,
                key -> platform ? BsFonts.platformFonts().font(size) : BsFonts.incremental(ttf, size));
    }

    /**
     * 往这套皮肤里再加一个字体（比如给 KPI 大数字用的 {@code font-big-num}）。最好用 {@link #font} 从缓存里拿，
     * 这样几套皮肤共用同一份；皮肤放的时候会把它一起摘出去，不会连带放掉别的主题还在用的字体。
     */
    public MySkin addFont(String name, BitmapFont font) {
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

    /** 放掉全部字体（应用退出、皮肤都放完了以后调）。平台字体（光栅字体）连它打包字形的那几页位图一起放。 */
    public static void disposeFonts() {
        for (BitmapFont font : FONTS.values()) {
            try {
                BsFonts.dispose(font);
            } catch (Throwable ignored) {
            }
        }
        FONTS.clear();
    }
}
