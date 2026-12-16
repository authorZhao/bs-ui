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
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldFilter;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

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

    // =================== 输入法：组合中的文本 ===================

    /** 原位组合的账（{@code ImeCompose}）。 */
    private final ImeCompose compose = new ImeCompose();
    /** 画的时候父节点给的透明度：下划线跟着文字一起淡。 */
    private float drawnAlpha = 1f;
    /** 下划线用的纯白小块（{@code BsSkinFactory} 全局缓存的，只拿来画，不放），颜色靠画笔的颜色。头一回画的时候才建：建它要 GL。 */
    private static Drawable composeLine;

    private static Drawable composeLine() {
        Drawable d = composeLine;
        if (d == null) composeLine = d = BsSkinFactory.drawableOf(Color.WHITE);
        return d;
    }

    /** 文字框这边要办的事：组合中的文本放进 / 拿出文字里（空串 = 结束）。 */
    private final ImeWiring.Host imeHost = preedit -> {
        if (preedit.isEmpty()) endComposition();
        else showComposition(preedit);
    };

    public BsTextField(String text, Skin skin) {
        super(text, skin);
        attachIme();
    }

    public BsTextField(String text, Skin skin, String styleName) {
        super(text, skin, styleName);
        attachIme();
    }

    /** 输入法：登记了能用的桥（网页上是隐藏 textarea 那个）就走原地组合；没登记（别的工程的旧启动器）照旧在网页上弹窗。 */
    private void attachIme() {
        if (BsIme.inline()) ImeWiring.attach(this, imeHost);
        else WebIme.attach(this);
    }

    /** 现在是不是在输入法组合中（拼音还没上屏那一段）。边输边搜、校验这些这时候该等一等。
     *  组合期间 {@link #getText()} 里是带着预编辑文本的，不想要的话用 {@link #isComposing()} 等一等。 */
    public boolean isComposing() {
        return compose.on();
    }

    /** 组合中的预编辑文本；没在组合是空串。 */
    public String composingText() {
        return compose.preedit();
    }

    /** 设值以前先收尾输入法组合：不然预编辑文本会留在设进去的内容里。
     *  （构造的时候 libGDX 自己也会调一回 setText，那会儿账本还没建，所以这儿要看一眼。） */
    @Override
    public void setText (String str) {
        if (compose != null) endComposition();
        super.setText(str);
    }

    /**
     * 把预编辑文本放进文字里（原位）：从组合开始时的光标起的一段换成它，光标落在它末尾。
     * <b>不走 {@code keyTyped}</b>：不进撤销栈、不发 {@code ChangeEvent}、不过 {@code TextFieldFilter} 和长度上限——
     * 搜到一半的拼音不会触发"边输边搜"和校验，和 SDL3 桌面那边"组合中的文本不进文档"是一个意思。
     */
    private void showComposition(String preedit) {
        if (isDisabled()) return;
        // libGDX 没选区的时候 selectionStart 不跟着光标走（还是老值），所以没选区就两头都按光标算
        compose.begin(text, cursor, hasSelection ? selectionStart : cursor);
        text = compose.show(preedit);
        cursor = selectionStart = compose.caret();
        hasSelection = false;
        updateDisplayText();
    }

    /** 组合结束 / 取消：文字和选区还原成组合开始时的样子（提交的文本接着照常逐字 {@code keyTyped} 打进来）。 */
    private void endComposition() {
        if (!compose.on()) return;
        text = compose.textBefore();
        cursor = compose.cursorBefore();
        selectionStart = compose.selectionBefore();
        hasSelection = selectionStart != cursor;
        compose.end();
        updateDisplayText();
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
                // 还在输入法组合中就有字符进来（按约定后端会先把组合收尾，这儿兜一下）：先把框还原，不然预编辑文本留在文字里
                if (compose.on()) endComposition();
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

    // =================== 输入法：画的那一头 ===================

    @Override
    public void draw (Batch batch, float parentAlpha) {
        drawnAlpha = parentAlpha;
        super.draw(batch, parentAlpha);
        // 光标在屏幕上的位置告诉输入法桥（候选窗跟着它）。组合中不报：候选窗别跟着拼音一个字一个字地跳
        if (!compose.on()) reportCaret();
    }

    /** 光标那一行在屏幕上的哪儿（同 drawCursor 的算法）。 */
    private void reportCaret() {
        BitmapFont font = getStyle().font;
        float caretX = textOffset + glyphPositions.get(cursor) - glyphPositions.get(visibleTextStart) + fontOffset;
        caretX = MathUtils.clamp(caretX, 0f, Math.max(0f, getWidth()));
        float baseline = getTextY(font, getBackgroundDrawable());
        ImeWiring.caret(this, caretX, baseline + font.getDescent(), baseline + font.getCapHeight());
    }

    /** 文字后面给组合中的那一段画一条下划线（每一字的 x 从 glyphPositions 算，同光标）。 */
    @Override
    protected void drawText (Batch batch, BitmapFont font, float x, float y) {
        super.drawText(batch, font, x, y);
        if (!compose.on() || compose.preedit().isEmpty()) return;
        int from = MathUtils.clamp(compose.preeditStart(), visibleTextStart, visibleTextEnd);
        int to = MathUtils.clamp(compose.preeditStart() + compose.preedit().length(), visibleTextStart, visibleTextEnd);
        if (to <= from) return;
        float x0 = x + textOffset + glyphPositions.get(from) - glyphPositions.get(visibleTextStart) + fontOffset;
        float x1 = x + textOffset + glyphPositions.get(to) - glyphPositions.get(visibleTextStart) + fontOffset;
        // 框里只画得下看得见的那一截
        float left = x + textOffset, right = left + getWidth();
        x0 = Math.max(x0, left);
        x1 = Math.min(x1, right);
        if (x1 - x0 < 1f) return;

        TextFieldStyle s = getStyle();
        Color c = isDisabled() && s.disabledFontColor != null ? s.disabledFontColor
                : hasKeyboardFocus() && s.focusedFontColor != null ? s.focusedFontColor : s.fontColor;
        float thick = Math.max(1f, font.getCapHeight() / 12f);
        float uy = y - thick - Math.max(1f, thick);
        // 存下画笔的颜色，画完还回去
        float br = batch.getColor().r, bg = batch.getColor().g, bb = batch.getColor().b, ba = batch.getColor().a;
        batch.setColor(c.r, c.g, c.b, c.a * drawnAlpha);
        composeLine().draw(batch, x0, uy, x1 - x0, thick);
        batch.setColor(br, bg, bb, ba);
    }
}
