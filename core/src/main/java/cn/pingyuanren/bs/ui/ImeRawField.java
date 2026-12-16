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

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Timer;

/**
 * libGDX 原生 {@link TextField} 上的原地组合（{@link BsIme#watch(TextField)}，2026-12-17）。
 *
 * <p>不是子类，拿不到它的内部字段（{@code text} / {@code cursor} 那些是受保护的）：组合文本变了只能整段 {@code setText} 进去、
 * 再 {@code setCursorPosition} 把光标挪到末尾。所以比 {@link BsTextField} 差两样：撤销栈每次都被清掉（libGDX 的 setText 就这样）、
 * 预编辑那一段没有下划线。要完整的那一套把框换成 {@link BsTextField} / {@link BsTextArea}。</p>
 *
 * <p>光标在屏幕上的位置：原生框没有"画完了"的口子可以挂，它有键盘焦点的时候拿 libGDX 的 {@link Timer} 每秒问 30 回。</p>
 *
 * @author authorZhao
 * @since 2026-12-17
 */
final class ImeRawField implements ImeWiring.Host {

    private static final GlyphLayout LAYOUT = new GlyphLayout();
    /** 光标在框里的 x 约等于"光标前面的字排出来多宽"。 */
    private static final float PAD = 4f;

    private final TextField field;
    private final ImeCompose compose = new ImeCompose();
    private final Timer.Task tick = new Timer.Task() {
        @Override
        public void run() {
            caret();
        }
    };

    private ImeRawField(TextField field) {
        this.field = field;
    }

    /** 登记了能用的桥才有意义：给原生框挂上焦点转播和每帧报光标位置。 */
    static void watch(TextField field) {
        ImeRawField host = new ImeRawField(field);
        ImeWiring.attach(field, host);
        field.addListener(new FocusListener() {
            @Override
            public void keyboardFocusChanged(FocusListener.FocusEvent event, Actor actor, boolean focused) {
                // 监听的先后：ImeWiring 的那个先挂，它管把桥接过来 / 还回去；这儿只管"报光标位置"的开关
                host.tick.cancel();
                if (focused) Timer.schedule(host.tick, 0f, 1f / 30f);
            }
        });
    }

    @Override
    public void showComposition(String preedit) {
        if (preedit.isEmpty()) {
            endComposition();
            return;
        }
        if (field.isDisabled()) return;
        // 有选区的话 selectionStart 是另一头；没选区它不跟着光标走，两头都按光标算
        boolean selected = !field.getSelection().isEmpty();
        compose.begin(field.getText(), field.getCursorPosition(), selected ? field.getSelectionStart() : field.getCursorPosition());
        field.setText(compose.show(preedit));
        field.setCursorPosition(compose.caret());
    }

    /** 组合结束 / 取消：还原成组合开始时的样子（文字和选区）。提交的文本接着照常逐字 keyTyped 打进来。 */
    private void endComposition() {
        if (!compose.on()) return;
        String before = compose.textBefore();
        int cursor = compose.cursorBefore(), selection = compose.selectionBefore();
        compose.end();
        field.setText(before);
        if (selection != cursor) field.setSelection(selection, cursor);
        else field.setCursorPosition(cursor);
    }

    /** 光标在屏幕上的哪儿（同输入法桥要的那套坐标）。原生框里看不见滚动偏移，只按"光标前面的字"估。 */
    private void caret() {
        if (BsIme.registered() == null || !field.hasKeyboardFocus() || field.getStage() == null) return;
        BitmapFont font = field.getStyle().font;
        String text = field.getText();
        int cursor = Math.min(field.getCursorPosition(), text.length());
        LAYOUT.setText(font, text.substring(0, cursor));
        float x = MathUtils.clamp(LAYOUT.width + PAD, 0f, Math.max(0f, field.getWidth()));
        float height = field.getHeight();
        ImeWiring.caret(field, x, height * 0.2f, height);
    }
}
