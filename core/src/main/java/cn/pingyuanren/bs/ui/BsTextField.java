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

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldFilter;

import java.lang.reflect.Field;

/// @author authorZhao
/// @since 2026-07-16
public class BsTextField extends TextField {

    /** 这一层自己的按键监听（{@link #createInputListener} 建的那个）。 */
    private TextFieldClickListener keys;
    /** 按下了几下退格 / 删除、还没见着后端补的字符（连着按两下、事件攒在同一帧里的也算两下）。 */
    private int pendingBack, pendingDel;
    /** 按着不放、这层自己重复的那个键（0 = 没有）。 */
    private int heldDelete;
    /** 离下一次重复还有几秒（负数 = 还在起重复之前的那段等待里）。 */
    private float repeatTimer;

    public BsTextField(String text, Skin skin) {
        super(text, skin);
        WebIme.attach(this);
    }

    public BsTextField(String text, Skin skin, String styleName) {
        super(text, skin, styleName);
        WebIme.attach(this);
    }

    /// 程序化设值：绕过 TextFieldFilter。
    ///
    /// libGDX 1.14.x 的 `setText` 内部走 `paste`，会逐字符过 `filter.acceptChar`，
    /// 若 filter 拒绝字符（如只读选择器的 `(f, c) -> false`），setText 设的值会被全部丢弃，
    /// 表现为「输入框永远空白」。这里在设值前临时摘掉 filter，设完恢复。
    public void setTextProgrammatic(String str) {
        TextFieldFilter old = getTextFieldFilter();
        setTextFieldFilter(null);
        try {
            setText(str);
        } finally {
            setTextFieldFilter(old);
        }
    }

    // =================== 退格 / 删除键 ===================

    /// libGDX 的文本框只认 keyTyped 事件里的退格符（`\b`）和删除符（127）：官方 lwjgl3 后端按下这两个键时会补发这个字符。
    /// 有的后端只发 keyDown、不补字符，按住时的 repeat 事件也只重发"上一个打出来的字符"（SDL3 那套：字符只从 TEXT_INPUT 来）
    /// ——文本框就删不了字（gdx-md 的查找框，2026-12-04 用户在 exe 里试出来的，JVM 里一样）。
    ///
    /// 这层自己补：keyDown 来了先记一笔；同一批事件里没跟着 keyTyped 字符，下一帧替后端补一个（走文本框自己那条路），
    /// 之后键还按着就按 libGDX 自己的节奏（`keyRepeatInitialTime`、`keyRepeatTime`）重复。
    /// 后端自己补了字符的（官方 lwjgl3、网页端）走不进来，照旧是后端的，不会删两遍。
    @Override
    protected InputListener createInputListener () {
        keys = new TextFieldClickListener() {
            @Override
            public boolean keyDown (InputEvent event, int keycode) {
                if (keycode == Keys.BACKSPACE) pendingBack++;
                else if (keycode == Keys.FORWARD_DEL) pendingDel++;
                return super.keyDown(event, keycode);
            }

            @Override
            public boolean keyTyped (InputEvent event, char character) {
                // 后端（或者这层替它）补了一个字符：销一笔账
                if (character == BACKSPACE) pendingBack = Math.max(0, pendingBack - 1);
                else if (character == DELETE) pendingDel = Math.max(0, pendingDel - 1);
                return super.keyTyped(event, character);
            }
        };
        return keys;
    }

    /** 这个键按了一下：补发一个 keyTyped 事件（退格是 `\b`，删除是 127）。 */
    private void typeDelete (int keycode) {
        InputEvent event = new InputEvent();
        event.setType(InputEvent.Type.keyTyped);
        event.setCharacter(keycode == Keys.BACKSPACE ? BACKSPACE : DELETE);
        fire(event);
    }

    /** 每一帧：这一批事件里退格 / 删除没等到后端补的字符，就替它补；按着的照节奏重复。 */
    private void deleteKeys (float delta) {
        // 先把账取出来再补：补进去的字符事件会回过头来销账，取晚了就少删
        int back = pendingBack, del = pendingDel;
        pendingBack = pendingDel = 0;
        for (int i = 0; i < back; i++) typeDelete(Keys.BACKSPACE);
        for (int i = 0; i < del; i++) typeDelete(Keys.FORWARD_DEL);
        if (back + del > 0) {
            // 后端没补字符：末了按下的那个键要是还按着，从这会儿算起自己重复
            heldDelete = del > 0 ? Keys.FORWARD_DEL : Keys.BACKSPACE;
            repeatTimer = -keyRepeatInitialTime;
        }
        if (heldDelete != 0) {
            if (Gdx.input.isKeyPressed(heldDelete)) {
                repeatTimer += delta;
                while (repeatTimer >= 0f) {
                    typeDelete(heldDelete);
                    repeatTimer -= keyRepeatTime;        // 往回扣：扣成负数的这一帧就不再重复了
                }
            } else {
                heldDelete = 0;
            }
        }
    }

    // =================== 光标闪烁频率控制 ===================

    /**
     * libgdx TextField 内部光标闪烁计时字段（反射获取，不同版本字段名/逻辑可能不同；
     * 取不到则本机制失效，退回 libgdx 默认闪烁频率）。
     */
    private static final Field CURSOR_BLINK;
    static {
        Field f = null;
        try {
            f = TextField.class.getDeclaredField("cursorBlink");
            f.setAccessible(true);
        } catch (Throwable ignored) {}
        CURSOR_BLINK = f;
    }

    /** 自定义光标闪烁周期（秒）。默认 1.06f（≈Win11 0.53s 切换一次），比 libgdx 默认慢、更柔和。 */
    private float blinkPeriod = 1.06f;
    private float blinkAccum;

    /** 设置光标闪烁周期（秒）。值越大闪烁越慢；过小会 clamp 到 0.2f。 */
    public BsTextField setBlinkPeriod(float seconds) {
        this.blinkPeriod = Math.max(0.2f, seconds);
        return this;
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        deleteKeys(delta);
        if (CURSOR_BLINK == null) return;   // 反射取不到字段，退回默认
        // libgdx super.act 会把 cursorBlink 减 delta；这里按自定义周期覆盖 cursorBlink 值，
        // 让 draw 的光标可见判断按慢节奏切换（前半周期可见、后半隐藏）。
        blinkAccum += delta;
        if (blinkAccum >= blinkPeriod) blinkAccum -= blinkPeriod;
        try {
            float phase = blinkAccum / blinkPeriod;  // 0~1
            // libgdx draw 通常：cursorBlink 较小（< 0.5）画光标，较大不画。
            // 前半周期设 0.2（画）、后半设 0.8（不画）→ 慢闪烁。
            CURSOR_BLINK.set(this, phase < 0.5f ? 0.2f : 0.8f);
        } catch (Throwable ignored) {}
    }
}
