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

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Scaling;

/**
 * 媒体卡片：启动器 / 应用网格里那种"封面 + 标题 + 副标题 + 操作"的卡片。0.4.5 新增；{@link BsCard} 一行没动。
 * （0.4.6：没有封面时的占位——底色改成主色的柔和色、字居中。）
 *
 * <p>和 {@link BsCard}（封面在上、文字在下的那种排法）比，差在四件事上：</p>
 * <ul>
 *   <li><b>封面裁满不变形</b>：{@link #cover(Texture)} 按封面框的宽高比放大到盖满、裁掉多出来的那圈（居中裁）；
 *   没给封面就是一块占位——柔和底色 + 一个大字（{@link #placeholder}）。</li>
 *   <li><b>封面高度跟着卡片的实际宽度走</b>（{@link #coverRatio}，高 / 宽）：网格列宽、窗口大小变了都自动重算。
 *   父容器想知道"这么宽的时候多高"，问 {@link #prefHeightFor}。</li>
 *   <li><b>标题、副标题都是单行</b>，放不下就省略号。</li>
 *   <li><b>{@link #scale}</b>：留白、按钮最矮高度、按钮里的留白都乘这个数。高 DPI 屏上界面整体放大（150% / 200%）的时候用，
 *   不用在控件外面一格一格地改 Cell。缺省 1，就是 100% 桌面的样子。</li>
 * </ul>
 *
 * <p>操作行：{@link #actionButton} 是主操作，占满一行剩下的宽度；{@link #moreButton} 在它右边（"…"，点开菜单用）。
 * 两个都至少 {@link #MIN_BUTTON_HEIGHT} × scale 高（手指按得上）。</p>
 *
 * <p>卡片自己不处理点击：它是可触摸的，封面、文字这些地方点到的是卡片本身，在上面挂监听器就行
 * （点一下、长按、悬停描边都由使用方定）。按钮各管各的。</p>
 *
 * <p>用法：</p>
 * <pre>{@code
 * BsMediaCard card = new BsMediaCard(skin).scale(1.5f)
 *         .cover(coverTexture)            // 或者 .placeholder("仙")
 *         .coverRatio(0.62f)
 *         .title("仙剑奇侠传")
 *         .subtitle("Softstar · 1.0 · 1.2 MB")
 *         .actionButton("启动", () -> launch())
 *         .moreButton(() -> showMenu());
 * grid.add(card).width(cardWidth).height(card.prefHeightFor(cardWidth));
 * }</pre>
 *
 * @author authorZhao
 * @since 0.4.5
 */
public class BsMediaCard extends Table {

    /** 封面高 / 宽的缺省值（接近 5:3）。 */
    public static final float DEFAULT_COVER_RATIO = 0.6f;
    /** 按钮最矮高度（100% 下）：手指按得上。 */
    public static final float MIN_BUTTON_HEIGHT = 44f;

    /** 本卡片的按钮固定用 bs-ui 的 MD 档：它自己的留白（上 / 下、左 / 右，100% 下的像素），同 {@link BsButton}。 */
    private static final float BUTTON_PAD_V = 7f;
    private static final float BUTTON_PAD_H = 14f;

    private final Skin skin;

    // ---- 封面 ----
    private Texture coverTexture;
    private Drawable coverDrawable;
    private float coverRatio = DEFAULT_COVER_RATIO;
    private final Table coverBox;
    private final Image coverImage;
    private final Label placeholderLabel;
    private final Cell<?> coverCell;
    /** 已经设到格子上的封面高度（卡片宽度没变就不重复设，省得每一帧都重排） */
    private float appliedCoverHeight = -1f;
    /** 上一次裁封面时封面框的尺寸：没变就不用重裁 */
    private float croppedW = -1f, croppedH = -1f;

    // ---- 文字 / 操作行 ----
    private final Table textTable;
    private Label titleLabel;
    private Label subtitleLabel;
    private final Table footer;
    private BsButton action;
    private BsButton more;
    private float scale = 1f;

    public BsMediaCard(Skin skin) {
        this.skin = skin;
        setBackground(skin.getDrawable("bs-window-bg"));
        // 可触摸：封面、标题这些地方点到的是卡片本身，使用方在卡片上挂监听器就行
        setTouchable(Touchable.enabled);

        coverBox = new Table();
        coverBox.setClip(true);
        // 占位的底色：主色的柔和色（有封面的时候被封面盖住，看不见）
        coverBox.setBackground(BsSkinFactory.drawableOf(BsPalette.PRIMARY.getSoftBg()));
        coverImage = new Image();
        coverImage.setScaling(Scaling.stretch);       // 可画的那块已经按封面框的比例裁好了，铺满就是对的
        coverImage.setVisible(false);
        placeholderLabel = new Label("", placeholderStyle());
        placeholderLabel.setAlignment(Align.center);   // 占位字在封面框的正中
        coverBox.add(new Stack(coverImage, placeholderLabel)).grow();

        coverCell = add(coverBox).growX().height(1f);
        row();
        textTable = new Table();
        add(textTable).growX().row();
        footer = new Table();
        add(footer).growX().row();
        applyScale();
    }

