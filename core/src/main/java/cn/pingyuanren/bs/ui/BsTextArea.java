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
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/// 多行的文本框。
///
/// **回车就是换行**（缺省，用户 2026-12-23："正常默认的文本区域回车是换行"）。应用要回车当"确定 / 发送"的，
/// 用 [`setEnterAction`](#setEnterAction)：回车办那件事，Shift + 回车才是换行（见 [`BsEnter`]）。
///
/// **退格 / 删除**：跟单行框一样，后端不给字符的时候自己补（[`DeleteKeys`]，2026-12-23 补上的——原先多行框漏了，删不了字）。
///
/// @author authorZhao
/// @since 2026-07-16
public class BsTextArea extends TextArea {

    /** 原位组合的账（{@code ImeCompose}）：输入法组合中的文本直接放进文字里显示，提交的文本照常逐字 keyTyped 进来。 */
    private final ImeCompose compose = new ImeCompose();

    /** 文字框这边要办的事：组合中的文本放进 / 拿出文字里（空串 = 结束）。 */
    private final ImeWiring.Host imeHost = preedit -> {
        if (preedit.isEmpty()) endComposition();
        else showComposition(preedit);
    };

    /** 退格 / 删除的补字符（跟单行框共用的一层）。 */
    private final DeleteKeys deletes = new DeleteKeys(this);
    /** 回车的账：没设 action 的时候什么都不管（回车就是换行）；设了，回车办 action、Shift + 回车才是换行。 */
    private final BsEnter.Tracker enter = new BsEnter.Tracker(this, true);

    public BsTextArea(String text, Skin skin) {
        super(text, skin);
        // 输入法：登记了能用的桥（网页上是隐藏 textarea 那个）就走原地组合；没登记（别的工程的旧启动器）照旧在网页上弹窗
        if (BsIme.inline()) ImeWiring.attach(this, imeHost);
        else WebIme.attach(this);
    }

    /** 现在是不是在输入法组合中（拼音还没上屏那一段）。组合期间 {@link #getText()} 里是带着预编辑文本的。 */
    public boolean isComposing() {
        return compose != null && compose.on();
    }

    /** 组合中的预编辑文本；没在组合是空串。 */
    public String composingText() {
        return compose.preedit();
    }

    /**
     * 回车办这件事（确定、发送……），Shift + 回车才是换行。不设的时候回车就是换行。
     * 按键和后端补来的回车字符两条路都认，同一下只办头一回；按住不放的重复不算；输入法正在组字的回车是输入法的，不算。
     *
     * @param action 回车要办的事；传 null 就是回到"回车换行"
     */
    public BsTextArea setEnterAction(Runnable action) {
        enter.set(action);
        return this;
    }

    /**
     * 把预编辑文本放进文字里（原位），光标落在它末尾。不走 keyTyped：不进撤销栈、不发 ChangeEvent、不过过滤器
     * （同 {@link BsTextField}）。这里不像单行的那个画下划线：折行以后每一行的字形位置要另算，先不做。
     */
    private void showComposition(String preedit) {
        if (isDisabled()) return;
        // libGDX 没选区的时候 selectionStart 不跟着光标走（还是老值），所以没选区就两头都按光标算
        compose.begin(text, cursor, hasSelection ? selectionStart : cursor);
        text = compose.show(preedit);
        cursor = selectionStart = compose.caret();
        hasSelection = false;
        updateDisplayText();
        syncLine();
    }

    /** 组合结束 / 取消：文字和选区还原成组合开始时的样子（提交的文本接着照常逐字 keyTyped 打进来）。 */
    private void endComposition() {
        if (!compose.on()) return;
        text = compose.textBefore();
        updateDisplayText();
        int c = compose.cursorBefore(), s = compose.selectionBefore();
        compose.end();
        if (s == c) setCursorPosition(c);
        setSelection(s, c);
    }

