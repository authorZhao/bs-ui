/*
 * bs-ui — Bootstrap 风格的 libGDX Scene2D UI 组件库
 * Copyright (c) 2026 bs-ui contributors
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Project home: https://github.com/authorZhao/bs-ui
 */
package cn.pingyuanren.bs.ui;

import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

/**
 * 单选按钮：基于 {@link CheckBox} + {@link ButtonGroup} 强制互斥。
 * <p>使用名为 {@code "radio"} 的 CheckBoxStyle —— BsSkinFactory 已生成对应的圆形图标
 * （未选 = 边线色的圆环，选中 = 主色的圆环 + 正中一个圆点；另有悬停、禁用两套），与方形 checkbox 视觉区分。</p>
 * <p>图标和文字之间留 {@value #GAP} 像素（{@code getImageCell()} 上加的）；libGDX 的 CheckBox 默认是贴着的。</p>
 *
 * <p><b>互斥组的建立</b>：本类不持有 static 单例（旧版本 static GROUP 会导致多屏共享、
 * 切屏后旧按钮残留）。请用 {@link BsRadioButtonGroup} 显式管理互斥：</p>
 * <pre>{@code
 * BsRadioButtonGroup group = new BsRadioButtonGroup();
 * BsRadioButton r1 = group.add(new BsRadioButton("A", skin));
 * BsRadioButton r2 = group.add(new BsRadioButton("B", skin));
 * }</pre>
 * <p>未加入任何 group 的 BsRadioButton 不参与互斥（独立可勾选，行为等同 CheckBox）。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
public class BsRadioButton extends CheckBox {

    /** 图标和文字之间留多少像素（2026-12-10：以前是 0，字贴着圆圈）。 */
    public static final float GAP = 6f;

    public BsRadioButton(String text, Skin skin) {
        this(text, skin, "radio");
    }

    public BsRadioButton(String text, Skin skin, String styleName) {
        super(text, skin, styleName);
        getImageCell().padRight(GAP);
        setSize(getPrefWidth(), getPrefHeight());     // CheckBox 的构造里已经按"不留间隔"量过一回宽了，重量一次（不放进表格、直接当普通 actor 用的那种）
    }
}
