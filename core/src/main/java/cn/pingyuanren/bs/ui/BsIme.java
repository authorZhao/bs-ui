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

import com.badlogic.gdx.utils.Null;

/**
 * 输入法桥（2026-12-17）：平台登记一个，{@link BsTextField} / {@link BsTextArea} 就能收到"组合中"的预编辑文本
 * （拼音还没上屏那一段），提交的文本照常从 {@code keyTyped} 进来。
 *
 * <p>没有登记（缺省）的时候什么都不发生：桌面上文字框一直以来的样子；网页上退回 {@code Gdx.input.getTextInput} 那个弹窗。</p>
 *
 * <p>事件和 SDL3 桌面那套对齐（gdx-backend 的 {@code Sdl3TextInputDelegate}）：</p>
 * <ul>
 *  <li>{@link Bridge.Listener#onComposition}：组合中文本变了，<b>不进</b> {@code keyTyped}，由文字框自己画
 *      （{@link BsTextField} 是原位显示加下划线）；空串 = 组合结束。</li>
 *  <li>提交：同一段文本后端会再逐字走一遍 {@code keyTyped}，所以 {@link Bridge.Listener#onCommit} 只是知会一声。</li>
 * </ul>
 *
 * @author authorZhao
 * @since 2026-12-17
 */
public final class BsIme {

    private BsIme() {}

    /** 平台的输入法桥。网页上是隐藏 textarea 那个（{@code BsJsImeBridge}，在 teavm 模块里，要拷文件）。 */
    public interface Bridge {
        /** 输入法事件监听。都输入法事件的同一条路上调（网页上是 DOM 事件里，和 {@code keyTyped} 同一个线程）。 */
        interface Listener {
            /**
             * 输入法组合中：{@code text} = 当前的预编辑文本（空串 = 组合结束）。
             * {@code start} / {@code length} = 光标 / 选区在预编辑文本里的位置（拿不到的平台给 0 和整段长度）。
             */
            default void onComposition(String text, int start, int length) {
            }

            /** 一段文本提交（上屏）。同一段文本后端还会逐字走一遍 {@code keyTyped}，别重复插。 */
            default void onCommit(String text) {
            }
        }

        /** 当前的文字目标；null = 没有（这时候不该有输入法事件送进来）。 */
        void setListener(@Null Listener listener);

        /**
         * 让候选窗贴着光标。坐标是<b>屏幕像素</b>（{@code Gdx.graphics} 的那一套）、原点在左上，
         * 同 {@code Stage.stageToScreenCoordinates} 的结果；{@code height} = 光标那一行的高。
         */
        void setCaretArea(float x, float y, float width, float height);

        /** 文字目标要不要收输入了：true 就把平台的输入法目标顶上来（网页上是把隐藏的 textarea 聚焦）。 */
        void setActive(boolean active);

        /** 这个桥能不能用。不能用的话文字框当没登记。 */
        default boolean available() {
            return true;
        }
    }

    private static volatile Bridge bridge;

    /** 登记平台的桥（网页启动器里一句：{@code BsJsImeBridge.register()}）。传 null 取消。 */
    public static void register(@Null Bridge bridge) {
        BsIme.bridge = bridge;
    }

    /** 登记过的桥；没登记是 null。 */
    public static @Null Bridge registered() {
        return bridge;
    }

    /** 登记了、而且能用：文字框走原地组合，不弹窗。 */
    static boolean inline() {
        Bridge b = bridge;
        if (b == null) return false;
        try {
            return b.available();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 给 libGDX <b>原生</b>的 {@link com.badlogic.gdx.scenes.scene2d.ui.TextField} 也接上输入法（2026-12-17）。
     * {@link BsTextField} / {@link BsTextArea} 不用调——构造的时候自己接了；工程里自己 {@code new TextField(...)} 的那些，建出来以后调一句这个。
     *
     * <p>原生框拿不到内部字段：组合中的文本是整段设进去的（撤销栈会被清、那一段没有下划线）。
     * 要完整的那一套（不进撤销、有下划线）把框换成 {@link BsTextField}。没登记桥、或者桥不能用的时候什么都不做（桌面上调了也无妨）。</p>
     */
    public static void watch(com.badlogic.gdx.scenes.scene2d.ui.TextField field) {
        if (inline()) ImeRawField.watch(field);
    }
}
