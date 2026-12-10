/*
 * bs-ui — Bootstrap 风格的 libGDX Scene2D UI 组件库
 * Copyright (c) 2026 bs-ui contributors
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at the MPL/2.0/.
 *
 * Project home: https://github.com/authorZhao/bs-ui
 */
package cn.pingyuanren.bs.ui;

import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

/**
 * 勾选框（多选，各自独立）。薄封装：用 bs-ui 皮肤的 {@code "default"} CheckBoxStyle。
 * <p>图标是圆角方框（没勾 = 边线色的边框 + 底色，勾上 = 主色铺满 + 白色的勾），另有悬停、禁用两套；
 * 图标和文字之间留 {@value #GAP} 像素（{@code getImageCell()} 上加的），libGDX 的 CheckBox 默认是贴着的。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
public class BsCheckBox extends CheckBox {

    /** 图标和文字之间留多少像素（2026-12-10：以前是 0，字贴着方框）。 */
    public static final float GAP = 6f;

    public BsCheckBox(String text, Skin skin) {
        super(text, skin);
        getImageCell().padRight(GAP);
        setSize(getPrefWidth(), getPrefHeight());     // CheckBox 的构造里已经按"不留间隔"量过一回宽了，重量一次（不放进表格、直接当普通 actor 用的那种）
    }
}
