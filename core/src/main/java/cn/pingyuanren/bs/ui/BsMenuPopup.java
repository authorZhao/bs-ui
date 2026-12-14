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
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.TimeUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * 菜单弹出浮层：{@link BsMenuBar} 的下拉、{@link BsContextMenu}（右键菜单）都画在它上头。
 * 列出一些项供用户选择；点一项触发回调并关闭，点浮层外或按 Esc 也关闭。
 *
 * <p>实现要点：</p>
 * <ul>
 *   <li>用一个透明全屏 backdrop 捕获"点外部"事件以关闭浮层（拦截事件防止穿透到下层 UI）。</li>
 *   <li>浮层内每个 item 是一个独立的 {@link TextButton}（带 hover 视觉），
 *       避免使用 scene2d List+ScrollPane 在 backdrop 场景下事件时序不稳的问题。</li>
 *   <li>定位：根据触发按钮的屏幕坐标显示在按钮下方；下方空间不够则翻到上方。</li>
 *   <li>项太多、超过舞台七成高（0.4.2 起）：放进滚动面板里，滚轮滚。以前是截顶，底下的项画到面板外头。</li>
 * </ul>
 *
 * <p><b>项怎么对齐</b>（0.4.2 起，{@link #setItemAlign}）：{@code Align.center}（默认，和以前一样）/ {@code Align.left} /
 * {@code Align.right}。菜单栏那一头是 {@code BsMenuBar.setItemAlign}（整条）或 {@code BsMenu.setItemAlign}（一个菜单），
 * 右键菜单那一头是 {@code BsContextMenu.setItemAlign}。</p>
 *
 * <p><b>二级菜单</b>（0.4.2 起）：{@link Item#submenu} 的项鼠标悬上去，在右边展开它的那些项；鼠标挪到同一级的别的项上
 * 过一小会儿收起来（留出斜着挪过去的余地），整张菜单关的时候跟着关。</p>
 *
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public class BsMenuPopup {

    /** 菜单里的一项：普通可点的 / 灰的 / 一道分隔线 / 带二级菜单的。 */
    public static final class Item {
        final String text;
        final Runnable action;
        final boolean disabled;
        final boolean separator;
        /** 二级菜单的那些项；不是二级菜单是 null。 */
        final List<Item> children;

        private Item(String text, Runnable action, boolean disabled, boolean separator, List<Item> children) {
            this.text = text; this.action = action; this.disabled = disabled; this.separator = separator; this.children = children;
        }

        /** 普通可点击项。 */
        public static Item of(String text, Runnable action) { return new Item(text, action, false, false, null); }

        /** 灰的：看得见、点不动。 */
        public static Item disabled(String text) { return new Item(text, null, true, false, null); }

        /** 一道分隔线。 */
        public static Item separator() { return new Item(null, null, false, true, null); }

        /** 带二级菜单的项：鼠标悬上去在右边展开 {@code children}，这一项自己不做事。 */
        public static Item submenu(String text, List<Item> children) {
            return new Item(text, null, false, false, children == null ? List.of() : List.copyOf(children));
        }

        public String text() { return text; }

        public Runnable action() { return action; }

        public boolean isDisabled() { return disabled; }

        public boolean isSeparator() { return separator; }

        /** 二级菜单的那些项；不是二级菜单是 null。 */
        public List<Item> children() { return children; }
    }

    /** 鼠标挪到别的项上以后，二级菜单过这么久（毫秒）才收——留出斜着挪进二级菜单的余地。 */
    static final long SUBMENU_GRACE_MS = 250L;
    /** 浮层最高到舞台的这么多个百分点。 */
    static final float MAX_HEIGHT_SHARE = 0.7f;
    /** 菜单里的滚动条多宽、滑块最短多长（设计像素）。 */
    private static final float BAR_WIDTH = 8f, BAR_MIN_KNOB = 24f;

    /** 浮层的面板（背景、留白；项多了里头是滚动面板）。 */
    private Table root;
    /** 项太多的时候装项的那个滚动面板；不用滚是 null。 */
    private ScrollPane scroller;
    /** 拿滚动焦点之前焦点在谁身上：关的时候还回去。 */
    private Actor scrollFocusBefore;
    private Actor backdrop;
    private boolean open;
    private Runnable onClose;

    /** 项上的字怎么对齐：Align.center / left / right。 */
    private int itemAlign = Align.center;
    /** 每一项至少多宽。 */
    private float minItemWidth = 120f;

    // ---- 二级菜单 ----
    /** 这一层画的是哪些项（二级菜单认"展开的是不是同一项"用）。 */
    private final List<Item> items = new ArrayList<>();
    /** 最外面那一层才有背板；里层的记着它的上一级、上一级记着现在展开着的下一级。 */
    private BsMenuPopup parent, child;
    /** 下一级到这个时间点还没人管就收起来；0 = 不收。 */
    private long childHideAt;
    /** 鼠标现在在这一层的菜单里。 */
    private boolean hovered;

    public BsMenuPopup(Skin skin) {
    }

    /** 设置 popup 关闭时的回调（任何路径关闭都会触发：点 item、点外部、按 Esc、close()）。 */
    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    /** 项上的字怎么对齐：{@code Align.center}（默认）/ {@code Align.left} / {@code Align.right}。 */
    public BsMenuPopup setItemAlign(int itemAlign) {
        this.itemAlign = itemAlign;
        return this;
    }

    /** 每一项至少多宽（菜单栏的下拉默认 120，右键菜单默认 140）。 */
    public BsMenuPopup setMinItemWidth(float minWidth) {
        this.minItemWidth = minWidth;
        return this;
    }

    // ===================== 显示 =====================

    /**
     * 显示浮层，浮层左上角紧贴 anchor 按钮的左下角；下方空间不够则翻到按钮上方。
     *
     * @param labels  可点击项的文本（按显示顺序）
     * @param actions 对应位置的回调（点 item 时执行并关闭浮层）
     */
    public void show(Stage stage, Actor anchor, List<String> labels, List<Runnable> actions) {
        showItems(stage, anchor, convert(labels, actions));
    }

    /** 同 {@link #show}，项可以是灰的、分隔线、带二级菜单的。 */
    public void showItems(Stage stage, Actor anchor, List<Item> menuItems) {
        List<Item> list = clean(menuItems);
        if (stage == null || anchor == null || list.isEmpty()) return;
        if (open) close();

        Vector2 btnPos = anchor.localToStageCoordinates(new Vector2(0, 0));
        float btnBottom = btnPos.y;
        float btnTop = btnPos.y + anchor.getHeight();

        backdrop = makeBackdrop(stage);
        root = makeRoot(stage, list);
        items.addAll(list);

        // 定位：默认放按钮下方；下方不够则翻到按钮上方（翻上去也不许伸出舞台的顶，见 placeY）
        float x = btnPos.x;
        float y = placeY(stage, btnBottom - root.getHeight(), btnTop, root.getHeight());
        if (x + root.getWidth() > stage.getWidth()) {
            x = stage.getWidth() - root.getWidth();
        }
        if (x < 0) x = 0;
        root.setPosition(x, y);

        stage.addActor(backdrop);
        stage.addActor(root);
        stage.setKeyboardFocus(backdrop);
        open = true;
    }

    /**
     * 竖着放在哪儿（2026-12-10，0.4.9）。{@code below} = 放在按钮 / 点的下头，{@code above} = 下头放不下、翻到上头。
     * 翻到上头又伸出了舞台的顶（点在窗口的下半截、菜单比点上头的地方还高），或者菜单比舞台还高：贴着顶 / 贴着底。
     * <b>菜单不许伸出窗口外头去</b>：右键菜单的项多了以后装进滚动面板（最多到舞台的七成），窗口矮的时候（800 像素）
     * 在下半截点开它，翻到上头那一截顶上几项就在窗口外头了——看不见也点不着（gdx-md 的出图看出来的：面板下沿 526、上沿 1086、窗口高 800）。
     */
    private static float placeY(Stage stage, float below, float above, float height) {
        float y = below >= 0f ? below : above;
        if (y + height > stage.getHeight()) y = stage.getHeight() - height;
        return Math.max(0f, y);
    }

    /**
     * 按屏幕坐标显示浮层（不依赖 anchor actor，用于右键菜单等"凭空弹出"场景）。
     * <p><b>兼容性</b>：保留 {@link EditorPopupMenu} 的 postRunnable 延迟一帧行为
     * （避免在 touchDown 事件中立即 addActor 被同一事件移除）。</p>
     *
     * @param stage 目标 stage
     * @param x 屏幕坐标 X（左下原点）
     * @param y 屏幕坐标 Y
     * @param labels 显示项文本
     * @param actions 对应位置回调
     */
    public void showAt(Stage stage, float x, float y, List<String> labels, List<Runnable> actions) {
        showItemsAt(stage, x, y, convert(labels, actions));
    }

    /** 同 {@link #showAt}，项可以是灰的、分隔线、带二级菜单的。 */
    public void showItemsAt(Stage stage, float x, float y, List<Item> menuItems) {
        if (stage == null) return;
        // postRunnable 延迟一帧（坑 8：showMenu 在 touchDown 中调用导致同一事件移除）
        com.badlogic.gdx.Gdx.app.postRunnable(() -> {
            if (open) close();  // 防重入
            buildAndShowAt(stage, x, y, clean(menuItems));
        });
    }

    private void buildAndShowAt(Stage stage, float x, float y, List<Item> list) {
        if (list.isEmpty()) return;
        backdrop = makeBackdrop(stage);
        root = makeRoot(stage, list);
        items.addAll(list);

        // 边界纠正（默认左下原点定位，超出 stage 则向左 / 下调整；翻到上头也不许伸出顶，见 placeY）
        float px = x;
        float py = placeY(stage, y - root.getHeight(), y, root.getHeight());
        if (px + root.getWidth() > stage.getWidth()) px = stage.getWidth() - root.getWidth();
        if (px < 0) px = 0;
        root.setPosition(px, py);

        stage.addActor(backdrop);
        stage.addActor(root);
        stage.setKeyboardFocus(backdrop);
        root.toFront();
        open = true;
    }

    /**
     * 展开二级菜单（上一级调）：贴着上一级的右边，顶上和上一级那一项对齐；右边放不下就往左展，两边都放不下就贴着右边留在屏幕里
     * （见 {@link #showNested} 里）。这一层没有自己的背板——上一级的背板管整张菜单，鼠标还得能回到上一级的项上去。
     */
    private void showNested(Stage stage, List<Item> list, Actor anchorItem) {
        root = makeRoot(stage, list);
        items.addAll(list);
        Vector2 at = anchorItem.localToStageCoordinates(new Vector2(0f, anchorItem.getHeight()));
        float x = parent.root.getX() + parent.root.getWidth(), y = at.y - root.getHeight();
        if (x + root.getWidth() > stage.getWidth()) {
            // 右边放不下：左边放得下就往左展；两边都放不下（二级菜单比剩下的地方还宽）就贴着右边整个留在屏幕里——
            // 宁可盖住上一级右边的一截（上一级的字在左边的），也不许它伸出屏幕外头去
            float left = parent.root.getX() - root.getWidth();
            x = left >= 0f ? left : Math.max(0f, stage.getWidth() - root.getWidth());
        }
        if (y + root.getHeight() > stage.getHeight()) y = stage.getHeight() - root.getHeight();
        if (y < 0f) y = 0f;
        root.setPosition(x, y);
        stage.addActor(root);          // 加在上一级之后：画在它上头
        open = true;
    }

    /** 透明全屏的背板：点它关整张菜单，Esc 也关。 */
    private Actor makeBackdrop(Stage stage) {
        Actor plate = new Actor();
        plate.setBounds(0, 0, stage.getWidth(), stage.getHeight());
        plate.setTouchable(Touchable.enabled);
        plate.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                close();
                return true;
            }

            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE) {
                    close();
                    return true;
                }
                return false;
            }
        });
        return plate;
    }

    /**
     * 浮层的面板和里头的项。项不超过舞台的 {@link #MAX_HEIGHT_SHARE}：面板就是项那张表；
     * 超过了：项那张表放进滚动面板，面板里装滚动面板（滚轮滚，右边一根滑块）。
     */
    private Table makeRoot(Stage stage, List<Item> list) {
        Skin skin = BsUI.getSkin();
        Table content = makeContent(skin, list);

        Table frame = new Table() {
            @Override
            public void act(float delta) {
                super.act(delta);
                // 下一级等着收：到点了就收
                if (child != null && childHideAt != 0L && TimeUtils.millis() >= childHideAt) {
                    childHideAt = 0L;
                    closeChild();
                }
            }
        };
        frame.setBackground(skin.getDrawable("bs-window-bg"));
        frame.setTouchable(Touchable.enabled); // 让面板自己接收鼠标（留白上也知道鼠标在菜单里）
        frame.addListener(new InputListener() {
            @Override
            public boolean mouseMoved(InputEvent event, float x, float y) {
                hovered = true;
                if (parent != null) parent.childHideAt = 0L;       // 鼠标在二级菜单里：上一级别收它
                takeScrollFocus();
                return false;
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor to) {
                // 只认鼠标悬停的离开（pointer = -1）；按下 / 松开时舞台补发的那个（pointer = 0）不算
                if (pointer >= 0) return;
                hovered = false;
                long soon = TimeUtils.millis() + SUBMENU_GRACE_MS;
                if (child != null && !child.hovered) childHideAt = soon;      // 离开了这一级、也没进二级菜单：二级菜单过一会儿收
                if (parent != null && !parent.hovered) parent.childHideAt = soon;
            }
        });

        // 最高到舞台的七成：扣掉背景自带的留白（面板的总高才是跟七成比的）
        float maxH = stage.getHeight() * MAX_HEIGHT_SHARE - frame.getPadTop() - frame.getPadBottom();
        if (content.getHeight() > maxH && maxH > 0f) {
            ScrollPaneStyle style = scrollStyle(skin);
            scroller = new ScrollPane(content, style);
            scroller.setFlickScroll(false);            // 桌面菜单：滚轮滚，不要拖拽惯性
            scroller.setSmoothScrolling(false);
            scroller.setFadeScrollBars(false);
            scroller.setOverscroll(false, false);
            scroller.setScrollingDisabled(true, false); // 只上下滚
            frame.add(scroller).width(content.getWidth() + barWidth(style)).height(maxH).row();
        } else {
            frame.add(content).row();
        }
        frame.pack();
        return frame;
    }

    /** 项那张表：一道道分隔线、一个个按钮。 */
    private Table makeContent(Skin skin, List<Item> list) {
        BsMenuPopup owner = this;
        Table content = new Table();
        float fontH = skin.getFont("default").getLineHeight();
        Color border = skin.has("bs-border", Color.class) ? skin.get("bs-border", Color.class) : null;
        for (Item item : list) {
            if (item.separator) {
                Table sep = new Table();
                if (border != null) sep.setBackground(BsSkinFactory.drawableOf(border));
                content.add(sep).growX().height(1f).padTop(4).padBottom(4).row();
                continue;
            }
            // 用 bs-menu-item 扁平 style（透明背景 + hover/active 高亮）。独立 actor，事件路径清晰
            TextButton itemBtn = new TextButton(item.text == null ? "" : item.text, skin, "bs-menu-item");
            Label label = itemBtn.getLabel();
            label.setAlignment(itemAlign);
            boolean submenu = item.children != null && !item.children.isEmpty();
            if (submenu) {
                // 箭头在右端：字占满剩下的宽度。按钮本身是个表格，重排它的格子：标签（占满）、箭头
                itemBtn.clearChildren();
                itemBtn.add(label).grow();
                itemBtn.add(new SubmenuArrow(itemBtn)).padLeft(12f);
            }
            itemBtn.setDisabled(item.disabled);
            if (submenu) {
                // 带二级菜单的：悬上去展开，点它不做事
                itemBtn.addListener(new InputListener() {
                    @Override
                    public boolean mouseMoved(InputEvent event, float x, float y) {
                        openChild(item, itemBtn);
                        return false;
                    }

                    @Override
                    public void enter(InputEvent event, float x, float y, int pointer, Actor from) {
                        if (pointer < 0) openChild(item, itemBtn);
                    }
                });
            } else {
                itemBtn.addListener(new InputListener() {
                    @Override
                    public boolean mouseMoved(InputEvent event, float x, float y) {
                        hideChildSoon();            // 挪到别的项上了：展开着的二级菜单过一会儿收
                        return false;
                    }
                });
                itemBtn.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        if (item.disabled) return;
                        log.info("BsMenuPopup item clicked, {}", item.text);
                        try {
                            if (item.action != null) item.action.run();
                        } catch (Throwable t) {
                            log.warn("BsMenuPopup item action error", t);
                        }
                        owner.closeAll();
                    }
                });
            }
            content.add(itemBtn).left().growX().pad(2).minWidth(minItemWidth).height(fontH + 10).row();
        }
        content.pack();
        return content;
    }

    /**
     * 滚动面板的样式：拿皮肤里那份，右边换上自己画的轨道和滑块（皮肤那份有的只有轨道、画不出滑块——滚得动可是看不见）。
     * 颜色取皮肤的颜色桶：轨道用边线色淡淡的，滑块用次要文字色淡淡的。
     */
    private static ScrollPaneStyle scrollStyle(Skin skin) {
        ScrollPaneStyle style = new ScrollPaneStyle(skin.get(ScrollPaneStyle.class));
        Color border = skin.has("bs-border", Color.class) ? skin.get("bs-border", Color.class) : new Color(0x808090ff);
        Color muted = skin.has("bs-text-muted", Color.class) ? skin.get("bs-text-muted", Color.class) : new Color(0x808088ff);
        style.vScroll = new SolidBar(BsSkinFactory.drawableOf(new Color(border.r, border.g, border.b, 0.25f)), BAR_WIDTH, 0f);
        style.vScrollKnob = new SolidBar(BsSkinFactory.drawableOf(new Color(muted.r, muted.g, muted.b, 0.6f)), BAR_WIDTH, BAR_MIN_KNOB);
        // 不要皮肤那份底板（2026-12-15，0.4.15）：外层的面板已经有底了，滚动面板再画一层就是里外两道框；
        // 那块底板四边还各带 10 像素留白，把放项的地方又吃掉一圈——最宽的那一项（带快捷键的那种）右边被滑块压住
        // （gdx-md 文件树的右键菜单，150% 下要滚的时候看出来的）
        style.background = null;
        return style;
    }

    /** 滑块那一道多宽（样式里的轨道、滑块说了算；都没有是 0）。 */
    private static float barWidth(ScrollPaneStyle style) {
        float w = Math.max(style.vScroll != null ? style.vScroll.getMinWidth() : 0f,
                style.vScrollKnob != null ? style.vScrollKnob.getMinWidth() : 0f);
        return w > 0f ? w + 6f : 0f;
    }

    /** 一块纯色，最小尺寸由这儿定（滚动条多粗、滑块最短多长）：底下的图是皮肤给的纯色小块。 */
    private static final class SolidBar extends TextureRegionDrawable {
        private final float minWidth, minHeight;

        SolidBar(Drawable solid, float minWidth, float minHeight) {
            super(((TextureRegionDrawable) solid).getRegion());
            this.minWidth = minWidth;
            this.minHeight = minHeight;
        }

        @Override
        public float getMinWidth() {
            return minWidth;
        }

        @Override
        public float getMinHeight() {
            return minHeight;
        }
    }

    /** 鼠标在菜单里：滚动焦点拿过来（这版 libGDX 的滚轮事件只发给有滚动焦点的那个），不然滚的是菜单底下的东西。 */
    private void takeScrollFocus() {
        if (scroller == null) return;
        Stage stage = scroller.getStage();
        if (stage == null || stage.getScrollFocus() == scroller) return;
        scrollFocusBefore = stage.getScrollFocus();
        stage.setScrollFocus(scroller);
    }

    /** 滚动焦点还在自己身上就还回去（焦点原来在谁身上还在谁身上，比如菜单底下那一栏）。 */
    private void giveScrollFocusBack() {
        if (scroller == null) return;
        Stage stage = scroller.getStage();
        if (stage != null && stage.getScrollFocus() == scroller) {
            Actor before = scrollFocusBefore;
            stage.setScrollFocus(before != null && before.getStage() == stage ? before : null);
        }
        scrollFocusBefore = null;
    }

    // ===================== 二级菜单的开和收 =====================

    /** 鼠标悬在 {@code item}（带二级菜单的项）上：展开它的二级菜单（已经展开着就不动）。 */
    private void openChild(Item item, TextButton itemBtn) {
        Stage stage = itemBtn.getStage();
        if (stage == null) return;
        List<Item> list = clean(item.children);
        if (child != null && child.items.equals(list)) {
            childHideAt = 0L;
            return;
        }
        closeChild();
        if (list.isEmpty()) return;
        BsMenuPopup next = new BsMenuPopup(BsUI.getSkin());
        next.parent = this;
        next.itemAlign = itemAlign;
        next.minItemWidth = minItemWidth;
        child = next;
        next.showNested(stage, list, itemBtn);
    }

    private void hideChildSoon() {
        if (child != null) childHideAt = TimeUtils.millis() + SUBMENU_GRACE_MS;
    }

    private void closeChild() {
        childHideAt = 0L;
        if (child == null) return;
        BsMenuPopup was = child;
        child = null;
        was.removeNested();
    }

    /** 这一层是二级菜单、被上一级收掉了：它自己的下一级也收，面板摘掉。 */
    private void removeNested() {
        closeChild();
        giveScrollFocusBack();
        if (root != null) {
            root.remove();
            root = null;
        }
        scroller = null;
        items.clear();
        open = false;
        hovered = false;
    }

    /** 关整张菜单（从最外面那一层关）：点了一项的时候调，二级、三级都跟着收。 */
    private void closeAll() {
        if (parent != null) {
            parent.closeAll();
        } else {
            close();
        }
    }

    // ===================== 关 =====================

    /**
     * 兼容 scene2d Actor.remove() API，跟 {@link #close()} 一样。
     * 业务方拿到 BsMenuPopup 后可以直接 activeMenu.remove() 关闭。
     */
    public boolean remove() {
        close();
        return true;
    }

    /** 关掉这张菜单（二级、三级跟着收）。拿的是二级菜单的那一个调它，关的也是整张。 */
    public void close() {
        if (parent != null) {
            parent.close();
            return;
        }
        if (!open) return;
        closeChild();
        giveScrollFocusBack();
        if (backdrop != null) {
            backdrop.remove();
            backdrop = null;
        }
        if (root != null) {
            root.remove();
            root = null;
        }
        scroller = null;
        open = false;
        hovered = false;
        items.clear();
        Runnable done = onClose;
        onClose = null;
        if (done != null) {
            try {
                done.run();
            } catch (Throwable t) {
                log.warn("BsMenuPopup onClose error", t);
            }
        }
    }

    public boolean isOpen() {
        return open;
    }

    // ===================== 小工具 =====================

    private static List<Item> convert(List<String> labels, List<Runnable> actions) {
        List<Item> out = new ArrayList<>();
        if (labels == null) return out;
        for (int i = 0; i < labels.size(); i++) {
            out.add(Item.of(labels.get(i), actions != null && i < actions.size() ? actions.get(i) : null));
        }
        return out;
    }

    /** 不要空的；开头、结尾、连着的分隔线只留一道（分隔线两头都得有项才好看）。 */
    private static List<Item> clean(List<Item> menuItems) {
        List<Item> out = new ArrayList<>();
        if (menuItems == null) return out;
        for (Item item : menuItems) {
            if (item == null) continue;
            if (item.separator) {
                if (out.isEmpty() || out.get(out.size() - 1).separator) continue;
                out.add(item);
            } else {
                out.add(item);
            }
        }
        while (!out.isEmpty() && out.get(out.size() - 1).separator) out.remove(out.size() - 1);
        return out;
    }

    /** 朝右的小三角（二级菜单的箭头）：白色的图，画的时候染成这一项的字色。 */
    private static final class SubmenuArrow extends Widget {
        private static Texture arrow;
        private static int arrowSide;

        private final TextButton owner;

        SubmenuArrow(TextButton owner) {
            this.owner = owner;
        }

        private float side() {
            BitmapFont font = owner.getLabel().getStyle().font;
            return Math.max(4f, font.getLineHeight() * 0.34f);
        }

        @Override
        public float getPrefWidth() {
            return side();
        }

        @Override
        public float getPrefHeight() {
            return side();
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            Color color = owner.getLabel().getStyle().fontColor;      // 文本按钮画之前按状态设好的字色（悬停、灰的各是各的）
            if (color == null) color = Color.WHITE;
            float side = side();
            batch.setColor(color.r, color.g, color.b, color.a * parentAlpha * getColor().a);
            batch.draw(texture(Math.round(side)), getX(), getY(), side, side);
        }

        /** 一张三角形的图：左边一整条、往右收成一个点（顶点在右边的正中）。每个像素取四个点看在不在里头，边缘不至于毛糙。 */
        private static TextureRegion texture(int side) {
            int s = Math.max(4, side);
            if (arrow == null || arrowSide != s) {
                Pixmap pixmap = new Pixmap(s, s, Pixmap.Format.RGBA8888);
                pixmap.setBlending(Pixmap.Blending.None);
                for (int y = 0; y < s; y++) {
                    for (int x = 0; x < s; x++) {
                        int covered = 0;
                        for (int sy = 0; sy < 2; sy++) {
                            for (int sx = 0; sx < 2; sx++) {
                                float px = (x + 0.25f + sx * 0.5f) / s, py = (y + 0.25f + sy * 0.5f) / s;
                                if (Math.abs(py - 0.5f) <= 0.5f * (1f - px)) covered++;
                            }
                        }
                        if (covered > 0) pixmap.drawPixel(x, y, Math.round(covered * 255f / 4f) << 24 | 0xffffff);
                    }
                }
                if (arrow != null) arrow.dispose();
                arrow = new Texture(pixmap);
                arrowSide = s;
                pixmap.dispose();
            }
            return new TextureRegion(arrow);
        }
    }
}
