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

import cn.pingyuanren.bs.ui.BsCodeSkin;
import cn.pingyuanren.bs.ui.BsFonts;
import com.badlogic.gdx.graphics.g2d.BitmapFont;

/**
 * 字体来源：按字号给字体。{@link BsCodeSkin#build(BsTheme, BsFontSource)} 建皮肤的时候每一档字号问它要一份；
 * 现成的三种都在 {@link BsFonts} 里——
 * <pre>{@code
 * BsFonts.platformFonts()                                   // 不给字体：平台字体（网页上 = 浏览器字体），没有再退到 bs-ui 自带的 TTF
 * BsFonts.fromTtf(Gdx.files.internal("my-font.ttf"))       // 一份 TTF：FreeType 按需增量
 * BsFonts.fromRasterizer(BsFonts.platformRasterizer())     // 指定一个光栅器
 * }</pre>
 *
 * <p>自己实现的话记住两条：同一个来源、同一个字号每次给<b>同一份</b>字体（皮肤这儿会再缓存一层，按来源算）；
 * 每回 {@link #font} 真新建了字体的话，放的时候要能找得到——{@link BsCodeSkin#disposeFonts()} 放的是它缓存过的那些。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
@FunctionalInterface
public interface BsFontSource {

    /** 这个字号（像素）的字体。 */
    BitmapFont font(int px);

    /** 描述（日志 / 界面展示用），比如"浏览器字体 Segoe UI / Microsoft YaHei"。 */
    default String name() {
        return getClass().getSimpleName();
    }
}
