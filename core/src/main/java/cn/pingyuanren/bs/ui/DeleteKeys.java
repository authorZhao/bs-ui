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
import com.badlogic.gdx.scenes.scene2d.ui.TextField;

/**
 * 退格 / 删除 / 回车的"补字符"那一层，{@link BsTextField}、{@link BsTextArea} 共用
 * （2026-12-23 从 {@code BsTextField} 里抽出来的：多行的文本框原先漏了，gdx-rpg 的事件编辑器里"显示文字"的文本框退格删不了字）。
 *
 * <p>libGDX 的文本框只认 keyTyped 事件里的退格符（{@code \b}）、删除符（127）和回车符（{@code \r} / {@code \n}）。有的后端只发 keyDown、
 * 不补字符，按住时的 repeat 事件也只重发"上一个打出来的字符"（SDL3 那套：字符只从 TEXT_INPUT 来）——文本框就删不了字
 * （gdx-md 的查找框，2026-12-04 用户在 exe 里试出来的）。</p>
 *
 * <p>这层自己补：keyDown 来了先记一笔；没跟着 keyTyped 字符，下一帧替后端补一个（走文本框自己那条路），
 * 之后键还按着就按 libGDX 自己的节奏（{@code keyRepeatInitialTime}、{@code keyRepeatTime}）重复。
 * 后端自己补了字符的（官方 lwjgl3、网页端）走不进来，照旧是后端的，不会删两遍。</p>
 *
 * <p><b>回车慢两拍</b>（只有多行的 {@link BsTextArea} 用，见 {@link #enterDown}）：后端补的回车字符可能比按键晚一两帧才到，
 * 所以回车等两帧再补——等到了就是后端的（不多出一个空行），等不到才自己补换行。</p>
 *
 * @author authorZhao
 * @since 2026-12-23
 */
final class DeleteKeys {

    static final char BACKSPACE = 8;
    static final char DELETE = 127;
    static final char NEWLINE = '\n';
    /** 回车按下以后，这么多帧里到了回车字符就算后端补的。 */
    private static final int ENTER_GRACE = 2;

    private final TextField field;
    /** 按下了几下退格 / 删除、还没见着后端补的字符（连着按两下、事件攒在同一帧里的也算两下）。 */
    private int pendingBack, pendingDel;
    /** 按了回车、还没见着后端补的字符；等了几帧。 */
    private int pendingEnter;
    private int enterWait;
    /** 那一下回车是大键盘的还是小键盘的（自己重复的时候按它查"还按着没"）。 */
    private int enterKey;
    /** 按着不放、这层自己重复的那个键（0 = 没有）。 */
    private int held;
    /** 离下一次重复还有几秒（负数 = 还在起重复之前的那段等待里）。 */
    private float repeatTimer;

    DeleteKeys(TextField field) {
        this.field = field;
    }

    /** 按键事件来了（文本框自己的监听先调这个，再走 libGDX 的）：记一笔。 */
    void keyDown(int keycode) {
        if (keycode == Keys.BACKSPACE) pendingBack++;
        else if (keycode == Keys.FORWARD_DEL) pendingDel++;
    }

    /** 字符事件来了：后端（或者这层替它）补了一个退格 / 删除的字符，销一笔账。 */
    void keyTyped(char character) {
        if (character == BACKSPACE) pendingBack = Math.max(0, pendingBack - 1);
        else if (character == DELETE) pendingDel = Math.max(0, pendingDel - 1);
    }

    /**
     * 多行的文本框里按了一下回车、这一下是要换行的（没设"回车办事"、也没按 Shift 以外的修饰键）。
     * 不马上补：等 {@link #ENTER_GRACE} 帧，后端要补回车字符（{@code \r} / {@code \n}）就由它去。
     */
    void enterDown(int keycode) {
        pendingEnter++;
        enterWait = 0;
        // 按住时的重复：等真补了换行再起头（那时 repeatTimer 才从 -初始等待 起算）。这儿先掐死，
        // 不然 repeatTimer 还是上回剩下的 / 开头的 0，按下那一帧就当"该重复了"多补一个换行
        held = 0;
        enterKey = keycode;                 // 万一要自己重复，重复的是这个键（大键盘的 / 小键盘的回车）
    }

    /** 后端送来了回车字符（{@code \r} / {@code \n}）：销一笔账。按住时的重复也归它（后端的 repeat 事件会重发这个字符）。 */
    void enterTyped() {
        if (pendingEnter > 0) {
            pendingEnter--;
            held = 0;
        }
    }

    /** 文本框每一帧调（{@link com.badlogic.gdx.scenes.scene2d.Actor#act} 里，这一帧的事件都收完以后）：
     * 这一批按键没等到后端补的字符，就替它补；按着的照节奏重复。 */
    void act(float delta, float repeatInitialTime, float repeatTime) {
        // 先把账取出来再补：补进去的字符事件会回过头来销账，取晚了就少删
        int back = pendingBack, del = pendingDel;
        pendingBack = pendingDel = 0;
        for (int i = 0; i < back; i++) type(BACKSPACE);
        for (int i = 0; i < del; i++) type(DELETE);
        if (back + del > 0) {
            // 后端没补字符：末了按下的那个键要是还按着，从这会儿算起自己重复
            held = del > 0 ? Keys.FORWARD_DEL : Keys.BACKSPACE;
            repeatTimer = -repeatInitialTime;
        }
        if (pendingEnter > 0 && ++enterWait > ENTER_GRACE) {
            // 等够了还没见着后端补的回车字符：自己补换行（先销账再补：补进去的字符事件会回过头来销账）
            int enters = pendingEnter;
            pendingEnter = 0;
            for (int i = 0; i < enters; i++) type(NEWLINE);
            held = enterKey;                // 键还按着的话，从这会儿算起自己重复
            repeatTimer = -repeatInitialTime;
        }
        if (held != 0) {
            if (Gdx.input.isKeyPressed(held)) {
                repeatTimer += delta;
                while (repeatTimer >= 0f) {
                    type(held == Keys.BACKSPACE ? BACKSPACE : held == Keys.FORWARD_DEL ? DELETE : NEWLINE);
                    repeatTimer -= repeatTime;        // 往回扣：扣成负数的这一帧就不再重复了
                }
            } else {
                held = 0;
            }
        }
    }

    /** 这个键按了一下：补发一个 keyTyped 事件（退格是 {@code \b}，删除是 127，回车是换行）。 */
    private void type(char character) {
        InputEvent event = new InputEvent();
        event.setType(InputEvent.Type.keyTyped);
        event.setCharacter(character);
        field.fire(event);
    }
}
