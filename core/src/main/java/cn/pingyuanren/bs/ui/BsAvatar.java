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

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Scaling;

/**
 * Bootstrap 风格头像（Avatar）—— 独立的头像组件。
 *
 * <p>支持 CIRCLE / ROUNDED / SQUARE 三种形状，可选右下角在线状态点或自定义徽章。
 * 与 {@link BsProfileCard} 内嵌头像的区别：BsAvatar 是原子组件，
 * 单独用作列表项/导航栏/卡片角落的小头像。</p>
 *
 * <p>用法：</p>
 * <pre>{@code
 * BsAvatar avatar = new BsAvatar(skin)
 *         .image(myDrawable)
 *         .size(48)
 *         .shape(BsAvatar.Shape.CIRCLE)
 *         .online(true);
 * stage.addActor(avatar);
 * }</pre>
 *
 * <p><b>2026-12-18 起</b>：
 * <ul>
 *  <li>圆形 / 圆角头像由着色器在画的时候裁（{@link BsRoundImageDrawable}），边是平滑的、多大的尺寸都不糊；
 *      {@code image()} / {@code size()} / {@code shape()} 谁先谁后都一样。以前 {@code image()} 那一刻就按当时的尺寸在 CPU 上把圆抠死了——
 *      硬边，写在 {@code size()} 前面的话之后一放大台阶跟着放大，{@code shape()} 写在它后面也不生效（ROUNDED 其实是方的，或者根本还是圆的）。</li>
 *  <li>ROUNDED 是真的圆角了（半径 = 短边的 1/8，同 Bootstrap 的圆角头像）。三种形状都是<b>铺满</b>的：图不是正方形的时候居中裁掉多出来的，
 *      不拉伸（以前是硬拉成正方形）。</li>
 *  <li>不给图的时候占位是<b>底色的圆</b>（同形状），以前是一块方。</li>
 *  <li>在线状态点是 GPU 画的绿圆 + 白边；以前是字体里的「●」垫在一个白底的方块上。</li>
 * </ul></p>
 * @author authorZhao
 * @since 2026-07-16
 */
public class BsAvatar extends Table {

    public enum Shape { CIRCLE, ROUNDED, SQUARE }

    /** ROUNDED 的圆角半径是短边的一半的这么多倍：Bootstrap 的圆角头像是在 3rem 的头像上用 0.375rem 的圆角，也就是 1/8 条边。 */
    private static final float ROUNDED_ROUNDNESS = 0.25f;
    /** 在线状态点外头那圈白边多粗（像素）。 */
    private static final float DOT_RING = 2f;
    /** 画的时候临时放颜色的（顶点里马上取走，不留着）；界面都在渲染线程上画，共用无妨。 */
    private static final Color INK = new Color(), INK2 = new Color(), SAVED = new Color();

    private final Image image;
    private final Container<Image> imgWrap;
    private final Table badgeLayer;
    private float avatarSize = 40;
    private Shape shape = Shape.CIRCLE;
    private Color bgColorOverride = null;
    /** 调 image() 时给的图；没调过 image() 的时候不碰 Image。 */
    private Drawable source;
    private boolean imageSet;
    /** 占位头像的"图"：一块白的，染上底色（全进程一张；它是 new Texture(Pixmap) 来的，那张位图一直留着，见 applyImage）。 */
    private static TextureRegionDrawable white;

    /** V2：颜色存放在 skin，字段初始化时无法访问 skin。 */
    private Color bgColor() { return bgColorOverride != null ? bgColorOverride : BsPalette.SECONDARY.getMain(); }

    public BsAvatar(Skin skin) {
        image = new Image();
        image.setScaling(Scaling.fit);
        imgWrap = new Container<>(image);
        imgWrap.fill();
        imgWrap.size(avatarSize);
        badgeLayer = new Table();
        badgeLayer.setVisible(false);

        // 用 Stack 把头像和徽章层叠
        Stack stack = new Stack();
        stack.add(imgWrap);
        stack.add(badgeLayer);
        add(stack).size(avatarSize, avatarSize);
    }

    /**
     * 设置头像图片。null = 占位：底色的圆（同形状）。
     * <p>圆是画的时候才裁的（2026-12-18），所以这一句写在 {@link #size} / {@link #shape} 前面还是后面都一样。</p>
     */
    public BsAvatar image(Drawable d) {
        imageSet = true;
        source = d;
        applyImage();
        return this;
    }

