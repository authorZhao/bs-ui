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

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.math.Vector2;

/**
 * 文字框和输入法桥之间的接线（2026-12-17）：键盘焦点到了，就把 {@link BsIme.Bridge} 的监听换成这个框；
 * 组合中的文本怎么显示由宿主自己办（{@link Host}）；每帧把光标在屏幕上的位置告诉桥（候选窗跟着它）。
 *
 * @author authorZhao
 * @since 2026-12-17
 */
final class ImeWiring {

    /** 挂了接线的文字框要办的两件事。 */
    interface Host {
        /**
         * 组合中的文本换成 {@code preedit}；空串 = 组合结束 / 取消，文字框要还原成组合开始时的样子。
         * 提交的文本不在这儿给：后端会接着逐字走 {@code keyTyped}。
         */
        void showComposition(String preedit);
    }

    private static final Vector2 TMP = new Vector2();

    private ImeWiring() {}

    /** 给文字框挂上焦点转播。 */
    static void attach(TextField field, Host host) {
        BsIme.Bridge.Listener listener = new BsIme.Bridge.Listener() {
            @Override
            public void onComposition(String text, int start, int length) {
                host.showComposition(text == null || text.isEmpty() ? "" : text);
            }

            @Override
            public void onCommit(String text) {
                host.showComposition("");       // 组合收尾：框里先还原，提交的文本接着照常打进来
            }
        };
        field.addListener(new FocusListener() {
            @Override
            public void keyboardFocusChanged(FocusListener.FocusEvent event, Actor actor, boolean focused) {
                BsIme.Bridge bridge = BsIme.registered();
                if (bridge == null) return;
                if (focused) {
                    bridge.setListener(listener);
                    bridge.setActive(true);
                } else {
                    host.showComposition("");    // 焦点丢了：组合中的那段不算
                    bridge.setListener(null);
                    // 焦点交给别的文字框（连 libGDX 原生的也算）：桥先留着，接手的那个会把自己的监听换上来
                    if (!(event.getRelatedActor() instanceof TextField)) bridge.setActive(false);
                }
            }
        });
    }

    /**
     * 把光标在屏幕上的位置告诉桥。文字框画完以后调（那时候排好了版）。
     *
     * @param localX   光标在文字框里的 x（框内坐标，原点在左下）
     * @param baseline 光标那一行的基线在文字框里的 y
     * @param lineTop  那一行顶在文字框里的 y
     */
    static void caret(TextField field, float localX, float baseline, float lineTop) {
        if (BsIme.registered() == null || !field.hasKeyboardFocus()) return;
        Stage stage = field.getStage();
        if (stage == null) return;
        TMP.set(localX, baseline);
        field.localToStageCoordinates(TMP);
        stage.stageToScreenCoordinates(TMP);
        float sx = TMP.x, syBottom = TMP.y;
        TMP.set(localX, lineTop);
        field.localToStageCoordinates(TMP);
        stage.stageToScreenCoordinates(TMP);
        BsIme.registered().setCaretArea(sx, TMP.y, 1f, Math.max(1f, syBottom - TMP.y));
    }
}