    // ========================= builder =========================

    /** 整体放大的倍数（留白、按钮最矮高度、按钮里的留白都乘它）。缺省 1。 */
    public BsMediaCard scale(float s) {
        this.scale = s <= 0f ? 1f : s;
        applyScale();
        return this;
    }

    /** 封面高 / 宽的比。缺省 {@link #DEFAULT_COVER_RATIO}。 */
    public BsMediaCard coverRatio(float hOverW) {
        this.coverRatio = hOverW <= 0f ? DEFAULT_COVER_RATIO : hOverW;
        appliedCoverHeight = -1f;
        invalidate();
        return this;
    }

    /** 封面（一张纹理）：按封面框的比例居中裁满。纹理归使用方管（放掉之前先别再让这张卡片画它）。 */
    public BsMediaCard cover(Texture texture) {
        this.coverTexture = texture;
        this.coverDrawable = null;
        croppedW = -1f;
        invalidate();
        return this;
    }

    /** 封面（任意可画的）：没法裁，直接铺满封面框（比例不对会变形，能用 {@link #cover(Texture)} 就用那个）。 */
    public BsMediaCard cover(Drawable drawable) {
        this.coverTexture = null;
        this.coverDrawable = drawable;
        croppedW = -1f;
        invalidate();
        return this;
    }

    /** 没有封面时的占位字（名字的头一个字之类）；传 null = 不要占位字。 */
    public BsMediaCard placeholder(String text) {
        placeholderLabel.setText(text == null ? "" : text);
        invalidate();
        return this;
    }

    /** 标题（单行，放不下省略号）。传 null = 不显示标题。 */
    public BsMediaCard title(String text) {
        if (text == null) {
            titleLabel = null;
        } else if (titleLabel == null) {
            titleLabel = singleLine(text, "font-lg", BsTheme.tp());
        } else {
            titleLabel.setText(text);
        }
        rebuildText();
        return this;
    }

    /** 副标题（单行，放不下省略号）。传 null = 不显示副标题。 */
    public BsMediaCard subtitle(String text) {
        if (text == null) {
            subtitleLabel = null;
        } else if (subtitleLabel == null) {
            subtitleLabel = singleLine(text, "font-sm", BsTheme.tm());
        } else {
            subtitleLabel.setText(text);
        }
        rebuildText();
        return this;
    }

    /** 主操作：占满操作行剩下的宽度。再调一次是换按钮（不是再加一个）。传 null = 不要了。 */
    public BsMediaCard actionButton(String text, Runnable onClick) {
        action = text == null ? null : button(text, BsButton.Variant.PRIMARY, BsButton.Style.SOLID, onClick);
        rebuildFooter();
        return this;
    }

    /** 主操作右边的小按钮（"…"，点开菜单用）。再调一次是换按钮；传 null = 不要了。 */
    public BsMediaCard moreButton(Runnable onClick) {
        more = onClick == null ? null : button("…", BsButton.Variant.SECONDARY, BsButton.Style.OUTLINE, onClick);
        rebuildFooter();
        return this;
    }

    // ========================= 量尺寸 =========================

    /**
     * 卡片这么宽的时候多高：封面（按比例）+ 文字 + 操作行 + 四周留白。
     * 网格给卡片定高度用这个，别用 {@link #getPrefHeight()}——封面高度是按<b>实际</b>宽度算的，没排过版之前它不知道。
     */
    public float prefHeightFor(float width) {
        float inner = Math.max(1f, width - getPadLeft() - getPadRight());
        return getPadTop() + inner * coverRatio + textTable.getPrefHeight()
            + (footer.hasChildren() ? footer.getPrefHeight() : 0f) + getPadBottom();
    }

    @Override
    public void layout() {
        // 封面高度按卡片现在的宽度定。变了才动格子（动格子会让表格重排），所以不会每一帧都排
        float inner = Math.max(1f, getWidth() - getPadLeft() - getPadRight());
        float coverHeight = inner * coverRatio;
        if (Math.abs(coverHeight - appliedCoverHeight) > 0.01f) {
            appliedCoverHeight = coverHeight;
            coverCell.height(coverHeight);
        }
        super.layout();
        updateCover();
    }

    @Override
    public float getPrefWidth() {
        // 封面不挑宽度：多窄都能排（高度跟着变）。文字和按钮照它们自己要的
        float widest = Math.max(textTable.getPrefWidth(), footer.getPrefWidth());
        return getPadLeft() + getPadRight() + widest;
    }

    // ========================= 给使用方细调的 =========================

    public Skin skin() {
        return skin;
    }

