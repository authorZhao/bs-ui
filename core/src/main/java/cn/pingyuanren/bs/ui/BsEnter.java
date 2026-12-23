/*
 * bs-ui — Bootstrap 风格的 libGDX Scene2d UI 组件库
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
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.TimeUtils;

/**
 * 回车的识别（2026-12-23）。各处对回车的要求不一样，定成这样（用户："正常默认的文本区域回车是换行；特殊场景回车当确定的时候，
 * Shift + 回车才是换行；这个看应用"）：
 * <ul>
 *   <li>{@link BsTextArea}（多行）：<b>回车就是换行</b>（缺省）。应用要它当"确定 / 发送"的，用
 *       {@link BsTextArea#setEnterAction}：回车办那件事，Shift + 回车才是换行。</li>
 *   <li>{@link BsTextField}（单行）：没有换行可言，回车缺省什么都不办。应用要回车办件事（确定、搜索……）的，用
 *       {@link BsTextField#setEnterAction}；窗口里"光标在哪个输入框里按回车都是确定"，用 {@link #onSingleLineFields}。</li>
 * </ul>
 *
 * <p><b>两条路都认</b>：按键那一下（{@code keyDown}）和后端补来的回车字符（{@code keyTyped} 里带 {@code \r} / {@code \n}）。
 * 官方 GLFW 后端、网页端按回车两样都有；SDL 这套后端字符只从 TEXT_INPUT 来、比按键晚一两帧到——只认字符的话，回车顶不顶用就看后端。
 * 同一下回车两条路各到一回只办头一回（后到的那个回车字符也不再往下给，不然多行的框里多出一个空行）；
 * 按住不放，自动重复的那几下不算；输入法正在组字的回车是输入法的（拼音上屏），不算。</p>
 *
 * @author authorZhao
 * @since 2026-12-23
 */
public final class BsEnter {

    private BsEnter() {}

    /** 这个按键是不是回车（小键盘的也算）。 */
    public static boolean isEnter(int keycode) {
        return keycode == Keys.ENTER || keycode == Keys.NUMPAD_ENTER;
    }

    /** 这个字符是不是回车带来的。 */
    public static boolean isEnter(char character) {
        return character == '\r' || character == '\n';
    }

    /** Shift 按着没。 */
    public static boolean shift() {
        return Gdx.input.isKeyPressed(Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Keys.SHIFT_RIGHT);
    }

    /** 输入法正在这个框里组字（拼音还没上屏）：这时候的回车是输入法的。 */
    static boolean composing(TextField field) {
        if (field instanceof BsTextField one) return one.isComposing();
        if (field instanceof BsTextArea many) return many.isComposing();
        return false;
    }

    /**
     * 这一块里（窗口、表单）光标在<b>单行输入框</b>上的时候按回车就办 {@code action}——"回车 = 确定"。
     * 挂的是捕获监听，按键还没落到输入框上就先办了。多行的文本框里回车是换行，不归这儿
     * （要文本框的回车当确定用 {@link BsTextArea#setEnterAction}）；光标不在输入框里的时候也不管（列表、下拉自己管自己的回车）。
     *
     * @param container 窗口或者放输入框的那一块（里头所有的单行输入框都算，以后添的也算）
     * @param action    回车要办的事
     */
    public static void onSingleLineFields(Group container, Runnable action) {
        Account account = new Account();
        container.addCaptureListener(new InputListener() {
            @Override
            public boolean keyDown (InputEvent event, int keycode) {
                if (!isEnter(keycode)) return false;
                TextField field = singleLineFocus(container);
                if (field == null) {
                    account.release();                    // 光标不在里头的输入框上：上一下回车的"按着"不算了（它的松开到不了这儿）
                    return false;
                }
                if (composing(field)) {
                    account.ime();                        // 输入法组字时的回车是输入法的（拼音原样上屏）
                    return false;
                }
                if (!account.press()) return true;        // 按住不放重发的
                action.run();
                return true;                              // 这一下回车不落到输入框
            }

            @Override
            public boolean keyUp (InputEvent event, int keycode) {
                if (isEnter(keycode)) account.release();
                return false;
            }

            @Override
            public boolean keyTyped (InputEvent event, char character) {
                // SDL 这类后端：回车字符比按键晚一两帧到，按键那一路刚办过——不给输入框（单行框里它什么都不办）
                if (!isEnter(character)) return false;
                int kind = account.charKind(false);
                TextField field = singleLineFocus(container);
                if (kind != ACTION) return kind == SWALLOW && field != null;
                if (field == null) return false;
                if (composing(field)) {
                    account.ime();
                    return false;
                }
                action.run();                             // 只送字符不送按键的后端从这儿办
                return true;
            }
        });
    }

    /** 光标所在的 container 里的单行输入框（多行的文本框不算）；没有回 null。组没在输入法组字由调用的人自己看。 */
    private static TextField singleLineFocus(Group container) {
        if (container.getStage() == null) return null;
        Actor focus = container.getStage().getKeyboardFocus();
        if (!(focus instanceof TextField) || focus instanceof TextArea || !focus.isDescendantOf(container)) return null;
        return (TextField) focus;
    }

