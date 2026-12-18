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

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/**
 * 实心圆的 {@link TextureRegionDrawable}：碰到画得了 GPU 形状的批处理器，不贴那张位图，让着色器现画一个圆——
 * 真圆、边是一道一屏幕像素宽的渐变，拉多大都不出锯齿；别的 batch 照常贴那张位图（{@code fillCircle} 画的，硬边）。
 * 占位头像（纯色的圆、首字母头像的底）用它（2026-12-18）：{@link BsSkinFactory#circleDrawable} 和皮肤里的 {@code bs-circle} 都是它。
 *
 * <p>颜色取 batch 现在的色：位图是白的，{@code Image.setColor} 染色那一套照旧。
 * 圆画在 {@code (x, y, width, height)} 的正中、直径取短边——以前格子不是正方的时候会被拉成椭圆。</p>
 *
 * @author authorZhao
 * @since 2026-12-18
 */
public class BsCircleDrawable extends TextureRegionDrawable {

    public BsCircleDrawable (TextureRegion region) {
        super(region);
    }

    @Override
    public void draw (Batch batch, float x, float y, float width, float height) {
        float side = Math.min(width, height);
        // 画不了（没有 GL、着色器编不过、batch 不认）的时候 roundRect 返回 false：照常贴那张位图
        if (BsQuad.roundRect(batch, x + (width - side) / 2f, y + (height - side) / 2f, side, side, side / 2f, batch.getColor(), null, 0f)) {
            return;
        }
        super.draw(batch, x, y, width, height);
    }
}
