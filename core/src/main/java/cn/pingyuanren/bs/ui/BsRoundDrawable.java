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

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;

/**
 * 圆角的 {@link NinePatchDrawable}，可是碰到 {@link BsQuadBatch} 的时候不贴那张栅格的小图——让批处理器用 GPU 的距离场现画：
 * 真圆角、边上一道平滑的渐变，拉多长多宽都不出锯齿、不发虚。
 *
 * <p>别的 batch（普通的 SpriteBatch、无头自检里那些）照常贴那块九宫格。所以它还是 NinePatchDrawable：皮肤包的导出、
 * 把它当九宫格用的代码，都不受影响。</p>
 *
 * <p>皮肤里凡是 {@code BsSkinFactory.roundRect / outlineRoundRect} 做出来的都是它（2026-12-11）：按钮的底、滑块的轨和钮、
 * 进度条的轨和填充、滚动面板的轨、输入框、列表、提示条、菜单项……</p>
 *
 * @author authorZhao
 * @since 2026-12-11
 */
public class BsRoundDrawable extends NinePatchDrawable {
    // transient：导出皮肤包（Json）的时候别把它们也写进去
    private final transient Color fill;
    private final transient Color border;
    private final transient float radius;
    private final transient float borderWidth;

    /**
     * @param patch       那块栅格的九宫格（退路、导出的时候用）
     * @param fill        铺底的颜色；null = 只描边
     * @param border      边线的颜色；null 或 {@code borderWidth} 不大于 0 = 没有边线
     * @param radius      圆角半径
     * @param borderWidth 边线粗细
     */
    public BsRoundDrawable (NinePatch patch, Color fill, Color border, float radius, float borderWidth) {
        super(patch);
        boolean outlined = border != null && borderWidth > 0f;
        this.fill = fill == null ? null : new Color(fill);
        this.border = outlined ? new Color(border) : null;
        this.radius = Math.max(0f, radius);
        this.borderWidth = outlined ? borderWidth : 0f;
    }

    @Override
    public void draw (Batch batch, float x, float y, float width, float height) {
        if (batch instanceof BsQuadBatch quads && quads.shapesReady()) {
            quads.roundRect(x, y, width, height, radius, fill, border, borderWidth);
            return;
        }
        super.draw(batch, x, y, width, height);
    }
}
