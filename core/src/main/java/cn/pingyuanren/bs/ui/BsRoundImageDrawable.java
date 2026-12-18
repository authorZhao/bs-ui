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
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/**
 * 裁成圆角的 {@link TextureRegionDrawable}（圆角半径取短边的一半就是正圆）：碰到画得了 GPU 形状的批处理器，由着色器在画的时候裁——
 * 边是一道一屏幕像素宽的渐变，多大的尺寸、停在小数位置上都不出锯齿；别的 batch 才在 CPU 上抠一张位图（老画法）。
 * 头像用（2026-12-18）：{@code BsAvatar} / {@code BsComment} / {@code BsProfileCard} / {@code BsProfilePanel} 的圆形头像，
 * 经 {@link BsSkinFactory#makeRoundDrawable} 拿到的都是它。
 *
 * <p><b>为什么改</b>：以前一律在 CPU 上抠——先把图拉成一张 size×size 的位图，再把圆外画成透明，是硬边；而且只在建的时候按当时的尺寸抠一次，
 * 之后一放大（演示里 {@code image()} 写在 {@code size()} 前面：按 40 抠的、画成 56）台阶跟着放大。现在贴图原样交给着色器：
 * 不读回像素、不另建贴图，尺寸是画的时候才知道的，先后不要紧。</p>
 *
 * <p><b>铺满</b>：贴图的宽高比和要画的那一块不一样时居中裁掉多出来的，不拉伸（Bootstrap 头像的做法；以前是硬拉成正方形）。
 * {@code roundness} 给 0 就是不裁圆角、只铺满的矩形。</p>
 *
 * <p><b>贴图归谁</b>：它直接用 source 的那张贴图，不另建——source 的贴图得跟着它一起活着，别在用的时候放掉
 * （见 {@link BsSkinFactory#makeRoundDrawable}）。</p>
 *
 * <p><b>几条要知道的</b>：
 * <ul>
 *  <li>颜色取 batch 现在的色（{@code Image.setColor} 染色那一套）。</li>
 *  <li>{@code Image} 自己带了缩放 / 旋转的时候走的是 {@link #draw(Batch, float, float, float, float, float, float, float, float, float)}：
 *     那儿把缩放和旋转交给 batch 的变换矩阵，照旧裁（每回多两次 flush）。</li>
 *  <li>普通的 SpriteBatch 上，画的时候 batch 上不能挂着别的着色器（同 {@link BsQuad#roundRect}：它画完换回的是 batch 自己的着色器）。</li>
 *  <li>{@link #getRegion()} 给的是原图——把它当普通贴图用的代码不受影响。
 *     {@link #tint(Color)} 出来的是个普通的 SpriteDrawable，<b>不裁</b>。</li>
 * </ul></p>
 *
 * @author authorZhao
 * @since 2026-12-18
 */
public class BsRoundImageDrawable extends TextureRegionDrawable {
    /** 圆角半径是短边的一半的几倍（0～1；1 = 正圆）。 */
    private final float roundness;
    /** CPU 上抠好的那张（退路用），和抠的时候的边长。 */
    private TextureRegion masked;
    private int maskedSize;
    /** 算变换矩阵用的（界面都在渲染线程上画，共用无妨）。 */
    private static final Matrix4 SAVED = new Matrix4(), LOCAL = new Matrix4();

    /**
     * @param source    原图
     * @param roundness 圆角半径是短边的一半的几倍（1 = 正圆；超过 1 按 1 算）
     * @param prefSize  偏好尺寸的边长（一块正方形，同以前抠好的那张；布局上和以前一样）
     */
    public BsRoundImageDrawable (TextureRegion source, float roundness, float prefSize) {
        super(source);
        this.roundness = Math.max(0f, Math.min(1f, roundness));
        setMinSize(Math.max(1f, prefSize), Math.max(1f, prefSize));
    }

    @Override
    public void draw (Batch batch, float x, float y, float width, float height) {
        float side = Math.min(width, height);
        float radius = roundness * side / 2f;
        if (!BsQuad.roundImage(batch, getRegion(), x, y, width, height, radius, batch.getColor())) {
            // 退路（画不了 GPU 的形状）：CPU 上抠好的那张
            batch.draw(masked(side, radius), x, y, width, height);
        }
    }

    /**
     * 带缩放和旋转的那一种（{@code Image} 自己设了 scale / rotation 的时候走的是它）。
     * GPU 那条路只画得了正着的矩形：把缩放和旋转交给 batch 的变换矩阵，画完换回去
     * （同 Actor 自己带变换时 {@code applyTransform} 的做法：绕 origin 转、绕 origin 缩放）。
     */
    @Override
    public void draw (Batch batch, float x, float y, float originX, float originY, float width, float height, float scaleX, float scaleY,
                      float rotation) {
        if (scaleX == 1f && scaleY == 1f && rotation == 0f) {
            draw(batch, x, y, width, height);
            return;
        }
        float side = Math.min(width, height);
        float radius = roundness * side / 2f;
        float cx = x + originX, cy = y + originY;        // 旋转、缩放绕的那一点
        SAVED.set(batch.getTransformMatrix());
        LOCAL.set(SAVED);
        // 绕 (cx, cy) 转、缩放：p' = c + R·S·(p − c)。给进来的 x、y 是绝对坐标，所以最后减掉的是整个 c，不是 origin
        LOCAL.translate(cx, cy, 0f);
        LOCAL.rotate(0f, 0f, 1f, rotation);
        LOCAL.scale(scaleX, scaleY, 1f);
        LOCAL.translate(-cx, -cy, 0f);
        batch.setTransformMatrix(LOCAL);
        boolean drawn;
        try {
            drawn = BsQuad.roundImage(batch, getRegion(), x, y, width, height, radius, batch.getColor());
        } finally {
            batch.setTransformMatrix(SAVED);
        }
        if (!drawn) {
            // 退路：贴 CPU 上抠好的那张，缩放和旋转交给 batch
            batch.draw(masked(side, radius), x, y, originX, originY, width, height, scaleX, scaleY, rotation);
        }
    }

    /** 老画法用的那张：CPU 上抠好的位图（硬边）。按现在画出来的边长抠，边长变了重抠（上一张放掉）。 */
    private TextureRegion masked (float side, float radius) {
        int size = Math.max(1, Math.round(side));
        if (masked == null || maskedSize != size) {
            if (masked != null) masked.getTexture().dispose();
            masked = BsSkinFactory.maskOnCpu(getRegion(), size, radius * size / side);
            maskedSize = size;
        }
        return masked;
    }
}
