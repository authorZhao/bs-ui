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

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

/**
 * Bootstrap 风格菜单栏：横向排列的菜单按钮，每个对应一个下拉子菜单。
 *
 * <p>用法：</p>
 * <pre>{@code
 * BsMenuBar bar = new BsMenuBar(skin);
 * BsMenuBar.BsMenu file = bar.addMenu("File");
 * file.addItem("New", () -> ...);
 * file.addItem("Open", () -> ...);
 * file.addSeparator();           // 一道分隔线
 * BsMenuBar.BsMenu recent = file.addSubmenu("Open Recent");   // 二级菜单（0.4.2 起）：悬上去在右边展开
 * recent.addItem("a.md", () -> ...);
 * recent.addItem("b.md", () -> ...);
 * file.addItem("Exit", () -> ...);
 * bar.setItemAlign(Align.left);  // 下拉里的项靠左排（默认居中；0.4.2 起）
 * }</pre>
 *
 * <p>点击菜单按钮会在按钮下方弹出一个浮层（{@link BsMenuPopup}）显示所有 item；
 * 点 item 触发回调并关闭浮层，点外部或按 Esc 也关闭。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
public class BsMenuBar extends Table {

    /** 单个菜单项：label + 触发动作；也可以是灰的、一道分隔线、带二级菜单的。 */
    public static class BsMenuItem {
        public final String label;
        public final Runnable action;
        public final boolean separator;
        /** 灰的（看得见、点不动）。 */
        public final boolean disabled;
        /** 二级菜单：不是 null 的话这一项悬上去在右边展开它的那些项，自己不做事。 */
        public final BsMenu submenu;

        public BsMenuItem(String label, Runnable action) {
            this(label, action, false, false, null);
        }

        /** separator 占位项：label 传 null，不可点击。 */
        public BsMenuItem() {
            this(null, null, false, true, null);
        }

        private BsMenuItem(String label, Runnable action, boolean disabled, boolean separator, BsMenu submenu) {
            this.label = label; this.action = action; this.separator = separator;
            this.disabled = disabled; this.submenu = submenu;
        }
    }

    /** 一个菜单（标题 + 触发按钮 + items 列表）。二级菜单也是它（没有按钮，不自己弹）。 */
    public static class BsMenu {
        public final String title;
        @Getter
        public final List<BsMenuItem> items = new ArrayList<>();
        /** 菜单栏上的那个标题按钮；二级菜单没有（null）。 */
        public final TextButton button;
        private final Skin skin;
        /** 下拉里各项的字怎么对齐；null = 跟菜单栏的（{@link BsMenuBar#setItemAlign}）。 */
        Integer itemAlign;
        private BsMenuPopup popup;

        public BsMenu(String title, TextButton button, Skin skin) {
            this.title = title; this.button = button; this.skin = skin;
        }

        /** 添加一个可点击项。 */
        public BsMenu addItem(String label, Runnable action) {
            items.add(new BsMenuItem(label, action));
            return this;
        }

        /** 添加一个灰的项（看得见、点不动）。 */
        public BsMenu addDisabled(String label) {
            items.add(new BsMenuItem(label, null, true, false, null));
            return this;
        }

        /** 添加一道分隔线（开头、结尾、连着的那些不画）。 */
        public BsMenu addSeparator() {
            items.add(new BsMenuItem());
            return this;
        }

        /**
         * 添加一项带二级菜单的（0.4.2 起）：下拉里多一项 {@code title}，鼠标悬上去在右边展开它自己的那些项。
         * 返回的那一个往下 {@link #addItem} / {@link #addSeparator} / {@link #addSubmenu}（三级也行）。
         */
        public BsMenu addSubmenu(String title) {
            BsMenu sub = new BsMenu(title, null, skin);
            items.add(new BsMenuItem(title, null, false, false, sub));
            return sub;
        }

        /** 这一个菜单下拉里的字怎么对齐：{@code Align.center} / {@code Align.left} / {@code Align.right}。 */
        public BsMenu setItemAlign(int align) {
            this.itemAlign = align;
            return this;
        }

        /** 在 anchor 按钮下方弹出 items 浮层。二级菜单不自己弹（它是上一级悬上去的时候带的）。 */
        public void showPopup() {
            if (button == null || button.getStage() == null) return;
            List<BsMenuPopup.Item> list = toPopupItems();
            if (list.isEmpty()) return;
            if (popup != null && popup.isOpen()) {
                popup.close();
                return;
            }
            popup = new BsMenuPopup(BsUI.getSkin());
            popup.setItemAlign(itemAlign != null ? itemAlign : Align.center);
            // popup 关闭时（任何路径：点item/外部/Esc）都通知 onClose，让 menu bar 清按钮 checked
            popup.setOnClose(() -> {
                if (button.isChecked()) button.setChecked(false);
            });
            popup.showItems(button.getStage(), button, list);
        }

        /** 这一个菜单（连着它的二级、三级）摊成浮层要画的那些项。 */
        List<BsMenuPopup.Item> toPopupItems() {
            List<BsMenuPopup.Item> out = new ArrayList<>();
            for (BsMenuItem it : items) {
                if (it.separator) {
                    out.add(BsMenuPopup.Item.separator());
                } else if (it.submenu != null) {
                    out.add(BsMenuPopup.Item.submenu(it.label, it.submenu.toPopupItems()));
                } else if (it.disabled) {
                    out.add(BsMenuPopup.Item.disabled(it.label));
                } else {
                    out.add(BsMenuPopup.Item.of(it.label, it.action));
                }
            }
            return out;
        }

        public boolean isPopupOpen() {
            return popup != null && popup.isOpen();
        }

        public void closePopup() {
            if (popup != null) popup.close();
        }
    }

    @Getter
    private final List<BsMenu> menus = new ArrayList<>();
    /** 下拉里各项的字默认怎么对齐：新加的菜单用它；已经加了的拿 {@link #setItemAlign} 一起改。 */
    private int itemAlign = Align.center;

    public BsMenuBar(Skin skin) {
        setBackground(skin.newDrawable("bs-menu-bar-bg"));
        pad(2);
        left();
    }

    /**
     * 下拉里各项的字怎么对齐（0.4.2 起）：{@code Align.center}（默认，和以前一样）/ {@code Align.left} / {@code Align.right}。
     * 已经加了的菜单跟着改，之后加的菜单也用它。只要改一个菜单的用 {@link BsMenu#setItemAlign}。
     */
    public BsMenuBar setItemAlign(int align) {
        itemAlign = align;
        for (BsMenu m : menus) m.itemAlign = align;
        return this;
    }

    /**
     * 添加一个菜单标题按钮（不含 items，items 通过返回的 BsMenu.addItem 继续追加）。
     */
    public BsMenu addMenu(String title) {
        return addMenu(title, null);
    }

    /**
     * 添加一个带图标的菜单标题按钮。
     * @param title 标题
     * @param icon 图标 Drawable（null=无图标）；可用 {@link BsIcon#get(String)} 加载
     */
    public BsMenu addMenu(String title, Drawable icon) {
        TextButton btn = new TextButton(title, BsUI.getSkin(), "bs-menu-title");
        btn.setProgrammaticChangeEvents(false);
        // 加图标（如果有）：直接重排 cell 加 Image
        if (icon != null) {
            com.badlogic.gdx.scenes.scene2d.ui.Image img = new com.badlogic.gdx.scenes.scene2d.ui.Image(icon);
            img.setScaling(com.badlogic.gdx.utils.Scaling.fit);
            com.badlogic.gdx.scenes.scene2d.ui.Label label = btn.getLabel();
            btn.clearChildren();
            btn.add(img).size(16, 16).padRight(4);
            btn.add(label);
        }
        BsMenu menu = new BsMenu(title, btn, BsUI.getSkin());
        menu.itemAlign = itemAlign;
        menus.add(menu);
        // 点击按钮：弹/收浮层（手动管理 checked 视觉，避免 ClickListener over 状态在
        // backdrop 场景下卡死导致按钮变深色）
        btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (menu.isPopupOpen()) {
                    menu.closePopup();
                    btn.setChecked(false);
                } else {
                    // 关闭其它菜单的浮层 + 清除其它按钮的 checked
                    for (BsMenu m : menus) {
                        if (m != menu) {
                            m.closePopup();
                            m.button.setChecked(false);
                        }
                    }
                    menu.showPopup();
                    btn.setChecked(true);
                }
            }
        });
        add(btn).padRight(2);
        return menu;
    }

    /**
     * 关闭所有菜单的浮层（外部点击关闭 backdrop 时 BsMenuPopup 自行 close，但按钮的 checked
     * 状态需要这里清；可由 backdrop close 钩子或屏幕 refresh 调用）。
     */
    public void closeAllMenus() {
        for (BsMenu m : menus) {
            m.closePopup();
            m.button.setChecked(false);
        }
    }
}
