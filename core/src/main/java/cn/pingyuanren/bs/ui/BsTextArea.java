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
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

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

    public BsTextArea(String text, Skin skin) {
        super(text, skin);
        // 输入法：登记了能用的桥（网页上是隐藏 textarea 那个）就走原地组合；没登记（别的工程的旧启动器）照旧在网页上弹窗
        if (BsIme.inline()) ImeWiring.attach(this, imeHost);
        else WebIme.attach(this);
    }

    /** 现在是不是在输入法组合中（拼音还没上屏那一段）。组合期间 {@link #getText()} 里是带着预编辑文本的。 */
    public boolean isComposing() {
        return compose.on();
    }

    /** 组合中的预编辑文本；没在组合是空串。 */
    public String composingText() {
        return compose.preedit();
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
            public boolean keyTyped (InputEvent event, char character) {
                // 还在输入法组合中就有字符进来（按约定后端会先把组合收尾，这儿兜一下）：先把框还原，不然预编辑文本留在文字里
                if (compose != null && compose.on()) endComposition();
                return super.keyTyped(event, character);
            }
        };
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
