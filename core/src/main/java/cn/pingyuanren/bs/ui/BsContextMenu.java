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

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Timer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/// 右键上下文菜单（桌面 GUI 高频能力）：给任意 Actor 挂一个右键菜单，
/// 右键（桌面）或长按（触屏 500ms）时在点击位置弹出。
///
/// 用法：
/// ```java
/// new BsContextMenu()
///         .add("复制",   () -> copy())
///         .add("粘贴",   () -> paste())
///         .addDisabled("重命名（只读）")
///         .addSeparator()
///         .addSubmenu("发送到",                 // 二级菜单（0.4.2 起）：悬上去在右边展开
///                 BsMenuPopup.Item.of("桌面", () -> ...),
///                 BsMenuPopup.Item.of("U 盘", () -> ...))
///         .add("删除",   () -> delete())
///         .attach(actor);   // 右键/长按该 actor 即弹出
///
/// // 也可手动弹出（如点击"菜单"按钮）：
/// contextMenu.show(stage, stageX, stageY);
/// contextMenu.setItemAlign(Align.left);   // 项靠左排（默认居中；0.4.2 起）
/// ```
///
/// 实现要点：
/// - 画的、管的都在 `BsMenuPopup` 里（背板、项、二级菜单、对齐），这儿只管"什么时候在哪儿弹"。
/// - 弹层延后一帧（postRunnable），避开"在 touchDown 中 addActor 被同一事件移除"的坑。
/// - 触屏无右键 → 用 `Timer` 实现长按；移动超过阈值取消。
///
/// 不含：键盘上下方向键导航、图标项。可后续扩展。
/// @author authorZhao
/// @since 2026-07-16
public class BsContextMenu {

    /// 单个菜单项（老的那一套，留着兼容）：文字、动作、灰的、分隔线。
    /// 要二级菜单的用浮层那一套的 `BsMenuPopup.Item`（`add(BsMenuPopup.Item)` / `addSubmenu`）。
    public static final class Item {
        final String text;
        final Runnable action;
        final boolean disabled;
        final boolean separator;

        private Item(String text, Runnable action, boolean disabled, boolean separator) {
            this.text = text; this.action = action; this.disabled = disabled; this.separator = separator;
        }
        /// 普通可点击项。
        public static Item of(String text, Runnable action) { return new Item(text, action, false, false); }
        /// 禁用项（灰显、不触发）。
        public static Item disabled(String text) { return new Item(text, null, true, false); }
        /// 分隔线。
        public static Item separator() { return new Item(null, null, false, true); }
    }

    private static final float LONG_PRESS_SEC = 0.5f;
    private static final float LONG_PRESS_MOVE_TOL = 16f;
    private static final float ITEM_MIN_W = 140f;

    /// 要画的那些项（浮层那一套的模型；老的那一套 `Item` 加进来的时候换成它）。
    private final List<BsMenuPopup.Item> items = new ArrayList<>();
    /// 已挂载 actor → listener，用于 detach。
    private final Map<Actor, EventListener> attached = new IdentityHashMap<>();
    /// 正开着的那张浮层（真画东西、管背板和二级菜单的）。
    private BsMenuPopup popup;
    /// 项上的字怎么对齐：Align.center / left / right。
    private int itemAlign = Align.center;
    private Runnable onClose;

    public BsContextMenu() { this(BsUI.getSkin()); }

    /// skin 参数保留以对齐其它组件 API；实际渲染始终取当前主题 skin（见 `BsMenuPopup`），
    /// 因为菜单按需弹出，可能在切主题后才打开，不能缓存构造时的 skin。
    public BsContextMenu(Skin skin) { }

    /// 关闭时的回调（点 item / 点外部 / Esc / close() 都触发）。
    public BsContextMenu setOnClose(Runnable onClose) { this.onClose = onClose; return this; }

    /// 项上的字怎么对齐（0.4.2 起）：{@code Align.center}（默认）/ {@code Align.left} / {@code Align.right}。
    public BsContextMenu setItemAlign(int align) { this.itemAlign = align; return this; }

    // =================== 构建菜单项（builder，返回 this）===================

    public BsContextMenu add(String text, Runnable action) { items.add(BsMenuPopup.Item.of(text, action)); return this; }
    public BsContextMenu addDisabled(String text) { items.add(BsMenuPopup.Item.disabled(text)); return this; }
    public BsContextMenu addSeparator() { items.add(BsMenuPopup.Item.separator()); return this; }
    public BsContextMenu addItem(Item item) {
        if (item == null) return this;
        if (item.separator) items.add(BsMenuPopup.Item.separator());
        else if (item.disabled) items.add(BsMenuPopup.Item.disabled(item.text));
        else items.add(BsMenuPopup.Item.of(item.text, item.action));
        return this;
    }

