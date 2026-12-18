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
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Pixmap.Blending;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.List.ListStyle;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.SplitPane.SplitPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Window.WindowStyle;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox.CheckBoxStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Slider.SliderStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Button.ButtonStyle;
import com.badlogic.gdx.utils.ObjectMap;
import lombok.extern.slf4j.Slf4j;

/**
 * Bootstrap 5 风格 Skin 构造器（V2：无状态）。
 *
 * <p>核心入口：</p>
 * <ul>
 *   <li>{@link #create(BitmapFont, BsTheme)}：从零生成全套 Skin（含主题色 + drawable + style）</li>
 *   <li>{@link #augmentWithBsStyles(Skin, BsTheme)}：在已有 Skin（可能是用户从 json 加载的）上叠加 bs-* 资源</li>
 * </ul>
 *
 * <p><b>V2 改动</b>：</p>
 * <ul>
 *   <li>删除 registeredBsKeys / forceRebuild / rebuildDrawables / disposeDrawable / disposeAll</li>
 *   <li>主题切换不再走"在原 skin 上重建"，而是整体 new Skin（在 Game 层 applyTheme）</li>
 *   <li>颜色全部从 skin 的 Color 桶取（augmentWithBsStyles 第一步是 applyColorsToSkin）</li>
 * </ul>
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public final class BsSkinFactory {

    /** 尺寸档位（与 json 的 font-{size}.fnt 一一对应，6 档）。md 字号与 default 相同，但 key 仍要注册全。 */
    private static final String[] SIZE_SUFFIXES = {"xs", "sm", "md", "lg", "xl", "xxl"};

    private BsSkinFactory() {}

    /** 创建默认 Skin（Light 主题，default 字体）。 */
    public static Skin create() {
        return create(new BitmapFont(), BsLightTheme.INSTANCE);
    }

    /** 创建默认 Skin（指定字体，Light 主题）。 */
    public static Skin create(BitmapFont font) {
        return create(font, BsLightTheme.INSTANCE);
    }

    /** 创建 Skin（指定字体 + 主题）。 */
    public static Skin create(BitmapFont font, BsTheme theme) {
        Skin skin = new Skin();
        skin.add("default", font, BitmapFont.class);
        skin.add("font", font, BitmapFont.class);
        augmentWithBsStyles(skin, theme);
        return skin;
    }

    /**
     * 在已有 Skin 上叠加 Bs 风格资源与样式。
     * <p>调用顺序：</p>
     * <ol>
     *   <li>{@link BsTheme#applyColorsToSkin(Skin)}：把主题色注册到 skin.Color 桶</li>
     *   <li>注册 1×1 white Drawable</li>
     *   <li>注册通用圆角 NinePatch（用 skin 的 bs-X 色生成）</li>
     *   <li>注册 6 色 × {up/hover/active/disabled/outline-*} NinePatch</li>
     *   <li>注册 {@code bs-btn-{color}} / {@code bs-btn-outline-{color}} TextButtonStyle</li>
     *   <li>注册 default LabelStyle/TextFieldStyle/CheckBoxStyle/SliderStyle 等</li>
     * </ol>
     * <p>已存在的 key 不覆盖（用户提供的 Skin 若已注册同名资源，以用户的为准）。</p>
     */
    public static void augmentWithBsStyles(Skin skin, BsTheme theme) {
        Skin outer = building;
        building = skin;                 // 这会儿给这份皮肤建的小纹理都记到它名下（见 SKIN_TEXTURES）
        try {
            augmentInto(skin, theme);
        } finally {
            building = outer;
        }
    }

    /** {@link #augmentWithBsStyles} 的正文（外面那一层只管记"这会儿在给哪份皮肤建纹理"）。 */
    private static void augmentInto(Skin skin, BsTheme theme) {
        // ===== Step 1: 把主题色注册到 skin Color 桶 =====
        theme.applyColorsToSkin(skin);

        BitmapFont font;
        try {
            font = skin.has("lxgw", BitmapFont.class) ? skin.getFont("lxgw")
                    : skin.has("font", BitmapFont.class) ? skin.getFont("font")
                      : skin.has("default", BitmapFont.class) ? skin.getFont("default")
                        : skin.has("default-font", BitmapFont.class) ? skin.getFont("default-font")
                        : new BitmapFont();
        } catch (Throwable t) {
            font = new BitmapFont();
        }
        if (!skin.has("default", BitmapFont.class)) {
            skin.add("default", font, BitmapFont.class);
        }
        if (!skin.has("font", BitmapFont.class)) {
            skin.add("font", font, BitmapFont.class);
        }

        // ===== Step 1.5: 确保 font-sm / font-md / font-lg / font-xl 四档可用 =====
        // 优先复用 skin 已加载的（json 提供的 font-{size}.fnt）；
        // 没有则降级为 default font（字号不准但不报错）。
        // 决策：不在 core 强制 FreeType 依赖，正常路径走 json 加载 .fnt。
        for (String size : SIZE_SUFFIXES) {
            ensureSizeFont(skin, "font-" + size, font);
        }

        // ===== Step 2: 注册 white Drawable（用作 newDrawable 基础） =====
        // 保留 NinePatchDrawable 类型（导出/派生路径依赖），但纹理从 2×2 改成 4×4：
        // 原 2×2 + 切边1,1,1,1 时 middleWidth = 2-1-1 = 0，NinePatch 中段为空，draw 大尺寸只画四角。
        // 改 4×4 后 middleWidth = 4-1-1 = 2 > 0，中段正常拉伸填满，任意尺寸都正确。
        // 注：业务代码纯色背景应优先用 BsSkinFactory.drawableOf(color)（全局缓存、零 GC），
        //    newDrawable("white", color) 仅留给 BsSkinFactory 内部派生具名 drawable（bs-split-handle 等）。
        if (!skin.has("white", com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
            Pixmap whitePix = new Pixmap(4, 4, Pixmap.Format.RGBA8888);
            whitePix.setColor(Color.WHITE);
            whitePix.fill();
            Texture whiteTex = new Texture(whitePix);
            adopt(whiteTex);
            whitePix.dispose();
            skin.add("white", new NinePatchDrawable(new NinePatch(new TextureRegion(whiteTex), 1, 1, 1, 1)),
                    com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
        }

        // ===== Step 3: 从 skin Color 桶取主题色 =====
        // 直接用 skin.get(...) 而不是 BsTheme.tp()，避免循环依赖：
        // registerDefaultSkin 内部调 augmentWithBsStyles 时 BsUI.getSkin() 还没设
        Color tp = skin.get("bs-text-primary", Color.class);
        Color ts = skin.get("bs-text-secondary", Color.class);
        Color tm = skin.get("bs-text-muted", Color.class);
        Color td = skin.get("bs-text-disabled", Color.class);
        Color bb = skin.get("bs-bg-body", Color.class);
        Color bs = skin.get("bs-bg-surface", Color.class);
        Color be = skin.get("bs-bg-elevated", Color.class);
        Color bh = skin.get("bs-bg-hover", Color.class);
        Color bgH = skin.get("bs-bg-header", Color.class);
        Color bd = skin.get("bs-border", Color.class);
        Color bds = skin.get("bs-border-strong", Color.class);
        Color ov = skin.get("bs-overlay", Color.class);
        Color primary = skin.get("bs-primary", Color.class);
        Color focusRing = skin.get("bs-focus-ring", Color.class);
        Color cursor = skin.get("bs-cursor", Color.class);
        Color linkColor = skin.get("bs-link", Color.class);
        Color linkHover = skin.get("bs-link-hover", Color.class);

        // ===== Step 4: 通用圆角资源（带 bs- 前缀） =====
        putIfAbsent(skin, "bs-window-bg", roundRect(bs, bd, 10, 1));
        putIfAbsent(skin, "bs-text-field-bg", roundRect(be, bd, 6, 1));
        putIfAbsent(skin, "bs-text-field-focus", roundRect(be, focusRing, 6, 1));
        putIfAbsent(skin, "bs-text-field-selection", roundRect(primary, primary, 4, 0));
        putIfAbsent(skin, "bs-text-field-cursor", vLineDrawable(cursor));
        putIfAbsent(skin, "bs-list-bg", roundRect(be, bds, 6, 1));
        putIfAbsent(skin, "bs-list-selection", roundRect(primary, primary, 6, 0));
        putIfAbsent(skin, "bs-scrollpane-h-bar", roundRect(bds, bds, 3, 1));
        putIfAbsent(skin, "bs-scrollpane-v-bar", roundRect(bds, bds, 3, 1));
        putIfAbsent(skin, "bs-tooltip-bg", roundRect(new Color(0,0,0,1f), new Color(0,0,0,1f), 6, 1));
        putIfAbsent(skin, "bs-menu-bar-bg", roundRect(bgH, bds, 4, 1));
        putIfAbsent(skin, "bs-slider-bg", roundRect(bds, bds, 4, 0));
        putIfAbsent(skin, "bs-slider-knob", roundRect(primary, primary, 8, 0));
        // 白色圆点：供 BsCircularProgress 等按 batch.setColor 染色（统一生成，随 skin 可导出/换主题）
        putIfAbsent(skin, "bs-circle", circleDrawable(16));
        // progress-track：用 secondary softBg（暂用 secondary 主色计算，6 色循环里会重新算）
        Color secMain = skin.get("bs-secondary", Color.class);
        Color secSoft = new Color(
                secMain.r + (1 - secMain.r) * 0.88f,
                secMain.g + (1 - secMain.g) * 0.88f,
                secMain.b + (1 - secMain.b) * 0.88f, 1f);
        putIfAbsent(skin, "bs-progress-track", roundRect(secSoft, secSoft, 6, 0));

        // 箭头
        putIfAbsent(skin, "bs-arrow-left", arrowDrawable(primary, false));
        putIfAbsent(skin, "bs-arrow-right", arrowDrawable(primary, true));
        putIfAbsent(skin, "bs-arrow-left-disabled", arrowDrawable(td, false));
        putIfAbsent(skin, "bs-arrow-right-disabled", arrowDrawable(td, true));
        // 上下箭头：TimePicker 步进按钮等用（不依赖字体字符，主题主色，多主题对比稳定）
        putIfAbsent(skin, "bs-arrow-up", arrowVerticalDrawable(primary, true));
        putIfAbsent(skin, "bs-arrow-down", arrowVerticalDrawable(primary, false));
        putIfAbsent(skin, "bs-arrow-up-disabled", arrowVerticalDrawable(td, true));
        putIfAbsent(skin, "bs-arrow-down-disabled", arrowVerticalDrawable(td, false));

        // 勾选框、单选框：六种状态的图标（画法在下面"勾选框 / 单选框的图标"那一段）。皮肤包（json + 图集）里带来的
        // bs-check-off / on、bs-radio-off / on 照旧留着用；悬停、禁用这四张图集里没有，这儿补上
        ToggleColors toggle = toggleColors(skin);
        for (ToggleState state : ToggleState.values()) {
            putIfAbsent(skin, "bs-check-" + state.key(), checkboxDrawable(state, toggle));
            putIfAbsent(skin, "bs-radio-" + state.key(), radioDrawable(state, toggle));
        }

        // ===== Step 5: 6 色基础 NinePatch + 派生色 =====
        // 直接从 skin Color 桶取色，调 BsTheme 派生算法（lighten/darken）
        for (BsPalette p : BsPalette.values()) {
            String name = p.key;
            Color main = skin.get("bs-" + name, Color.class);
            Color hover = BsTheme.lighten(main, 0.07f);
            Color active = BsTheme.darken(main, 0.07f);
            // softBg：主色 + 白色 9:1 混合
            float factor = 0.88f;
            Color softBg = new Color(
                    main.r + (1 - main.r) * factor,
                    main.g + (1 - main.g) * factor,
                    main.b + (1 - main.b) * factor, 1f);
            putIfAbsent(skin, "bs-" + name + "-up", roundRect(main, main, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-hover", roundRect(hover, hover, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-active", roundRect(active, active, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-disabled", roundRect(td, td, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-outline-up", outlineRoundRect(main, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-outline-hover", roundRect(main, main, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-outline-active", roundRect(active, active, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-checked", roundRect(active, active, 8, 1));
            putIfAbsent(skin, "bs-" + name + "-soft-bg", roundRect(softBg, softBg, 6, 0));
        }

        // ButtonGroup inactive 底色（没选中的那一项）：次要色往浅处调 88%。
        // 浅色主题往纯白里调（一直是这么做的，不变）；深色主题再往白里调就是一块亮色，和整体不搭——改成往主题的浮起面底色里调
        Color secondaryMain = skin.get("bs-secondary", Color.class);
        Color softTarget = skin.has("bs-bg-elevated", Color.class)
                ? skin.get("bs-bg-elevated", Color.class) : new Color(1f, 1f, 1f, 1f);
        if (softTarget.r + softTarget.g + softTarget.b > 2.4f) {
            softTarget = new Color(1f, 1f, 1f, 1f);
        }
        Color secondarySoftBg = new Color(
                secondaryMain.r + (softTarget.r - secondaryMain.r) * 0.88f,
                secondaryMain.g + (softTarget.g - secondaryMain.g) * 0.88f,
                secondaryMain.b + (softTarget.b - secondaryMain.b) * 0.88f, 1f);
        putIfAbsent(skin, "bs-btn-group-inactive", roundRect(secondarySoftBg, secondarySoftBg, 6, 0));

        Color darkText = tp;

        // ===== Step 6: TextButtonStyle（bs-btn-X / bs-btn-outline-X） =====
        for (BsPalette p : BsPalette.values()) {
            String name = p.key;
            String solidKey = "bs-btn-" + name;
            String outlineKey = "bs-btn-outline-" + name;
            if (!skin.has(solidKey, TextButtonStyle.class)) {
                TextButtonStyle solid = new TextButtonStyle(
                        skin.getDrawable("bs-" + name + "-up"),
                        skin.getDrawable("bs-" + name + "-active"),    // down（按下）= active
                        skin.getDrawable("bs-" + name + "-active"),    // checked
                        font);
                solid.over = skin.getDrawable("bs-" + name + "-hover"); // over（悬停）= hover ★关键：原构造未设 over
                solid.disabled = skin.getDrawable("bs-" + name + "-disabled");
                solid.fontColor = textColorFor(p, true, skin);
                solid.disabledFontColor = td;
                putStyle(skin, solidKey, solid);
            }
            if (!skin.has(outlineKey, TextButtonStyle.class)) {
                TextButtonStyle outline = new TextButtonStyle(
                        skin.getDrawable("bs-" + name + "-outline-up"),      // up：透明描边
                        skin.getDrawable("bs-" + name + "-outline-active"),  // down（按下）= active 填充
                        skin.getDrawable("bs-" + name + "-outline-active"),  // checked
                        font);
                outline.over = skin.getDrawable("bs-" + name + "-outline-hover"); // over（悬停）= 主色填充 ★关键
                outline.disabled = skin.getDrawable("bs-" + name + "-disabled");
                outline.fontColor = textColorFor(p, false, skin);       // up：主色文字
                outline.overFontColor = textColorFor(p, true, skin);    // 悬停填充：对比文字
                outline.downFontColor = textColorFor(p, true, skin);    // 按下填充：对比文字
                outline.disabledFontColor = td;
                putStyle(skin, outlineKey, outline);
            }
            // GHOST（Win11 风格）：与 OUTLINE 完全一致，仅 up 去掉边框（透明）。这里预注册是为了
            // 让 BsSkinExporter 能导出（否则 ensureGhostStyle 是延迟派生，导出时 skin 里没有）。
            // 运行时 BsButton.ensureGhostStyle 的 skin.has 会命中，不再重复派生。
            String ghostKey = "bs-btn-ghost-" + name;
            if (!skin.has(ghostKey, TextButtonStyle.class)) {
                TextButtonStyle ghost = new TextButtonStyle(skin.get(outlineKey, TextButtonStyle.class));
                ghost.up = null;   // up 无边框透明；over/down/fontColor 等均与 OUTLINE 一致
                putStyle(skin, ghostKey, ghost);
            }
        }

        // default / toggle TextButtonStyle
        if (!skin.has("default", TextButtonStyle.class)) {
            putStyle(skin, "default", skin.get("bs-btn-primary", TextButtonStyle.class));
        }
        if (!skin.has("toggle", TextButtonStyle.class)) {
            putStyle(skin, "toggle", skin.get("bs-btn-secondary", TextButtonStyle.class));
        }

        // ===== Step 7: menu-item / menu-title / link style =====
        putIfAbsent(skin, "bs-menu-item-up", roundRect(be, be, 4, 0));
        putIfAbsent(skin, "bs-menu-item-hover", roundRect(bh, bh, 4, 0));
        putIfAbsent(skin, "bs-menu-item-active", roundRect(primary, primary, 4, 0));
        if (!skin.has("bs-menu-item", TextButtonStyle.class)) {
            TextButtonStyle mi = new TextButtonStyle();
            mi.up = skin.getDrawable("bs-menu-item-up");
            mi.over = skin.getDrawable("bs-menu-item-hover");
            mi.down = skin.getDrawable("bs-menu-item-active");
            mi.checked = skin.getDrawable("bs-menu-item-active");
            mi.font = font;
            mi.fontColor = darkText;
            // over 背景（bh=bs-bg-hover）只是浅色调，不是主色填充：
            // 字色保持与 up 一致（darkText 随主题），避免 light 主题下「浅底白字」看不清。
            // 只有 down/checked（primary 蓝填充）才用白字。
            mi.overFontColor = darkText;
            mi.downFontColor = Color.WHITE;
            mi.disabledFontColor = td;
            putStyle(skin, "bs-menu-item", mi);
        }

        putIfAbsent(skin, "bs-menu-title-up", roundRect(bgH, bgH, 4, 0));
        // hover 底色用主题 bg-hover（dark 主题下是深蓝色可辨）而非 secondarySoftBg
        //（后者 = secondary + 88% 向白靠拢，dark 主题下≈白色，白字看不见）
        putIfAbsent(skin, "bs-menu-title-hover", roundRect(bh, bh, 4, 0));
        putIfAbsent(skin, "bs-menu-title-open", roundRect(bds, bds, 4, 0));
        if (!skin.has("bs-menu-title", TextButtonStyle.class)) {
            TextButtonStyle mt = new TextButtonStyle();
            mt.up = skin.getDrawable("bs-menu-title-up");
            mt.over = skin.getDrawable("bs-menu-title-hover");
            mt.down = skin.getDrawable("bs-menu-title-hover");
            mt.checked = skin.getDrawable("bs-menu-title-open");
            mt.checkedOver = skin.getDrawable("bs-menu-title-open");
            mt.font = font;
            mt.fontColor = darkText;
            mt.overFontColor = linkColor;
            mt.downFontColor = linkColor;
            putStyle(skin, "bs-menu-title", mt);
        }

        if (!skin.has("bs-link", TextButtonStyle.class)) {
            // 派生的透明 drawable 必须主动注册到桶，否则导出时反查失败、
            // 会 fallback 到 bs-primary-up 导致 link 按钮变成蓝色色块
            if (!skin.has("bs-transparent", com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
                skin.add("bs-transparent",
                        drawableOf(new Color(0, 0, 0, 0)),
                        com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
            }
            com.badlogic.gdx.scenes.scene2d.utils.Drawable transparent =
                    skin.getDrawable("bs-transparent");
            TextButtonStyle lk = new TextButtonStyle();
            lk.up = transparent;
            lk.over = transparent;
            lk.down = transparent;
            lk.font = font;
            lk.fontColor = linkColor;
            lk.overFontColor = linkHover;
            lk.downFontColor = linkHover;
            putStyle(skin, "bs-link", lk);
        }

        // ===== Step 7.5: BsColorPicker swatch style（圆角白底色块，配合 setStyle tint 显示选中色）=====
        // 必须主动注册到桶才能被 BsSkinExporter 导出，加载导出包后才能继续工作
        if (!skin.has("bs-color-swatch-up", com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
            // 白底圆角 8px，corner=8；后续 newDrawable(name, userColor) 派生 tint 出目标色
            skin.add("bs-color-swatch-up",
                    roundRect(Color.WHITE, Color.WHITE, 8, 0),
                    com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
        }
        if (!skin.has("bs-color-picker", TextButtonStyle.class)) {
            TextButtonStyle cp = new TextButtonStyle();
            cp.up = skin.getDrawable("bs-color-swatch-up");
            cp.over = skin.getDrawable("bs-color-swatch-up");
            cp.down = skin.getDrawable("bs-color-swatch-up");
            cp.font = font;
            cp.fontColor = darkText;
            putStyle(skin, "bs-color-picker", cp);
        }

        // ===== Step 8: 兜底 CheckBox / Slider / Button style =====
        // 注意：CheckBoxStyle 必须先于 TextButtonStyle 判断（子类优先）
        if (!skin.has("default", CheckBoxStyle.class)) {
            CheckBoxStyle cb = new CheckBoxStyle(
                    skin.getDrawable("bs-check-off"),
                    skin.getDrawable("bs-check-on"),
                    font, darkText);
            putStyle(skin, "default", cb);
        }
        if (!skin.has("radio", CheckBoxStyle.class)) {
            putStyle(skin, "radio", new CheckBoxStyle(
                    skin.getDrawable("bs-radio-off"),
                    skin.getDrawable("bs-radio-on"),
                    font, darkText));
        }
        // 勾选框、单选框的各个样式（default、radio、各档尺寸）：六种状态的图标都得有。皮肤包里带着的也补全，见 completeToggleStyles
        completeToggleStyles(skin, td);
        if (!skin.has("default-horizontal", SliderStyle.class)) {
            putStyle(skin, "default-horizontal", new SliderStyle(
                    skin.getDrawable("bs-slider-bg"),
                    skin.getDrawable("bs-slider-knob")));
        }
        if (!skin.has("default-vertical", SliderStyle.class)) {
            putStyle(skin, "default-vertical", new SliderStyle(
                    skin.getDrawable("bs-slider-bg"),
                    skin.getDrawable("bs-slider-knob")));
        }
        // 派生 handle drawable 注册到桶（避免导出时反查失败 fallback 到错误 drawable）
        if (!skin.has("bs-split-handle", com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
            skin.add("bs-split-handle",
                    skin.newDrawable("white", bds),
                    com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
        }
        if (!skin.has("default-horizontal", SplitPaneStyle.class)) {
            SplitPaneStyle sp = new SplitPaneStyle();
            sp.handle = skin.getDrawable("bs-split-handle");
            putStyle(skin, "default-horizontal", sp);
        }
        if (!skin.has("default-vertical", SplitPaneStyle.class)) {
            SplitPaneStyle sp = new SplitPaneStyle();
            sp.handle = skin.getDrawable("bs-split-handle");
            putStyle(skin, "default-vertical", sp);
        }
        if (!skin.has("default", ButtonStyle.class)) {
            putStyle(skin, "default", new ButtonStyle());
        }

        // ===== Step 9: 兜底 Label/TextField/List/ScrollPane/SelectBox/Window =====
        if (!skin.has("default", LabelStyle.class)) {
            putStyle(skin, "default", new LabelStyle(font, darkText));
        }
        if (!skin.has("default", TextFieldStyle.class)) {
            TextFieldStyle tf = new TextFieldStyle(
                    font, darkText,
                    skin.getDrawable("bs-text-field-cursor"),
                    skin.getDrawable("bs-text-field-selection"),
                    skin.getDrawable("bs-text-field-bg"));
            tf.focusedBackground = skin.getDrawable("bs-text-field-focus");
            putStyle(skin, "default", tf);
        }
        if (!skin.has("default", ListStyle.class)) {
            ListStyle ls = new ListStyle(font, Color.WHITE, darkText, skin.getDrawable("bs-list-bg"));
            // 列表自己的底板（2026-12-15，0.4.15）：上面那块圆角的底板以前做了却没挂上来——ListStyle 四样的那个构造函数里没有底板这一项，
            // 列表（下拉框展开出来的那张也是）一直是透明的，全靠外面滚动面板的底板撑着。哪个应用把滚动面板的底板去掉
            // （嫌它四边各占一圈留白），列表后头的东西就全透出来了（gdx-md 偏好设置里的下拉：用户报的"下拉没啥背景，能看到背景后面的东西"）。
            ls.background = skin.getDrawable("bs-list-bg");
            ls.selection = skin.getDrawable("bs-list-selection");
            // bs-text-primary 是 Bs 主题的「深色文本」常量；显式注册到 skin 桶避免反查失败
            if (!skin.has("bs-text-primary", Color.class)) {
                skin.add("bs-text-primary", darkText, Color.class);
            }
            // 显式注册 white Color（ListStyle.fontColorSelected 用 Color.WHITE 实例，
            // 导出器反查需要它存在于桶里）
            if (!skin.has("white", Color.class)) {
                skin.add("white", Color.WHITE, Color.class);
            }
            putStyle(skin, "default", ls);
        }
        if (!skin.has("default", ScrollPaneStyle.class)) {
            putStyle(skin, "default", new ScrollPaneStyle(
                    skin.getDrawable("bs-window-bg"),
                    skin.getDrawable("bs-scrollpane-h-bar"),
                    null,
                    skin.getDrawable("bs-scrollpane-v-bar"),
                    null));
        }
        if (!skin.has("default", SelectBoxStyle.class)) {
            SelectBoxStyle sb = new SelectBoxStyle(
                    font, darkText,
                    skin.getDrawable("bs-text-field-bg"),
                    skin.get(ScrollPaneStyle.class),
                    skin.get(ListStyle.class));
            sb.backgroundOver = skin.getDrawable("bs-text-field-focus");
            sb.backgroundOpen = skin.getDrawable("bs-text-field-focus");
            putStyle(skin, "default", sb);
        }
        if (!skin.has("default", WindowStyle.class)) {
            if (!skin.has("bs-overlay-bg", com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
                skin.add("bs-overlay-bg",
                        skin.newDrawable("white", ov),
                        com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
            }
            WindowStyle ws = new WindowStyle(font, darkText, skin.getDrawable("bs-window-bg"));
            ws.stageBackground = skin.getDrawable("bs-overlay-bg");
            putStyle(skin, "default", ws);
            putStyle(skin, "bs-modal", ws);
        }

        // ===== Step 9.5: 所有尺寸变体（sm/md/lg/xl）统一派生 =====
        // 放在所有 default style（Step 6-9）注册完之后，按依赖顺序克隆 + 换 font。
        // 依赖关系：label/list/window 只依赖 font；text-field/check-box/select-box 依赖各自的 default style；
        //          bs-btn-{variant} 依赖 Step 6 的 solid/outline style。
        registerAllSizeVariants(skin, tp);
    }

    // =================== putIfAbsent / putStyle ===================

    private static void putIfAbsent(Skin skin, String key, NinePatchDrawable d) {
        if (!skin.has(key, com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
            skin.add(key, d, com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
        }
    }

    private static void putIfAbsent(Skin skin, String key, com.badlogic.gdx.scenes.scene2d.utils.Drawable d) {
        if (!skin.has(key, com.badlogic.gdx.scenes.scene2d.utils.Drawable.class)) {
            skin.add(key, d, com.badlogic.gdx.scenes.scene2d.utils.Drawable.class);
        }
    }

    private static void putStyle(Skin skin, String key, Object style) {
        // 子类先于父类（CheckBoxStyle extends TextButtonStyle）
        if (style instanceof CheckBoxStyle) {
            skin.add(key, (CheckBoxStyle) style, CheckBoxStyle.class);
        } else if (style instanceof TextButtonStyle) {
            skin.add(key, (TextButtonStyle) style, TextButtonStyle.class);
        } else if (style instanceof SliderStyle) {
            skin.add(key, (SliderStyle) style, SliderStyle.class);
        } else if (style instanceof SplitPaneStyle) {
            skin.add(key, (SplitPaneStyle) style, SplitPaneStyle.class);
        } else if (style instanceof ButtonStyle) {
            skin.add(key, (ButtonStyle) style, ButtonStyle.class);
        } else if (style instanceof LabelStyle) {
            skin.add(key, (LabelStyle) style, LabelStyle.class);
        } else if (style instanceof TextFieldStyle) {
            skin.add(key, (TextFieldStyle) style, TextFieldStyle.class);
        } else if (style instanceof ListStyle) {
            skin.add(key, (ListStyle) style, ListStyle.class);
        } else if (style instanceof ScrollPaneStyle) {
            skin.add(key, (ScrollPaneStyle) style, ScrollPaneStyle.class);
        } else if (style instanceof SelectBoxStyle) {
            skin.add(key, (SelectBoxStyle) style, SelectBoxStyle.class);
        } else if (style instanceof WindowStyle) {
            skin.add(key, (WindowStyle) style, WindowStyle.class);
        }
    }

    /**
     * 把勾选框、单选框各个样式（default、radio、各档尺寸的变体）里缺的状态图标补上，{@link #augmentWithBsStyles} 用。
     * <p>libGDX 1.14 的 CheckBox 禁用的时候样式里没有 disabled 那两张，图标就整个不画了；悬停那两张缺了就是没有反馈。
     * 皮肤包（json）里带来的样式常常只有 off / on 两张。只补空着的；用的是自己另画的图标（不是 bs-check-off / on、
     * bs-radio-off / on）的样式不碰。</p>
     */
    private static void completeToggleStyles(Skin skin, Color disabledText) {
        ObjectMap<String, CheckBoxStyle> styles = skin.getAll(CheckBoxStyle.class);
        if (styles == null) return;
        for (CheckBoxStyle s : styles.values()) {
            String family = usesToggleIcons(skin, s, "check") ? "check" : usesToggleIcons(skin, s, "radio") ? "radio" : null;
            if (family == null) continue;
            if (s.checkboxOver == null) s.checkboxOver = skin.getDrawable("bs-" + family + "-over");
            if (s.checkboxOnOver == null) s.checkboxOnOver = skin.getDrawable("bs-" + family + "-on-over");
            if (s.checkboxOffDisabled == null) s.checkboxOffDisabled = skin.getDrawable("bs-" + family + "-off-disabled");
            if (s.checkboxOnDisabled == null) s.checkboxOnDisabled = skin.getDrawable("bs-" + family + "-on-disabled");
            if (s.disabledFontColor == null) s.disabledFontColor = disabledText;
        }
    }

    /** 这个样式的没选中 / 选中两张，是不是皮肤里的 {@code bs-<family>-off} / {@code bs-<family>-on}。 */
    private static boolean usesToggleIcons(Skin skin, CheckBoxStyle s, String family) {
        return s.checkboxOff == skin.getDrawable("bs-" + family + "-off")
                && s.checkboxOn == skin.getDrawable("bs-" + family + "-on");
    }

    // =================== 尺寸变体 sm / md / lg / xl ===================

    /**
     * 确保 skin 里存在指定 key 的 BitmapFont：json 已加载则直接复用，否则降级为 defaultFont。
     * 不强制 FreeType 依赖（避免运行时必须带 TTF）。
     */
    private static void ensureSizeFont(Skin skin, String key, BitmapFont defaultFont) {
        if (skin.has(key, BitmapFont.class)) return;
        skin.add(key, defaultFont, BitmapFont.class);
    }

    /**
     * 派生所有尺寸变体（sm/md/lg/xl）。必须在 Step 6-9 的 default style 全部注册完后调用。
     * <p>依赖关系：</p>
     * <ul>
     *   <li>label / list / window：只依赖 font + Color，无 style 依赖</li>
     *   <li>text-field：依赖 default TextFieldStyle（Step 9）</li>
     *   <li>check-box：依赖 default CheckBoxStyle（Step 8）</li>
     *   <li>select-box：依赖 default SelectBoxStyle（Step 9）</li>
     *   <li>bs-btn-{variant}：依赖 Step 6 的 solid/outline TextButtonStyle</li>
     * </ul>
     * <p>drawable 完全复用（NinePatch 可拉伸，视觉尺寸靠 font 大小共同体现），仅替换 font 字段。</p>
     * <p>功能型 style（menu-item / menu-title / color-picker / link）跳过，不派生尺寸变体。</p>
     */
    private static void registerAllSizeVariants(Skin skin, Color tp) {
        for (String size : SIZE_SUFFIXES) {
            BitmapFont f = skin.getFont("font-" + size);
            String suf = "-" + size;

            // A. LabelStyle
            String labelKey = "label" + suf;
            if (!skin.has(labelKey, LabelStyle.class)) {
                putStyle(skin, labelKey, new LabelStyle(f, tp));
            }

            // B. TextFieldStyle（依赖 default）
            if (skin.has("default", TextFieldStyle.class)) {
                String tfKey = "text-field" + suf;
                if (!skin.has(tfKey, TextFieldStyle.class)) {
                    TextFieldStyle tf = new TextFieldStyle(skin.get("default", TextFieldStyle.class));
                    tf.font = f;
                    if (tf.messageFont != null) tf.messageFont = f;
                    putStyle(skin, tfKey, tf);
                }
            }

            // C. CheckBoxStyle（依赖 default）
            if (skin.has("default", CheckBoxStyle.class)) {
                String cbKey = "check-box" + suf;
                if (!skin.has(cbKey, CheckBoxStyle.class)) {
                    CheckBoxStyle cb = new CheckBoxStyle(skin.get("default", CheckBoxStyle.class));
                    cb.font = f;
                    putStyle(skin, cbKey, cb);
                }
            }

            // D. ListStyle（依赖 default，default 的 font 也一并替换）
            if (skin.has("default", ListStyle.class)) {
                String lsKey = "list" + suf;
                if (!skin.has(lsKey, ListStyle.class)) {
                    ListStyle ls = new ListStyle(skin.get("default", ListStyle.class));
                    ls.font = f;
                    putStyle(skin, lsKey, ls);
                }
            }

            // E. SelectBoxStyle（依赖 default）
            if (skin.has("default", SelectBoxStyle.class)) {
                String sbKey = "select-box" + suf;
                if (!skin.has(sbKey, SelectBoxStyle.class)) {
                    SelectBoxStyle sb = new SelectBoxStyle(skin.get("default", SelectBoxStyle.class));
                    sb.font = f;
                    putStyle(skin, sbKey, sb);
                }
            }

            // F. WindowStyle（依赖 default，替换 titleFont）
            if (skin.has("default", WindowStyle.class)) {
                String wsKey = "window" + suf;
                if (!skin.has(wsKey, WindowStyle.class)) {
                    WindowStyle ws = new WindowStyle(skin.get("default", WindowStyle.class));
                    ws.titleFont = f;
                    putStyle(skin, wsKey, ws);
                }
            }

            // G. TextButtonStyle：遍历 bs-btn-* 派生（含 solid 与 outline）
            ObjectMap<String, TextButtonStyle> tbss = skin.getAll(TextButtonStyle.class);
            if (tbss != null) {
                // 收集需要派生的 key（遍历中不能直接修改 ObjectMap，先收集）
                com.badlogic.gdx.utils.Array<String> deriveKeys = new com.badlogic.gdx.utils.Array<>();
                for (ObjectMap.Entry<String, TextButtonStyle> e : tbss) {
                    String k = e.key;
                    if (!k.startsWith("bs-btn-")) continue;
                    // 已是尺寸变体的不再派生
                    if (isSizeSuffix(k)) continue;
                    // 目标 key 已存在（json 已提供）也跳过
                    if (skin.has(k + suf, TextButtonStyle.class)) continue;
                    deriveKeys.add(k);
                }
                for (String key : deriveKeys) {
                    TextButtonStyle base = skin.get(key, TextButtonStyle.class);
                    TextButtonStyle variant = new TextButtonStyle(base);
                    variant.font = f;
                    putStyle(skin, key + suf, variant);
                }
            }
        }
    }

    /** 判断 key 是否已带尺寸后缀（避免对 bs-btn-primary-sm 再派生 -sm/-lg）。 */
    private static boolean isSizeSuffix(String key) {
        for (String size : SIZE_SUFFIXES) {
            if (key.endsWith("-" + size)) return true;
        }
        return false;
    }

    private static Color textColorFor(BsPalette p, boolean solid, Skin skin) {
        // 浅填充（light / warning / info）需深色文字才达标对比度
        boolean useDarkText = (p == BsPalette.WARNING || p == BsPalette.INFO || p == BsPalette.LIGHT);
        if (!solid) {
            // outline 未填充：文字 = 变体主色（与描边一致，对齐 Bootstrap）
            return skin.get("bs-" + p.key, Color.class);
        }
        // solid（及 outline hover/active 实色填充）：浅填充用深字，否则白字
        return useDarkText ? skin.get("bs-text-primary", Color.class) : Color.WHITE;
    }

    // =================== 圆角 NinePatch 生成 ===================

    /** 包内可见：圆角 NinePatchDrawable 生成（供 BsLayoutAdmin 等同包类复用，避免重复算法）。 */
    static NinePatchDrawable roundRect(Color fillColor, Color borderColor, int corner, int borderPx) {
        int fillHex = colorToHex(fillColor);
        int borderHex = colorToHex(borderColor);
        int size = Math.max(8, corner * 3 + borderPx * 2);
        Pixmap pix = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        if (borderPx > 0 && fillHex != borderHex) {
            fillRoundRect(pix, borderHex, 0, 0, size, size, corner);
            fillRoundRect(pix, fillHex, borderPx, borderPx,
                    size - 2 * borderPx, size - 2 * borderPx,
                    Math.max(0, corner - borderPx));
        } else {
            fillRoundRect(pix, fillHex, 0, 0, size, size, corner);
        }
        // 修正透明像素的 RGB：圆角外的透明像素默认 RGB=(0,0,0)，Linear 过滤时和边框色混合
        // 产生暗/偏暖 fringe（圆角处看到的"红边"）。把透明像素 RGB 填成最近的实色，alpha 保持 0。
        int padHex = (borderPx > 0 && fillHex != borderHex) ? borderHex : fillHex;
        padTransparentRGB(pix, padHex);
        Texture tex = new Texture(pix);
        adopt(tex);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pix.dispose();
        NinePatch np = new NinePatch(new TextureRegion(tex), corner, corner, corner, corner);
        // 2026-12-11：返回 BsRoundDrawable——还是个九宫格（导出、派生都不受影响），可是碰到 BsQuadBatch 的时候用 GPU 的距离场现画，圆角是平滑的
        return new BsRoundDrawable(np, fillColor, borderPx > 0 && fillHex != borderHex ? borderColor : null, corner, borderPx);
    }

    /** 透明底 + 主色描边的圆角（Bootstrap outline-up 用）：内部用 alpha=0 挖空，透出父级背景。 */
    static NinePatchDrawable outlineRoundRect(Color borderColor, int corner, int borderPx) {
        int size = Math.max(8, corner * 3 + borderPx * 2);
        Pixmap pix = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        fillRoundRect(pix, borderColor, 0, 0, size, size, corner);
        if (borderPx > 0) {
            fillRoundRect(pix, Color.CLEAR, borderPx, borderPx,
                    size - 2 * borderPx, size - 2 * borderPx, Math.max(0, corner - borderPx));
        }
        padTransparentRGB(pix, colorToHex(borderColor)); // 同 roundRect：修 fringe
        Texture tex = new Texture(pix);
        adopt(tex);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pix.dispose();
        return new BsRoundDrawable(new NinePatch(new TextureRegion(tex), corner, corner, corner, corner), null, borderColor, corner, borderPx);
    }

    /** 包级可见：供 BsSkinExporter 复用同一套 Color→hex 编码。 */
    static int colorToHex(Color c) {
        int r = Math.round(c.r * 255) & 0xFF;
        int g = Math.round(c.g * 255) & 0xFF;
        int b = Math.round(c.b * 255) & 0xFF;
        return (r << 16) | (g << 8) | b;
    }

    /**
     * 把 Pixmap 中透明像素（alpha=0）的 RGB 填成指定颜色，alpha 保持 0。
     * <p>圆角 NinePatch 的透明像素默认 RGB=(0,0,0)，Linear 过滤时和边框/填充色混合
     * 会产生暗 fringe（圆角处看到的偏暗/偏暖"红边"）。把 RGB 填成最近的实色后，
     * Linear 混合是 实色→实色（仅 alpha 渐变），不再有 RGB 暗化。</p>
     * <p>包级可见：{@link BsSkinExporter} 导出圆角 atlas 时复用同一算法，
     * 保证"运行时生成"和"导出 atlas"视觉一致（否则导出的皮肤圆角会出现红边）。</p>
     */
    static void padTransparentRGB(Pixmap pix, int rgbHex) {
        int r = (rgbHex >> 16) & 0xFF;
        int g = (rgbHex >> 8) & 0xFF;
        int b = rgbHex & 0xFF;
        int w = pix.getWidth();
        int h = pix.getHeight();
        int padRGBA = (r << 24) | (g << 16) | (b << 8) | 0; // RGB=pad 色, A=0
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((pix.getPixel(x, y) & 0xFF) == 0) { // alpha == 0
                    pix.drawPixel(x, y, padRGBA);
                }
            }
        }
    }

    private static void fillRoundRect(Pixmap pix, int fillHex, int x, int y, int w, int h, int r) {
        fillRoundRect(pix, hexToColor(fillHex), x, y, w, h, r);
    }

    /** Color 版（保留 alpha，供透明填充用）。 */
    private static void fillRoundRect(Pixmap pix, Color c, int x, int y, int w, int h, int r) {
        pix.setColor(c);
        pix.fillRectangle(x + r, y, w - 2 * r, h);
        pix.fillRectangle(x, y + r, r, h - 2 * r);
        pix.fillRectangle(x + w - r, y + r, r, h - 2 * r);
        pix.fillCircle(x + r, y + r, r);
        pix.fillCircle(x + w - r - 1, y + r, r);
        pix.fillCircle(x + r, y + h - r - 1, r);
        pix.fillCircle(x + w - r - 1, y + h - r - 1, r);
    }

    // =================== 箭头 / CheckBox / RadioButton ===================

    /** 箭头 Pixmap（24×24，实心三角形）。供 BsSkinExporter 复用同一算法。 */
    static Pixmap arrowPixmap(Color color, boolean pointRight) {
        int size = 24;
        Pixmap pix = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        pix.setColor(color);
        float cx = size / 2f, cy = size / 2f, h = size * 0.35f, w = size * 0.3f;
        if (pointRight) {
            fillTriangle(pix, cx - w / 2f, cy - h,   cx - w / 2f, cy + h,   cx + w / 2f, cy);
        } else {
            fillTriangle(pix, cx + w / 2f, cy - h,   cx + w / 2f, cy + h,   cx - w / 2f, cy);
        }
        return pix;
    }

    /** 上下方向箭头 Pixmap（24×24，实心三角形）。供 BsTimePicker 步进按钮等使用。 */
    static Pixmap arrowVerticalPixmap(Color color, boolean pointUp) {
        int size = 24;
        Pixmap pix = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        pix.setColor(color);
        float cx = size / 2f, cy = size / 2f, h = size * 0.3f, w = size * 0.35f;
        if (pointUp) {
            fillTriangle(pix, cx - w, cy + h / 2f,   cx + w, cy + h / 2f,   cx, cy - h / 2f);
        } else {
            fillTriangle(pix, cx - w, cy - h / 2f,   cx + w, cy - h / 2f,   cx, cy + h / 2f);
        }
        return pix;
    }

    /** 包级可见：左右箭头 Drawable（实心三角形，24×24）。供 BsCarousel 等 fallback 用。 */
    static com.badlogic.gdx.scenes.scene2d.utils.Drawable arrowDrawable(Color color, boolean pointRight) {
        return toDrawable(arrowPixmap(color, pointRight));
    }

    private static com.badlogic.gdx.scenes.scene2d.utils.Drawable arrowVerticalDrawable(Color color, boolean pointUp) {
        return toDrawable(arrowVerticalPixmap(color, pointUp));
    }

    private static void fillTriangle(Pixmap pix, float x1, float y1, float x2, float y2, float x3, float y3) {
        float[] ys = {y1, y2, y3};
        float[] xs = {x1, x2, x3};
        for (int i = 0; i < 2; i++) {
            for (int j = i + 1; j < 3; j++) {
                if (ys[j] < ys[i]) {
                    float ty = ys[i]; ys[i] = ys[j]; ys[j] = ty;
                    float tx = xs[i]; xs[i] = xs[j]; xs[j] = tx;
                }
            }
        }
        float ya = ys[0], yb = ys[1], yc = ys[2];
        float xa = xs[0], xb = xs[1], xc = xs[2];
        for (int y = (int) ya; y <= (int) yc; y++) {
            float xL, xR;
            xL = lerp(xa, xc, (y - ya) / (yc - ya));
            if (y < yb) {
                xR = lerp(xa, xb, (y - ya) / (yb - ya));
            } else {
                xR = (y == yb) ? xb : lerp(xb, xc, (y - yb) / (yc - yb));
            }
            if (xL > xR) { float t = xL; xL = xR; xR = t; }
            pix.fillRectangle((int) xL, y, (int) Math.ceil(xR - xL), 1);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * Math.max(0, Math.min(1, t));
    }

    private static Color hexToColor(int hex) {
        return new Color(((hex >> 16) & 0xFF) / 255f, ((hex >> 8) & 0xFF) / 255f, (hex & 0xFF) / 255f, 1f);
    }

    // =================== 勾选框 / 单选框的图标 ===================

    /** 勾选框、单选框的图标画成多大（像素，正方形）。 */
    static final int TOGGLE_SIZE = 24;

    /**
     * 勾选框、单选框图标的几种状态；皮肤里的名字是 {@code bs-check-} / {@code bs-radio-} 加这个名字的小写写法
     * （{@code ON_OVER} 对应 {@code bs-check-on-over}、{@code bs-radio-on-over}）：没选中、选中、没选中 + 悬停、选中 + 悬停、
     * 没选中 + 禁用、选中 + 禁用。
     */
    enum ToggleState {
        OFF, ON, OVER, ON_OVER, OFF_DISABLED, ON_DISABLED;

        /** 皮肤里的名字用的写法：小写，下划线换成横线。 */
        String key() {
            return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        }
    }

    /** {@code bs-check-xxx} / {@code bs-radio-xxx} 对应的状态；不是这两家的名字、或者是不认识的变体 = null。 */
    static ToggleState toggleStateOf(String key) {
        for (String prefix : new String[]{"bs-check-", "bs-radio-"}) {
            if (!key.startsWith(prefix)) continue;
            String suffix = key.substring(prefix.length()).replace('-', '_').toUpperCase(java.util.Locale.ROOT);
            for (ToggleState s : ToggleState.values()) {
                if (s.name().equals(suffix)) return s;
            }
        }
        return null;
    }

    /** 勾选框、单选框图标用的几个颜色（{@link #toggleColors} 从皮肤的颜色桶里取）。 */
    static final class ToggleColors {
        /** 没选中时的边框 / 圆环。 */
        final Color ring;
        /** 没选中时框里的底。 */
        final Color surface;
        /** 选中时的颜色：勾选框整个铺满，单选框是圆环 + 圆点。 */
        final Color primary;
        /** 没选中、鼠标悬着的时候的边框 / 圆环：深色主题往亮里调、浅色主题往暗里调（和底的对比都变大）。 */
        final Color ringHover;
        /** 选中、鼠标悬着的时候的颜色（同按钮：往亮里调一点）。 */
        final Color primaryHover;
        /** 禁用时的颜色。 */
        final Color disabled;

        ToggleColors(Color ring, Color surface, Color primary, Color ringHover, Color primaryHover, Color disabled) {
            this.ring = ring;
            this.surface = surface;
            this.primary = primary;
            this.ringHover = ringHover;
            this.primaryHover = primaryHover;
            this.disabled = disabled;
        }
    }

    /**
     * 勾选框、单选框的颜色，都从皮肤的颜色桶里取：边框 / 圆环 = bs-border，底 = bs-bg-surface，选中 = bs-primary，
     * 禁用 = bs-text-disabled；悬停的那两个现调。主题是深是浅看 bs-bg-body 的亮度。
     * <p>2026-12-10 以前单选框选中的那张走的是另一个重载，圆环和底写死了灰、白、不跟主题走：深色主题里选中的单选框是一圈白环套个蓝点。</p>
     */
    static ToggleColors toggleColors(Skin skin) {
        Color ring = skin.get("bs-border", Color.class);
        Color primary = skin.get("bs-primary", Color.class);
        boolean dark = isDark(skin.get("bs-bg-body", Color.class));
        return new ToggleColors(ring, skin.get("bs-bg-surface", Color.class), primary,
                dark ? BsTheme.lighten(ring, 0.16f) : BsTheme.darken(ring, 0.12f),
                BsTheme.lighten(primary, 0.07f),
                skin.get("bs-text-disabled", Color.class));
    }

    /** 这个底色算深色主题吗（亮度的加权平均不到一半）。 */
    private static boolean isDark(Color c) {
        return c.r * 0.299f + c.g * 0.587f + c.b * 0.114f < 0.5f;
    }

    /** 画图标的采样密度：每个像素里均匀撒这么多乘这么多个点，数覆盖率（抗锯齿）。 */
    private static final int GLYPH_SAMPLES = 16;

    /**
     * 勾选框图标（{@link #TOGGLE_SIZE} 见方；像素排法见 {@link #blend}）：圆角方框，圆角半径 5。
     * 没选中 = 底色 + 2 像素粗的边框；选中 = 主色铺满 + 白色的勾（两段线，线粗 3 像素，两头和拐角是圆的）。
     * <p>以前拿 Pixmap.fillRectangle + fillCircle 硬拼，没有抗锯齿：圆角是一级一级的台阶，勾是沿着两段线一个一个盖小圆片，
     * 边上全是毛刺；没勾的时候圆角是 5、勾上以后是 4，一勾上方框的角还会跳一下。</p>
     */
    static int[] checkGlyph(ToggleState state, ToggleColors c) {
        boolean on = state == ToggleState.ON || state == ToggleState.ON_OVER || state == ToggleState.ON_DISABLED;
        boolean disabled = state == ToggleState.OFF_DISABLED || state == ToggleState.ON_DISABLED;
        // 没选中时的边框：平时是边线色，悬停对比变大，禁用换成禁用色
        Color frame = state == ToggleState.OVER ? c.ringHover
                : state == ToggleState.OFF_DISABLED ? c.disabled
                : c.ring;
        Color fill = !on ? c.surface
                : state == ToggleState.ON_OVER ? c.primaryHover : disabled ? c.disabled : c.primary;   // 框里的底；选中时整个铺满
        float half = TOGGLE_SIZE / 2f, corner = 5f, border = 2f;
        // 勾：从左下起，到下面的拐角，再到右上
        float ax = 6.5f, ay = 12.5f, bx = 10f, by = 16f, cx = 17.5f, cy = 7.5f, stroke = 1.5f;
        int[] out = new int[TOGGLE_SIZE * TOGGLE_SIZE];
        int total = GLYPH_SAMPLES * GLYPH_SAMPLES;
        for (int y = 0; y < TOGGLE_SIZE; y++) {
            for (int x = 0; x < TOGGLE_SIZE; x++) {
                int kOuter = 0, kFrame = 0, kMark = 0;       // 落在框里 / 边框上 / 勾上的点数
                for (int sy = 0; sy < GLYPH_SAMPLES; sy++) {
                    float py = y + (sy + 0.5f) / GLYPH_SAMPLES;
                    for (int sx = 0; sx < GLYPH_SAMPLES; sx++) {
                        float px = x + (sx + 0.5f) / GLYPH_SAMPLES;
                        if (roundRectDistance(px, py, half, half, half, half, corner) > 0f) continue;
                        kOuter++;
                        if (on) {
                            if (segmentDistance(px, py, ax, ay, bx, by) <= stroke
                                    || segmentDistance(px, py, bx, by, cx, cy) <= stroke) kMark++;
                        } else if (roundRectDistance(px, py, half, half, half - border, half - border, corner - border) > 0f) {
                            kFrame++;
                        }
                    }
                }
                float aOuter = kOuter / (float) total, wFrame = kFrame / (float) total, wMark = kMark / (float) total;
                out[y * TOGGLE_SIZE + x] = blend(frame, fill, aOuter - wFrame - wMark, frame, wFrame, Color.WHITE, wMark, aOuter);
            }
        }
        return out;
    }

    /**
     * 单选框图标（{@link #TOGGLE_SIZE} 见方；像素排法见 {@link #blend}）：圆环 2 像素粗（半径 11 到 9），圆的直径 22、四周各留 1 像素
     * （Linear 过滤的时候贴图边上不会和外面的透明像素混出暗边），圆里铺底色，选中的在正中再加一个半径 5 的圆点。
     * <p>以前是 2 倍超采样再 4 点取平均，边上只有 4 档透明度，圆环看着一圈毛刺。</p>
     */
    static int[] radioGlyph(ToggleState state, ToggleColors c) {
        boolean on = state == ToggleState.ON || state == ToggleState.ON_OVER || state == ToggleState.ON_DISABLED;
        boolean disabled = state == ToggleState.OFF_DISABLED || state == ToggleState.ON_DISABLED;
        Color ring = state == ToggleState.OVER ? c.ringHover
                : state == ToggleState.ON_OVER ? c.primaryHover
                : disabled ? c.disabled
                : on ? c.primary : c.ring;
        Color dot = state == ToggleState.ON_OVER ? c.primaryHover : disabled ? c.disabled : c.primary;
        float center = TOGGLE_SIZE / 2f;
        float rOuter = 11f, rInner = 9f, rDot = 5f;
        int[] out = new int[TOGGLE_SIZE * TOGGLE_SIZE];
        int total = GLYPH_SAMPLES * GLYPH_SAMPLES;
        for (int y = 0; y < TOGGLE_SIZE; y++) {
            for (int x = 0; x < TOGGLE_SIZE; x++) {
                int kOuter = 0, kRing = 0, kDot = 0;       // 落在圆里 / 圆环上 / 圆点里的点数
                for (int sy = 0; sy < GLYPH_SAMPLES; sy++) {
                    float dy = y + (sy + 0.5f) / GLYPH_SAMPLES - center;
                    for (int sx = 0; sx < GLYPH_SAMPLES; sx++) {
                        float d = (float) Math.hypot(x + (sx + 0.5f) / GLYPH_SAMPLES - center, dy);
                        if (d >= rOuter) continue;
                        kOuter++;
                        if (d >= rInner) kRing++;
                        else if (on && d < rDot) kDot++;
                    }
                }
                float aOuter = kOuter / (float) total, wRing = kRing / (float) total, wDot = kDot / (float) total;
                out[y * TOGGLE_SIZE + x] = blend(ring, c.surface, aOuter - wRing - wDot, ring, wRing, dot, wDot, aOuter);
            }
        }
        return out;
    }

    /**
     * 一个像素里的三层（底、中间、最上面）按各占的份额合成一个 RGBA8888（Pixmap 的写法，R 在最高的 8 位）。
     * 三份份额加起来是 {@code aOuter}——这个像素被盖住的份额，透明度就是它，所以边上是一段平的渐变。
     * 没被盖住的像素 RGB 填成 {@code edge} 的颜色：Linear 过滤到边上的时候不会和透明像素混出发暗的一圈。
     */
    private static int blend(Color edge, Color base, float wBase, Color middle, float wMiddle, Color top, float wTop, float aOuter) {
        int a = Math.round(aOuter * 255);
        if (a == 0) return (channel(edge.r) << 24) | (channel(edge.g) << 16) | (channel(edge.b) << 8);
        float scale = 255f / aOuter;
        int r = Math.round((base.r * wBase + middle.r * wMiddle + top.r * wTop) * scale);
        int g = Math.round((base.g * wBase + middle.g * wMiddle + top.g * wTop) * scale);
        int b = Math.round((base.b * wBase + middle.b * wMiddle + top.b * wTop) * scale);
        return (clamp255(r) << 24) | (clamp255(g) << 16) | (clamp255(b) << 8) | clamp255(a);
    }

    private static int channel(float v) {
        return clamp255(Math.round(v * 255));
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : v > 255 ? 255 : v;
    }

    /** 点到圆角矩形边的有向距离：里面是负的 / 零，外面是正的。矩形中心在 ({@code cx}, {@code cy})，半宽 {@code halfW}、半高 {@code halfH}。 */
    private static float roundRectDistance(float px, float py, float cx, float cy, float halfW, float halfH, float corner) {
        float dx = Math.abs(px - cx) - (halfW - corner), dy = Math.abs(py - cy) - (halfH - corner);
        return (float) Math.hypot(Math.max(dx, 0f), Math.max(dy, 0f)) + Math.min(Math.max(dx, dy), 0f) - corner;
    }

    /** 点到线段的最短距离。 */
    private static float segmentDistance(float px, float py, float ax, float ay, float bx, float by) {
        float vx = bx - ax, vy = by - ay;
        float t = ((px - ax) * vx + (py - ay) * vy) / (vx * vx + vy * vy);
        t = Math.max(0f, Math.min(1f, t));
        return (float) Math.hypot(px - (ax + vx * t), py - (ay + vy * t));
    }

    private static Pixmap toPixmap(int[] glyph) {
        Pixmap pix = new Pixmap(TOGGLE_SIZE, TOGGLE_SIZE, Pixmap.Format.RGBA8888);
        for (int y = 0; y < TOGGLE_SIZE; y++) {
            for (int x = 0; x < TOGGLE_SIZE; x++) {
                pix.drawPixel(x, y, glyph[y * TOGGLE_SIZE + x]);
            }
        }
        return pix;
    }

    /**
     * 勾选框图标的 Pixmap（{@link #TOGGLE_SIZE} 见方）。运行时建皮肤和导出皮肤包（{@link BsSkinExporter}）用的都是它，两边的像素一样。
     */
    static Pixmap checkboxPixmap(ToggleState state, ToggleColors colors) {
        return toPixmap(checkGlyph(state, colors));
    }

    /** 老签名的兼容：只有没勾 / 勾上两种状态。给皮肤里名字认不出来的 {@code bs-check-xxx} 留的，悬停 / 禁用的颜色这儿用不着。 */
    static Pixmap checkboxPixmap(boolean checked, Color border, Color surface, Color primary) {
        return checkboxPixmap(checked ? ToggleState.ON : ToggleState.OFF,
                new ToggleColors(border, surface, primary, border, primary, border));
    }

    /** 单选框图标的 Pixmap（{@link #TOGGLE_SIZE} 见方）。运行时建皮肤和导出皮肤包用的都是它。 */
    static Pixmap radioPixmap(ToggleState state, ToggleColors colors) {
        return toPixmap(radioGlyph(state, colors));
    }

    private static com.badlogic.gdx.scenes.scene2d.utils.Drawable checkboxDrawable(ToggleState state, ToggleColors colors) {
        return toDrawable(checkboxPixmap(state, colors));
    }

    private static com.badlogic.gdx.scenes.scene2d.utils.Drawable radioDrawable(ToggleState state, ToggleColors colors) {
        return toDrawable(radioPixmap(state, colors));
    }

    /** 文本光标 Pixmap（2×16）。供 BsSkinExporter 复用同一算法。 */
    static Pixmap vLinePixmap(Color color) {
        Pixmap pix = new Pixmap(2, 16, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        pix.setColor(color);
        pix.fillRectangle(0, 0, 2, 16);
        return pix;
    }

    private static com.badlogic.gdx.scenes.scene2d.utils.Drawable vLineDrawable(Color color) {
        return toDrawable(vLinePixmap(color));
    }

    /**
     * 白色实心圆点 Pixmap（统一生成入口）。供 BsSkinExporter 复用 + BsCircularProgress 兜底，
     * 用 batch.setColor 染成任意颜色。
     */
    static Pixmap circlePixmap(int size) {
        int s = Math.max(4, size);
        Pixmap pix = new Pixmap(s, s, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        pix.setColor(Color.WHITE);
        pix.fillCircle(s / 2, s / 2, s / 2 - 1);
        return pix;
    }

    /** 白色圆点 Drawable（TextureRegionDrawable）。走兜底路径时由调用方按需 dispose 其 Texture。 */
    static com.badlogic.gdx.scenes.scene2d.utils.Drawable circleDrawable(int size) {
        Pixmap pix = circlePixmap(size);
        Texture tex = new Texture(pix);
        adopt(tex);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pix.dispose();
        // 2026-12-18：BsCircleDrawable——还是个 TextureRegionDrawable，可是碰到画得了 GPU 形状的批处理器不贴这张位图，
        // 现画一个平滑的圆（fillCircle 画的位图是硬边）。占位头像用
        return new BsCircleDrawable(new TextureRegion(tex));
    }

    private static com.badlogic.gdx.scenes.scene2d.utils.Drawable toDrawable(Pixmap pix) {
        Texture tex = new Texture(pix);
        adopt(tex);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pix.dispose();
        return new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(new TextureRegion(tex));
    }

    // =================== 皮肤自己的小纹理 ===================

    /**
     * 这会儿正在给哪份皮肤搭样式（{@link #augmentWithBsStyles} 里）；没在搭是 null。
     * <p>0.4.7 起：{@code augmentWithBsStyles} 给皮肤建的小纹理（圆角 NinePatch、勾选框、箭头、圆点那些）记到
     * {@link #SKIN_TEXTURES} 里——它们包在 NinePatchDrawable / TextureRegionDrawable 里头，{@code Skin.dispose()} 只放
     * 实现了 Disposable 的资源，以前谁都不放。换一档界面比例建两套新皮肤，就漏两套（各几十张纹理）。
     * 别的时候（别的控件自己建的：提示条、徽章、布局后台的缓存）不记，生命周期还是归调用的人。</p>
     */
    private static Skin building;

    /** 每份皮肤搭样式的时候建的小纹理。 */
    private static final com.badlogic.gdx.utils.IdentityMap<Skin, com.badlogic.gdx.utils.Array<Texture>> SKIN_TEXTURES =
            new com.badlogic.gdx.utils.IdentityMap<>();

    /** 正在给皮肤搭样式的话，这张纹理记到它名下。 */
    private static void adopt(Texture tex) {
        if (building == null) return;
        com.badlogic.gdx.utils.Array<Texture> list = SKIN_TEXTURES.get(building);
        if (list == null) {
            list = new com.badlogic.gdx.utils.Array<>();
            SKIN_TEXTURES.put(building, list);
        }
        list.add(tex);
    }

    /**
     * 放掉 {@code augmentWithBsStyles} 给这份皮肤建的小纹理——<b>皮肤自己 dispose 之前调</b>（字体那些Disposable
     * 资源归 {@code Skin.dispose()} 放；这儿只管小纹理）。没给这份皮肤建过就什么都不做。重复调用没事。
     *
     * @return 放了几张
     */
    public static int disposeSkinTextures(Skin skin) {
        if (skin == null) return 0;
        com.badlogic.gdx.utils.Array<Texture> list = SKIN_TEXTURES.remove(skin);
        if (list == null) return 0;
        int n = 0;
        for (Texture tex : list) {
            try {
                tex.dispose();
                n++;
            } catch (Throwable ignored) {
                // 已经放过了
            }
        }
        return n;
    }

    /**
     * 生成 45° 斜纹纹理（供 BsProgress striped 模式用）。
     * <p>纹理尺寸 40×40，variant 色 + 半透明交替的斜条带，周期 40px。
     * 调用方用 TextureRegion 的 regionX 偏移实现"条纹流动"动画（{@code setAnimated(true}）。</p>
     * <p><b>调用方自行 dispose 返回的 Texture</b>（每个 variant 一份，BsProgress remove 时释放）。</p>
     * @param color 斜纹主色（另一条带 = 同色 0.5 alpha）
     */
    public static Texture stripedTexture(Color color) {
        int size = 40;
        Pixmap pix = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        // 先填半透明底色（暗条带）
        Color dark = new Color(color.r * 0.5f, color.g * 0.5f, color.b * 0.5f, 1f);
        pix.setColor(dark);
        pix.fill();
        // 画 45° 斜条纹（亮条带，宽约 10px，周期 20px）
        // 用 setPixel 逐点判断：满足 (x+y) % 20 < 10 画亮色
        pix.setColor(color);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (((x + y) % 20) < 10) {
                    pix.drawPixel(x, y);
                }
            }
        }
        Texture tex = new Texture(pix);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        tex.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);  // Repeat 用于平移不越界
        pix.dispose();
        return tex;
    }

    // =================== 头像裁剪工具（保留公用 API） ===================

    /**
     * 头像裁圆（保留公用 API）：拿到的是 {@link BsRoundImageDrawable}——画得了 GPU 形状的批处理器上由着色器在画的时候裁，
     * 边是平滑的、多大的尺寸都不糊；别的 batch 才在 CPU 上抠一张（老画法）。圆的半径取短边的一半。
     *
     * <p>2026-12-18 起不再一律在 CPU 上抠。以前是先把图拉成一张 {@code size×size} 的位图、把圆外画成透明——硬边；
     * 而且只按这时候的尺寸抠一次，{@code image()} 写在 {@code size()} 前面的话，之后一放大台阶就跟着放大。</p>
     *
     * <p><b>贴图归谁</b>（2026-12-18 变了）：取得到贴图的（TextureRegionDrawable / SpriteDrawable）拿到的 drawable <b>直接用 source 的那张贴图</b>，
     * 不另建。所以 source 的贴图得跟着这个 drawable 一起活着——建完就把 source 的贴图放掉，画出来是黑的。
     * {@code getRegion()} 给的也是原图（以前是抠好的那一张）。要放的时候从它上面拿贴图放。</p>
     */
    public static com.badlogic.gdx.scenes.scene2d.utils.Drawable makeRoundDrawable(
            com.badlogic.gdx.scenes.scene2d.utils.Drawable source, int size) {
        return makeRoundDrawable(source, size, 1f);
    }

    /**
     * 同上，圆角自己定：{@code roundness} 是短边的一半的几倍（1 = 正圆；1/4 是 Bootstrap 圆角头像那种小圆角）。
     */
    public static com.badlogic.gdx.scenes.scene2d.utils.Drawable makeRoundDrawable(
            com.badlogic.gdx.scenes.scene2d.utils.Drawable source, int size, float roundness) {
        int side = Math.max(1, size);
        TextureRegion region = regionOf(source);
        if (region != null) return new BsRoundImageDrawable(region, roundness, side);
        if (roundness <= 0f) return source;              // 不裁圆角、又取不到贴图的：原样给

        // 取不到贴图的（九宫格这些）：一块灰的圆（老样子）
        Pixmap pix = new Pixmap(side, side, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        pix.setColor(new Color(0xDD / 255f, 0xE2 / 255f, 0xE6 / 255f, 1f));
        pix.fill();
        eraseOutsideRoundRect(pix, side, Math.max(0f, Math.min(1f, roundness)) * side / 2f);
        Texture tex = new Texture(pix);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pix.dispose();
        return new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(new TextureRegion(tex));
    }

    /**
     * 从 Drawable 里取出能直接画的贴图：{@code TextureRegionDrawable} 的 region、{@code SpriteDrawable} 的 sprite
     * （SpriteDrawable 不是 TextureRegionDrawable 的子类，可是 Sprite 就是 TextureRegion——皮肤 {@code newDrawable} 出来的就是它）。
     * 别的种类返回 null。
     */
    static TextureRegion regionOf(com.badlogic.gdx.scenes.scene2d.utils.Drawable source) {
        if (source instanceof com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable d) return d.getRegion();
        if (source instanceof com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable d) return d.getSprite();
        return null;
    }

    /**
     * 老画法（{@link BsRoundImageDrawable} 的退路，没有抗锯齿）：在 CPU 上把一块贴图裁成圆角——拉成 {@code size×size} 的位图，
     * 把圆角外头画成透明。要从贴图把像素读回 CPU（文件来的贴图每回都重新解码一遍），所以只在画不了 GPU 形状的时候用。
     * 返回的那张贴图归调用的人放。源贴图的像素得还读得到（{@code new Texture(pixmap)} 之后别把那张位图放得太早）。
     */
    static TextureRegion maskOnCpu(TextureRegion region, int size, float radius) {
        Pixmap pix = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pix.setBlending(Blending.None);
        com.badlogic.gdx.graphics.TextureData td = region.getTexture().getTextureData();
        if (!td.isPrepared()) td.prepare();
        // 铺满（同着色器那条路）：抠出来的位图是正方形的，源图不是正方形就居中裁成正方形，不拉伸
        int rw = region.getRegionWidth(), rh = region.getRegionHeight();
        int sx = region.getRegionX(), sy = region.getRegionY(), side = Math.min(rw, rh);
        sx += (rw - side) / 2;
        sy += (rh - side) / 2;
        // 文件来的贴图：consumePixmap 交出来的位图归拿的人放（disposePixmap 说要放）；以前没放，每抠一回漏一块
        Pixmap source = td.consumePixmap();
        try {
            pix.drawPixmap(source, sx, sy, side, side, 0, 0, size, size);
        } finally {
            if (td.disposePixmap()) source.dispose();
        }
        eraseOutsideRoundRect(pix, size, radius);
        Texture tex = new Texture(pix);
        tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pix.dispose();
        return new TextureRegion(tex);
    }

    /** 把圆角矩形外头的像素画成透明（硬边）：{@code radius} 取 {@code size / 2} 就是圆。 */
    static void eraseOutsideRoundRect(Pixmap pix, int size, float radius) {
        int half = size / 2;
        float r = Math.min(Math.max(0f, radius), half);
        float straight = half - r;                        // 四条直边各有多长（从中心数）
        for (int y = 0; y < size; y++) {
            float qy = Math.max(0f, Math.abs(y - half) - straight);
            for (int x = 0; x < size; x++) {
                float qx = Math.max(0f, Math.abs(x - half) - straight);
                if (qx * qx + qy * qy > r * r) pix.drawPixel(x, y, 0);
            }
        }
    }

    /**
     * 从文件读一张图、裁成圆（保留公用 API）。读不到文件（或者读的过程中出错）返回 null。
     *
     * <p>拿到的 drawable 直接用这儿读进来的那张贴图（见 {@link #makeRoundDrawable} 的"贴图归谁"）：这张贴图<b>不在这儿放</b>，
     * 归拿到的 drawable 用——2026-12-18 起如此。以前返回的那张自己在 CPU 上另抠了一张贴图，这儿的源贴图建完就放；
     * 现在要是还放，画出来是个黑圆。要放的时候：{@code ((TextureRegionDrawable) d).getRegion().getTexture().dispose()}。</p>
     */
    public static com.badlogic.gdx.scenes.scene2d.utils.Drawable makeRoundDrawableFromPath(
            String internalPath, int size) {
        Texture tex = null;
        try {
            tex = new Texture(com.badlogic.gdx.Gdx.files.internal(internalPath));
            tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            return makeRoundDrawable(
                    new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(new TextureRegion(tex)),
                    size);
        } catch (Throwable t) {
            // 没交出去的贴图才放（读文件出了错、或者建 drawable 的时候出了错）
            if (tex != null) tex.dispose();
            return null;
        }
    }

    /**
     * 全局纯色 Drawable 缓存：颜色 rgba int → 共享 Drawable。
     *
     * <p>所有 2×2 纯色块（hover 背景、分隔线、区间填充、斑马纹等）走这里。
     * 相同颜色返回同一个 Drawable 实例，纹理只创建一次，永不释放（全进程共享，
     * 颜色总数有限，内存占用可忽略：每个 2×2 RGBA = 16 字节像素）。</p>
     *
     * <p>调用方约定：只用于 setBackground 等只读场景，不得 dispose 返回的 Drawable
     * （它是全局共享的）。需要独立生命周期的调用方用 {@link #drawableOfUncached(Color)}。</p>
     */
    private static final ObjectMap<Integer, com.badlogic.gdx.scenes.scene2d.utils.Drawable> SOLID_CACHE = new ObjectMap<>();

    /**
     * 取一个纯色 Drawable（Pixmap 2×2 染色）。<b>默认走全局缓存</b>：相同颜色返回同一实例，
     * 不会重复创建 Texture。用于 setBackground 等只读场景；返回的 Drawable <b>不得 dispose</b>。
     *
     * <p>比 {@code skin.newDrawable("white", color)} 更可靠——不依赖 skin 里 "white" drawable 的类型，
     * 也不会踩 NinePatch 切边坑。比每次 new Pixmap+Texture 节省 GPU 内存与 GC。</p>
     *
     * <p>需要自行管理生命周期（如浮层 close 时释放）的调用方用 {@link #drawableOfUncached(Color)}。</p>
     */
    public static com.badlogic.gdx.scenes.scene2d.utils.Drawable drawableOf(Color color) {
        int key = colorKey(color);
        com.badlogic.gdx.scenes.scene2d.utils.Drawable cached = SOLID_CACHE.get(key);
        if (cached != null) return cached;
        com.badlogic.gdx.scenes.scene2d.utils.Drawable d = new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
                new TextureRegion(solidTexture(color)));
        SOLID_CACHE.put(key, d);
        return d;
    }

    /**
     * 取一个纯色 Drawable，<b>不走缓存</b>：每次新建独立的 Texture + Drawable，调用方自行 dispose。
     *
     * <p>用于需要独立生命周期管理的场景（如临时浮层、动态色板，关闭时统一释放 Texture）。
     * 调用方可通过 {@code ((TextureRegionDrawable)d).getRegion().getTexture().dispose()} 释放底层纹理。</p>
     *
     * <p>常规场景（setBackground 等只读）应优先用 {@link #drawableOf(Color)} 走缓存。</p>
     */
    public static com.badlogic.gdx.scenes.scene2d.utils.Drawable drawableOfUncached(Color color) {
        return new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
                new TextureRegion(solidTexture(color)));
    }

    /** Color → rgba packed int（用作缓存 key，避免按对象引用比较导致 new Color 同色不命中）。 */
    private static int colorKey(Color c) {
        int r = Math.round(c.r * 255) & 0xFF;
        int g = Math.round(c.g * 255) & 0xFF;
        int b = Math.round(c.b * 255) & 0xFF;
        int a = Math.round(c.a * 255) & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * 用指定颜色构造一个纯色 2×2 Texture（Pixmap 染色），返回给调用方自行 dispose。
     * <p>用于需要生命周期管理（如浮层 close 时统一释放）的场景；{@link #drawableOf} 是对本方法的简单包装。</p>
     */
    public static Texture solidTexture(Color color) {
        Pixmap pix = new Pixmap(2, 2, Pixmap.Format.RGBA8888);
        pix.setColor(color);
        pix.fill();
        Texture tex = new Texture(pix);
        pix.dispose();
        return tex;
    }
}
