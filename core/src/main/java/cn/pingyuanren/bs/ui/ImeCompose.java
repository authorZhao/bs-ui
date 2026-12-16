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

/**
 * 原位组合的账（{@link BsTextField} / {@link BsTextArea} 共用）。libGDX 的文字框没有"预编辑"这一层，
 * 组合中的文本是直接放进文字里显示的：开始的时候记下两头和现场，每次给出整段新的文本；结束的时候由宿主把现场还原回去。
 *
 * @author authorZhao
 * @since 2026-12-17
 */
final class ImeCompose {

    private boolean on;
    private String prefix = "", suffix = "";
    private String textBefore = "", preedit = "";
    private int cursorBefore, selectionBefore;

    boolean on() {
        return on;
    }

    /** 当前显示着的预编辑文本（没在组合 = 空串）。 */
    String preedit() {
        return preedit;
    }

    /** 预编辑文本在整段文本里的起点。 */
    int preeditStart() {
        return prefix.length();
    }

    String textBefore() {
        return textBefore;
    }

    int cursorBefore() {
        return cursorBefore;
    }

    int selectionBefore() {
        return selectionBefore;
    }

    /**
     * 组合开始：记下现场。已经在组合里了就什么都不做。
     * 有选区的话照"打字盖掉选区"办：选区里的内容先让位给预编辑文本，结束以后整体还原。
     */
    void begin(String text, int cursor, int selectionStart) {
        if (on) return;
        on = true;
        textBefore = text;
        cursorBefore = cursor;
        selectionBefore = selectionStart;
        int from = Math.min(cursor, selectionStart), to = Math.max(cursor, selectionStart);
        prefix = text.substring(0, from);
        suffix = text.substring(to);
    }

    /** 预编辑文本换成它；返回整段新的文本（两头不动，中间是预编辑文本）。调用方得先 {@link #begin} 过。 */
    String show(String preedit) {
        this.preedit = preedit == null ? "" : preedit;
        return prefix + this.preedit + suffix;
    }

    /** 光标该在哪儿：预编辑文本的末尾。 */
    int caret() {
        return prefix.length() + preedit.length();
    }

    /** 组合结束。 */
    void end() {
        on = false;
        preedit = "";
    }
}