    /// 直接加浮层那一套的项（可以是带二级菜单的 `BsMenuPopup.Item.submenu(...)`）。
    public BsContextMenu add(BsMenuPopup.Item item) {
        if (item != null) items.add(item);
        return this;
    }

    /// 加一项带二级菜单的（0.4.2 起）：悬上去在右边展开 `children`。`children` 里也可以再带二级菜单。
    public BsContextMenu addSubmenu(String text, BsMenuPopup.Item... children) {
        items.add(BsMenuPopup.Item.submenu(text, Arrays.asList(children)));
        return this;
    }

    public BsContextMenu clear() { items.clear(); return this; }

    // =================== 挂载 ===================

    /// 挂到 actor：右键（桌面）/ 长按（触屏）时在点击位置弹出。
    /// 会把 actor 置为 `Touchable.enabled`（否则接收不到事件）；重复 attach 同一 actor 会先移除旧监听。
    public BsContextMenu attach(Actor actor) {
        if (actor == null) return this;
        detach(actor);
        actor.setTouchable(Touchable.enabled);
        EventListener l = createListener(actor);
        actor.addListener(l);
        attached.put(actor, l);
        return this;
    }

    /// 移除某 actor 上的监听。
    public void detach(Actor actor) {
        if (actor == null) return;
        EventListener l = attached.remove(actor);
        if (l != null) actor.removeListener(l);
    }

    /// 移除所有已挂载的监听。
    public void detachAll() {
        for (Map.Entry<Actor, EventListener> e : new ArrayList<>(attached.entrySet())) {
            e.getKey().removeListener(e.getValue());
        }
        attached.clear();
    }

    // =================== 显隐 ===================

    /// 在 stage 坐标 `(x, y)` 弹出菜单（左下原点）。可在任何时机直接调用。
    public void show(Stage stage, float x, float y) {
        if (stage == null || items.isEmpty()) return;
        if (popup != null && popup.isOpen()) popup.close();
        BsMenuPopup next = new BsMenuPopup(BsUI.getSkin());
        next.setItemAlign(itemAlign).setMinItemWidth(ITEM_MIN_W);
        next.setOnClose(() -> {
            if (onClose != null) onClose.run();
        });
        popup = next;
        // postRunnable 延迟一帧（在 showItemsAt 里）：避开"在 touchDown 中 addActor 被同一事件移除"的坑。
        // 项在调的时候拍下来：调完马上改 items 的不影响这一张
        next.showItemsAt(stage, x, y, List.copyOf(items));
    }

    public void close() {
        if (popup != null) popup.close();
    }

    public boolean isOpen() { return popup != null && popup.isOpen(); }

    // =================== 内部 ===================

    private EventListener createListener(Actor actor) {
        return new InputListener() {
            float downX, downY;
            Timer.Task longPressTask;

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                // 桌面右键：直接弹
                if (button == Input.Buttons.RIGHT) {
                    Vector2 p = actor.localToStageCoordinates(new Vector2(x, y));
                    show(actor.getStage(), p.x, p.y);
                    return true;
                }
                // 触屏长按（pointer 0，触屏上即手指）
                if (pointer == 0 && button == Input.Buttons.LEFT) {
                    downX = x;
                    downY = y;
                    cancelLongPress();
                    final float lx = x, ly = y;
                    longPressTask = Timer.schedule(new Timer.Task() {
                        @Override
                        public void run() {
                            Vector2 p = actor.localToStageCoordinates(new Vector2(lx, ly));
                            Stage s = actor.getStage();
                            if (s != null) show(s, p.x, p.y);
                        }
                    }, LONG_PRESS_SEC);
                }
                return false;  // 左键不拦截，保证 actor 自身点击仍可用
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                cancelLongPress();
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (longPressTask != null
                        && (Math.abs(x - downX) > LONG_PRESS_MOVE_TOL || Math.abs(y - downY) > LONG_PRESS_MOVE_TOL)) {
                    cancelLongPress();  // 移动过多，判定为拖拽而非长按
                }
            }

            private void cancelLongPress() {
                if (longPressTask != null) { longPressTask.cancel(); longPressTask = null; }
            }
        };
    }
}