    // ---------------------------------------------------------------- 账

    /** 同一下回车，后端补的回车字符跟在按键后头这么久以内到，都算这一下的。 */
    private static final long SAME_PRESS_MS = 400;
    /** 回车按着没松，隔这么久又来一下按键，就当它早松开了、这是新的一下（它的松开事件丢了：那会儿焦点不在这个框上）。 */
    private static final long STALE_MS = 2000;

    /** 回车字符那一下该怎么算。 */
    private static final int NEWLINE = 0, SWALLOW = 1, ACTION = 2;

    /**
     * 一下回车的账：按住不放的重发（有的后端一下一下重发按键）、晚一两帧到的回车字符、Shift + 回车要换行。
     * {@link #onSingleLineFields} 和 {@link Tracker}（一个文本框一个）各一本。
     */
    private static final class Account {
        /** 回车按着没松。 */
        private boolean down;
        /** 上一下回车按键（或者它重发的）是什么时候。 */
        private long pressAt = Long.MIN_VALUE / 2;
        /** 上一下"Shift + 回车，要换行"的按键是什么时候。 */
        private long newlineAt = Long.MIN_VALUE / 2;
        /** 上一下输入法组字时的回车是什么时候。 */
        private long imeAt = Long.MIN_VALUE / 2;

        /** 回车按键那一下：回 true 是新的一下；回 false 是按住不放重发的（不办事，键也不往下给）。 */
        boolean press() {
            long now = TimeUtils.millis();
            boolean fresh = !(down && now - pressAt < STALE_MS);
            down = true;
            pressAt = now;
            newlineAt = Long.MIN_VALUE / 2;
            return fresh;
        }

        void release() {
            down = false;
        }

        /** 这一下回车是要换行的（多行框里按着 Shift）：记下——晚一两帧到的回车字符算换行，哪怕那会儿 Shift 已经松开了。 */
        void newline() {
            newlineAt = TimeUtils.millis();
        }

        /**
         * 输入法正在组字的时候按的回车：那是输入法的（拼音原样上屏），不办事。SDL3 上组字期间的按键照发，
         * 它的回车字符晚一两帧到的时候组字可能已经收尾了——记一笔，别把那个字符当成"确定"。
         */
        void ime() {
            imeAt = TimeUtils.millis();
        }

        /**
         * 回车字符那一下：{@link #NEWLINE} 换行（交给文本框自己插）、{@link #SWALLOW} 按键那一路刚办过 / 是输入法组字时的那一下（不给框）、
         * {@link #ACTION} 办事（只送字符不送按键的后端）。连着敲两下回车不受影响：只认"跟着自己那一下按键来的"字符。
         */
        int charKind(boolean shiftNow) {
            long now = TimeUtils.millis();
            if (now - newlineAt < SAME_PRESS_MS) return NEWLINE;
            if (now - pressAt < SAME_PRESS_MS || now - imeAt < SAME_PRESS_MS) return SWALLOW;
            if (shiftNow) {
                newlineAt = now;
                return NEWLINE;
            }
            return ACTION;
        }
    }

    /**
     * 一个文本框里回车的账（{@link BsTextField}、{@link BsTextArea} 各挂一个）。
     * 没设 action 的时候什么都不管：多行框里回车就是换行，单行框里回车什么都不办。
     */
    static final class Tracker {
        private final TextField field;
        /** 多行框：Shift + 回车是换行，不办 action。 */
        private final boolean shiftMakesNewline;
        private final Account account = new Account();
        private Runnable action;

        Tracker(TextField field, boolean shiftMakesNewline) {
            this.field = field;
            this.shiftMakesNewline = shiftMakesNewline;
            // 按着回车的时候焦点被别处拿走了：这一下的"松开"到不了这个框，账别卡在"按着"
            field.addListener(new FocusListener() {
                @Override
                public void keyboardFocusChanged (FocusListener.FocusEvent event, Actor actor, boolean focused) {
                    if (!focused) Tracker.this.account.release();
                }
            });
        }

        void set(Runnable next) {
            action = next;
        }

        /** 按键那一下：办了回 true（这个键不再往下传）；不归它管回 false。 */
        boolean keyDown(int keycode) {
            if (!isEnter(keycode) || action == null) return false;
            if (composing(field)) {
                account.ime();                              // 输入法组字时的回车是输入法的（拼音原样上屏）
                return false;
            }
            if (!account.press()) return true;              // 按住不放重发的
            if (newlineWanted()) {
                account.newline();
                return false;                               // 换行：键和晚一两帧到的字符都交给文本框
            }
            action.run();
            return true;
        }

        void keyUp(int keycode) {
            if (isEnter(keycode)) account.release();
        }

        /** 字符那一下：刚办过的那一下回车的字符不给文本框；只送字符不送按键的后端从这儿办。 */
        boolean keyTyped(char character) {
            if (action == null || !isEnter(character) || composing(field)) return false;
            int kind = account.charKind(newlineWanted());
            if (kind == ACTION) action.run();
            return kind != NEWLINE;
        }

        /** 这一下是换行（多行框里按着 Shift）。 */
        private boolean newlineWanted() {
            return shiftMakesNewline && shift();
        }
    }
}
