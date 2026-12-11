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
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Consumer;

/**
 * Bootstrap 风格开关（Switch / Toggle）—— iOS 风格的滑动开关。
 *
 * <p>与 {@link BsCheckBox}（方框打勾）的视觉区别：Switch 是椭圆形轨道 + 圆形滑块，
 * 状态切换时滑块滑动 + 轨道变色，UI 更现代，常用于设置项开关。</p>
 *
 * <p>用法：</p>
 * <pre>{@code
 * BsSwitch sw = new BsSwitch(skin);
 * sw.setLabel("启用通知");
 * sw.setChecked(true);
 * sw.setOnChange(checked -> setStatus("通知: " + (checked ? "开" : "关")));
 * stage.addActor(sw);
 * }</pre>
 *
 * <p>实现：自绘 Actor（轨道）+ 一个圆形滑块。轨道和滑块由 GPU 的着色器画（{@link BsQuad}：圆角矩形按"离边多远"抗锯齿，
 * 边是平滑的；2026-12-11 起——以前拿 ShapeRenderer 画，圆是折线拼的、边上一格一格的）；切换时滑块平滑滑过去。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public class BsSwitch extends Table {

    public enum Size { SM, MD, LG }

    private final Skin skin;
    private final Track track;
    private boolean checked = false;
    private boolean disabled = false;
    private Consumer<Boolean> onChange;
    private Size size = Size.MD;
    private Label label;

    public BsSwitch(Skin skin) {
        this(skin, Size.MD);
    }

    public BsSwitch(Skin skin, Size size) {
        this.skin = skin;
        this.size = size;
        track = new Track();
        add(track);
        left();
        // 点击切换（点击轨道或标签均可）
        addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (disabled) return false;
                setChecked(!checked);
                return true;
            }
        });
    }

    /** 添加右侧文字标签。 */
    public BsSwitch setLabel(String text) {
        if (label == null) {
            label = new Label(text, skin);
            add(label).padLeft(8);
        } else {
            label.setText(text);
        }
        return this;
    }

    public boolean isChecked() { return checked; }

    public BsSwitch setChecked(boolean c) {
        if (this.checked == c) return this;
        this.checked = c;
        track.slideTo(c);
        if (onChange != null) {
            try { onChange.accept(c); } catch (Throwable t) { log.warn("onChange", t); }
        }
        return this;
    }

    public BsSwitch setDisabled(boolean d) {
        this.disabled = d;
        track.setDisabled(d);
        if (label != null) label.setColor(d ? BsTheme.td() : BsTheme.tp());
        return this;
    }

    public BsSwitch setOnChange(Consumer<Boolean> cb) { this.onChange = cb; return this; }

    /** 内部 Track 自绘 actor。 */
    private class Track extends Actor {
        private float knobX;
        private float targetKnobX;
        private boolean disabledLocal = false;
        private static final ShapeRenderer SR = new ShapeRenderer();   // 共享单例，避免每实例 new 泄漏 native OpenGL 资源

        Track() {
            float[] wh = trackSize();
            setSize(wh[0], wh[1]);
            knobX = knobRestX(false);
            targetKnobX = knobX;
        }

        private float[] trackSize() {
            switch (size) {
                case SM: return new float[]{36, 20};
                case LG: return new float[]{60, 32};
                default: return new float[]{46, 26};
            }
        }

        private float knobRadius() {
            switch (size) {
                case SM: return 7;
                case LG: return 12;
                default: return 9;
            }
        }

        /** 滑块在指定状态下的 X 坐标（左侧 = unchecked，右侧 = checked）。 */
        private float knobRestX(boolean checkedState) {
            float r = knobRadius();
            return checkedState ? getWidth() - r - 4 : r + 4;
        }

        void slideTo(boolean c) {
            targetKnobX = knobRestX(c);
            float dur = 0.18f;
            clearActions();
            addAction(Actions.sequence(
                    Actions.run(() -> {}),
                    Actions.moveBy(0, 0, dur),   // 占位让 sequence 有时长
                    Actions.run(() -> knobX = targetKnobX)
            ));
            // 直接用并行 action 平滑移动 knobX（用 FloatValue 太重，这里每帧 lerp）
            // 简化：每帧 act 中 lerp
        }

        void setDisabled(boolean d) { disabledLocal = d; }

        @Override
        public void act(float delta) {
            super.act(delta);
            // lerp knobX 向 targetKnobX
            float speed = 12f;   // 越大越快
            knobX += (targetKnobX - knobX) * Math.min(1, delta * speed);
        }

        private final Color tmpColor = new Color();

        @Override
        public void draw(Batch batch, float parentAlpha) {
            Color trackColor = disabledLocal
                    ? BsTheme.td()
                    : checked
                            ? BsPalette.PRIMARY.getMain()
                            : BsTheme.tm();
            if (BsQuad.available()) {
                // 着色器画（2026-12-11）：圆角矩形按"离边多远"抗锯齿，轨道的两头和滑块都是平滑的，滑块滑动时停在小数位置上也不糊。
                // 以前（下面留着的老画法）拿 ShapeRenderer 画：圆是 20 段折线拼的、没有抗锯齿，偏好设置里一排开关看着像马赛克
                float r = knobRadius();
                tmpColor.set(trackColor);
                tmpColor.a *= parentAlpha;
                boolean drawn = BsQuad.roundRect(batch, getX(), getY(), getWidth(), getHeight(), getHeight() / 2f, tmpColor, null, 0f);
                tmpColor.set(Color.WHITE);
                tmpColor.a = parentAlpha;
                drawn &= BsQuad.roundRect(batch, getX() + knobX - r, getY() + getHeight() / 2f - r, 2 * r, 2 * r, r, tmpColor, null, 0f);
                // 画成了就不走老画法；画不了（batch 不是 SpriteBatch、中途出了毛病）接着往下，用老画法补上
                if (drawn) return;
            }
            // 老画法：没有 GL（无头自检）或者着色器编不过的时候
            batch.end();
            try {
                SR.setProjectionMatrix(batch.getProjectionMatrix());
                SR.setTransformMatrix(batch.getTransformMatrix());
                SR.setColor(1, 1, 1, parentAlpha);
                SR.begin(ShapeRenderer.ShapeType.Filled);
                try {
                    SR.translate(getX(), getY(), 0);
                    // 轨道（圆角矩形 = 圆角胶囊）
                    SR.setColor(trackColor);
                    float r = getHeight() / 2f;
                    roundRect(SR, 0, 0, getWidth(), getHeight(), r);
                    // 滑块（白色实心圆）
                    SR.setColor(Color.WHITE);
                    SR.circle(knobX, getHeight() / 2f, knobRadius());
                } finally {
                    SR.identity();
                    SR.end();
                }
            } finally {
                batch.begin();
            }
        }

        /** 圆角矩形（Filled 模式，用矩形 + 两端 fillCircle 近似胶囊）。 */
        private void roundRect(ShapeRenderer sr, float x, float y, float w, float h, float r) {
            SR.rect(x + r, y, w - 2 * r, h);
            SR.rect(x, y + r, r, h - 2 * r);
            SR.rect(x + w - r, y + r, r, h - 2 * r);
            SR.circle(x + r, y + r, r);
            SR.circle(x + w - r, y + r, r);
            SR.circle(x + r, y + h - r, r);
            SR.circle(x + w - r, y + h - r, r);
        }
    }
}