    public float scale() {
        return scale;
    }

    /** 封面那块（含占位）；要往上面叠东西就在这儿加。 */
    public Table coverBox() {
        return coverBox;
    }

    /** 占位的那块底色（没有封面时显示）；换颜色、换字都在这儿。 */
    public Label placeholderLabel() {
        return placeholderLabel;
    }

    /** 标题（没设就是 null）。 */
    public Label titleLabel() {
        return titleLabel;
    }

    /** 副标题（没设就是 null）。 */
    public Label subtitleLabel() {
        return subtitleLabel;
    }

    /** 操作行的表格（按钮都在里面）。 */
    public Table footer() {
        return footer;
    }

    /** 主操作按钮（没设就是 null）。 */
    public BsButton actionButton() {
        return action;
    }

    /** "…"按钮（没设就是 null）。 */
    public BsButton moreButton() {
        return more;
    }

    // ========================= 内部 =========================

    private float s(float designPx) {
        return designPx * scale;
    }

    /** 留白、按钮最矮高度、按钮里的留白按现在的倍数量一遍。 */
    private void applyScale() {
        pad(s(10f), s(10f), s(10f), s(10f));
        textTable.pad(s(10f), s(2f), 0f, s(2f));
        footer.pad(s(10f), 0f, 0f, 0f);
        fitButton(action);
        fitButton(more);
        float h = s(MIN_BUTTON_HEIGHT);
        for (Cell<?> cell : footer.getCells()) {
            if (cell.getActor() != null) cell.height(h);
        }
        invalidateHierarchy();
    }

    private void fitButton(BsButton button) {
        if (button == null) return;
        button.pad(s(BUTTON_PAD_V), s(BUTTON_PAD_H), s(BUTTON_PAD_V), s(BUTTON_PAD_H));
    }

    private BsButton button(String text, BsButton.Variant variant, BsButton.Style style, Runnable onClick) {
        BsButton button = new BsButton(text, skin, variant, style, BsButton.Size.MD);
        button.pad(s(BUTTON_PAD_V), s(BUTTON_PAD_H), s(BUTTON_PAD_V), s(BUTTON_PAD_H));
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (onClick != null) onClick.run();
            }
        });
        return button;
    }

    private void rebuildText() {
        textTable.clearChildren();
        textTable.left();
        if (titleLabel != null) textTable.add(titleLabel).growX().left().row();
        if (subtitleLabel != null) {
            textTable.add(subtitleLabel).growX().left().padTop(s(titleLabel != null ? 4f : 0f)).row();
        }
        invalidateHierarchy();
    }

    private void rebuildFooter() {
        footer.clearChildren();
        footer.left();
        if (action == null && more == null) {
            invalidateHierarchy();
            return;
        }
        float h = s(MIN_BUTTON_HEIGHT);
        if (action != null) {
            footer.add(action).height(h).growX();
            if (more != null) footer.add(more).height(h).padLeft(s(6f));
        } else {
            footer.add(more).height(h).growX();
        }
        invalidateHierarchy();
    }

    private Label.LabelStyle placeholderStyle() {
        Label.LabelStyle style = new Label.LabelStyle();
        style.font = skin.getFont("font-xl");
        style.fontColor = BsPalette.PRIMARY.getMain();
        return style;
    }

    private Label singleLine(String text, String fontKey, Color color) {
        Label.LabelStyle style = new Label.LabelStyle();
        style.font = skin.getFont(fontKey);
        style.fontColor = color;
        Label label = new Label(text, style);
        label.setWrap(true);
        label.setEllipsis(true);        // 单行：放不下省略号（libGDX 的 Label 要开着自动换行省略号才生效）
        return label;
    }

    /** 按封面框的实际尺寸重裁封面 / 摆占位。封面框没变就什么都不做。 */
    private void updateCover() {
        boolean hasCover = coverTexture != null || coverDrawable != null;
        coverImage.setVisible(hasCover);
        placeholderLabel.setVisible(!hasCover);
        if (!hasCover) return;
        float w = coverBox.getWidth();
        float h = coverBox.getHeight();
        if (w < 1f || h < 1f) return;
        if (coverTexture != null) {
            if (w == croppedW && h == croppedH) return;
            // 放大到盖满封面框，裁掉多出来的那圈（居中）
            float tw = coverTexture.getWidth();
            float th = coverTexture.getHeight();
            float k = Math.max(w / tw, h / th);
            float sw = w / k, sh = h / k;
            float sx = (tw - sw) / 2f, sy = (th - sh) / 2f;
            coverImage.setDrawable(new TextureRegionDrawable(new TextureRegion(coverTexture, sx, sy, sw, sh)));
            croppedW = w;
            croppedH = h;
        } else if (coverImage.getDrawable() != coverDrawable) {
            coverImage.setDrawable(coverDrawable);
        }
    }
}