    /** 让"光标在哪一行、滚到哪儿"跟着光标重新算：TextArea 里那个 updateCurrentLine 是包内可见的，只能借 setSelection 调到它。 */
    private void syncLine() {
        int caret = compose.caret();
        setSelection(caret, caret);
    }

    /** 设值以前先收尾输入法组合（构造的时候 libGDX 自己也会调一回 setText，那会儿账本还没建，所以要看一眼）。 */
    @Override
    public void setText (String str) {
        if (compose != null) endComposition();
        super.setText(str);
    }

    @Override
    protected InputListener createInputListener () {
        return new TextAreaListener() {
            @Override
            public boolean keyDown (InputEvent event, int keycode) {
                if (deletes != null) deletes.keyDown(keycode);
                if (BsEnter.isEnter(keycode) && deletes != null) {
                    if (BsEnter.composing(BsTextArea.this)) {
                        // 输入法组字时的回车是输入法的（拼音原样上屏）：什么都不办
                    } else if (enter != null && enter.keyDown(keycode)) {
                        return true;                                  // 设了回车要办的事：回车（不按 Shift）就是它，不走 libGDX
                    } else if (!shortcut()) {
                        deletes.enterDown(keycode);                   // 换行：等两帧看后端补不补回车字符，不补自己补
                    }
                }
                return super.keyDown(event, keycode);
            }

            @Override
            public boolean keyUp (InputEvent event, int keycode) {
                if (enter != null) enter.keyUp(keycode);
                return super.keyUp(event, keycode);
            }

            @Override
            public boolean keyTyped (InputEvent event, char character) {
                // 还在输入法组合中就有字符进来（按约定后端会先把组合收尾，这儿兜一下）：先把框还原，不然预编辑文本留在文字里
                if (compose != null && compose.on()) endComposition();
                // 后端（或者 DeleteKeys 替它）补了一个退格 / 删除的字符：销一笔账
                if (deletes != null) deletes.keyTyped(character);
                if (BsEnter.isEnter(character)) {
                    if (deletes != null) deletes.enterTyped();        // 后端自己补了回车字符：换行和按住时的重复都归它
                    // 刚办过的那一下回车，后端晚一两帧补来的回车字符不给框（不然多出一个空行）
                    if (enter != null && enter.keyTyped(character)) return true;
                }
                return super.keyTyped(event, character);
            }
        };
    }

    /** Ctrl / Alt 按着没（那是快捷键，比如 Ctrl + 回车当"确定"，不是换行）。 */
    private static boolean shortcut() {
        return Gdx.input.isKeyPressed(Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Keys.CONTROL_RIGHT)
                || Gdx.input.isKeyPressed(Keys.ALT_LEFT) || Gdx.input.isKeyPressed(Keys.ALT_RIGHT);
    }

    @Override
    public void act (float delta) {
        super.act(delta);
        // 这一帧的按键事件都收完了：退格 / 删除没等到后端补的字符就替它补，按着的照节奏重复
        if (deletes != null) deletes.act(delta, keyRepeatInitialTime, keyRepeatTime);
    }

    @Override
    public void draw (Batch batch, float parentAlpha) {
        super.draw(batch, parentAlpha);
        // 光标在屏幕上的位置告诉输入法桥（候选窗跟着它）。组合中不报：候选窗别跟着拼音一个字一个字地跳
        if (!compose.on()) reportCaret();
    }

    /** 光标那一行在屏幕上的哪儿（同 drawCursor 的算法：x 加 getCursorX()，y 加 getCursorY()）。 */
    private void reportCaret() {
        BitmapFont font = getStyle().font;
        Drawable background = getBackgroundDrawable();
        float baseline = getTextY(font, background) + getCursorY();
        float lineHeight = font.getLineHeight();
        ImeWiring.caret(this, (background != null ? background.getLeftWidth() : 0f) + getCursorX(),
                baseline, baseline + lineHeight);
    }
}