    /** 头像尺寸（正方形边长）。 */
    public BsAvatar size(float s) {
        this.avatarSize = s;
        imgWrap.size(s);
        getCells().first().size(s, s);
        invalidateHierarchy();
        return this;
    }

    /** 头像形状。三种都是铺满的；CIRCLE / ROUNDED 由着色器裁（边平滑）。 */
    public BsAvatar shape(Shape s) { this.shape = s; applyImage(); return this; }

    public BsAvatar bgColor(Color c) { this.bgColorOverride = c; applyImage(); return this; }

    /**
     * 按现在的图、形状、底色给 Image 换上该画的。{@link #image} / {@link #shape} / {@link #bgColor} 都走这儿，
     * 所以它们谁先谁后都一样。
     */
    private void applyImage() {
        if (!imageSet) return;
        image.setColor(source == null ? bgColor() : Color.WHITE);   // 有图不染色；占位拿底色染那块白的
        if (source == null) {
            if (white == null) {
                // 这张位图不放：退路（画不了 GPU 的形状）要从贴图把像素读回 CPU，放了它读的就是已经释放的内存
                Pixmap pix = new Pixmap(4, 4, Pixmap.Format.RGBA8888);
                pix.setColor(Color.WHITE);
                pix.fill();
                Texture tex = new Texture(pix);
                tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                white = new TextureRegionDrawable(new TextureRegion(tex));
            }
            image.setDrawable(masked(white));
        } else {
            image.setDrawable(masked(source));
        }
    }

    /**
     * 按 {@link #shape} 把一块图裁出形状。三种都是铺满的（宽高比不对就居中裁掉多出来的）：CIRCLE 是正圆、ROUNDED 是小圆角、
     * SQUARE 不裁圆角（边还是平滑的）。
     */
    private Drawable masked(Drawable d) {
        float roundness = shape == Shape.CIRCLE ? 1f : shape == Shape.ROUNDED ? ROUNDED_ROUNDNESS : 0f;
        return BsSkinFactory.makeRoundDrawable(d, (int) avatarSize, roundness);
    }

    /** 右下角在线状态点（true = 绿点 online，false = 隐藏）。 */
    public BsAvatar online(boolean isOnline) {
        badgeLayer.clearChildren();
        badgeLayer.setVisible(isOnline);
        if (!isOnline) return this;
        float dotSize = Math.max(10, avatarSize * 0.28f);
        badgeLayer.add(new Dot()).size(dotSize, dotSize).expand().bottom().right();
        return this;
    }

    /** 自定义右下角徽章（任意 drawable，如未读数）。 */
    public BsAvatar badge(Drawable d) {
        badgeLayer.clearChildren();
        badgeLayer.setVisible(true);
        Image bi = new Image(d);
        bi.setScaling(Scaling.fit);
        Container<Image> wrap = new Container<>(bi);
        float s = Math.max(12, avatarSize * 0.32f);
        wrap.size(s, s);
        badgeLayer.add(wrap).expand().bottom().right();
        return this;
    }

    /**
     * 在线状态点：绿圆，外头一圈白边。GPU 画（2026-12-18）：圆是真圆、边是平滑的；画不了的时候拿两张位图圆叠出来（老样子，硬边）。
     */
    private static final class Dot extends Actor {
        /** 老画法用的那张白色位图圆（全进程一张）。 */
        private static TextureRegion bitmap;

        @Override
        public void draw(Batch batch, float parentAlpha) {
            float s = Math.min(getWidth(), getHeight());
            INK.set(BsPalette.SUCCESS.getMain());            // success 绿
            INK.a *= parentAlpha;
            INK2.set(Color.WHITE);
            INK2.a = parentAlpha;
            // 画不了（没有 GL、着色器编不过、batch 不认）的时候 roundRect 返回 false
            if (BsQuad.roundRect(batch, getX(), getY(), s, s, s / 2f, INK, INK2, DOT_RING)) return;

            if (bitmap == null) {
                Pixmap pix = BsSkinFactory.circlePixmap(64);
                Texture tex = new Texture(pix);
                tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                pix.dispose();
                bitmap = new TextureRegion(tex);
            }
            float ring = Math.min(DOT_RING, s / 4f);
            SAVED.set(batch.getColor());
            batch.setColor(INK2);
            batch.draw(bitmap, getX(), getY(), s, s);
            batch.setColor(INK);
            batch.draw(bitmap, getX() + ring, getY() + ring, s - 2 * ring, s - 2 * ring);
            batch.setColor(SAVED);
        }
    }
}
