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

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeBitmapFontData;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.Hinting;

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
 * <p>没有 GL 的地方（无头自检）别调：烘焙要显卡的贴图。</p>
 *
 * @author authorZhao
 * @since 2026-12-11
 */
public final class BsFonts {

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
