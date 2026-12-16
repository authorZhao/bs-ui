# Building the skin in code: custom initialization + incremental TTF fonts

English | **[中文](./custom-skin-from-code.md)**

This is **the recommended setup for real projects**: no loading of baked skin files — your own code initializes the skin;
fonts are generated **incrementally** from a single TTF, and no character set has to be provided.
gdx-md does it this way, and so do bs-ui's own demo launchers `BsControlsLauncher` / `BsSkinLauncher` (switched over on 2026-12-16).

> Since the evening of 2026-12-16 the library ships this skin ready-made: **`BsCodeSkin`** (the library version of `MySkin` below).
> It can also take **no font at all** — on the web that means browser fonts, with a web build that carries no font files and no freetype.js.
> See [web-fonts-en.md](./web-fonts-en.md).

- [How it differs from `BsUI.init()`](#how-it-differs-from-bsuiinit)
- [The complete demo](#the-complete-demo)
- [Step by step](#step-by-step)
- [Troubleshooting](#troubleshooting)
- [Do you still need the `assets-skin` module?](#do-you-still-need-the-assets-skin-module)

---

## How it differs from `BsUI.init()`

`BsUI.init()` takes the "load baked skin files" route: it reads three sets of `json` + `atlas` + `png`, and the fonts are bitmap fonts
generated when the skins were baked. That route is still there for projects that have JSON skin files in hand; since 2026-12-16 all six demos
in this repository build their skins in code. The differences:

| | `BsUI.init()` (load skin files) | Build it in code (this guide) |
|---|---|---|
| What it needs from `bs-assets-skin` | the whole module: three sets of json / atlas / png, bitmap fonts, TTF | **only the TTF**; with your own font, nothing |
| Fonts | bitmap fonts; the character set was fixed at baking time | FreeType **incremental**: a glyph is generated the first time it is drawn; no character set |
| Startup | reads json, loads atlases | generates the styles programmatically; three skins take about 1 second including the first glyphs (measured here) |
| Customization | edit the json | edit code: your own `Skin` subclass, add whatever styles you like |
| Dependencies | `bs-assets-skin` | on the desktop, the freetype natives (see "Troubleshooting"); with browser fonts on the web, neither font files nor freetype.js ([web-fonts-en.md](./web-fonts-en.md)) |

Do not **mix the two**: `BsUI.init()` registers the baked skins under `bs-light` / `bs-dark` / `bs-admin`, which clashes with names of your own.

## The complete demo

Three files you can copy and run. They really exist in the repository: `MySkin` and `CodeSkinDemoApp` in the `demo` module,
`CodeSkinLauncher` in the `lwjgl3` module. (`CodeSkinDemoApp` uses the library's `BsCodeSkin` directly since the evening of 2026-12-16;
`MySkin` stays here as the hand-written example and is still used by the older demos.)

```bash
./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher

# use a font installed on the system (a local file) instead of the one bundled with bs-ui
./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher -Ddemo.font=C:/Windows/Fonts/msyh.ttc

# no font at all — not even a font file (system fonts, drawn with Java2D); the same app on the web uses browser fonts: ./gradlew :teavm:buildWebFont -Pdemo=codeskin
./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher
```

You get a small window with a login form, two buttons and a "dark theme" switch — flip it and the skin is swapped and the UI rebuilt.

> The three listings below are the actual source files from the repository, copied verbatim — only their license headers are left out. The comments in them are in Chinese.

### 1. The skin: `MySkin.java`

```java
package cn.pingyuanren.bs.game;

import cn.pingyuanren.bs.ui.BsFonts;
import cn.pingyuanren.bs.ui.BsSkinFactory;
import cn.pingyuanren.bs.ui.BsTheme;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用代码建出来的皮肤（2026-12-16，照 gdx-md 的 {@code MdSkin}）：不调 {@code BsUI.init()}、不加载烘焙好的皮肤文件，
 * 字体从一份 TTF <b>按需增量</b>生成，样式由 {@link BsSkinFactory#augmentWithBsStyles} 程序化生成。
 * 真实项目里照这个类写自己的就行，名字随便起。
 *
 * <p>三步：</p>
 * <pre>{@code
 * FileHandle ttf = Gdx.files.internal("my-font.ttf");          // 自己的字体：随包带的、系统里的都行，不用给字符集
 * BsUI.registerTheme("dark", BsDarkTheme.INSTANCE, MySkin.build(BsDarkTheme.INSTANCE, ttf));
 * BsUI.setTheme("dark");
 * Skin skin = BsUI.getSkin();                                    // 组件照常从这儿拿
 * }</pre>
 *
 * <p>字体是<b>几套皮肤共用</b>的（{@link #font}：同一个字号只生成一份），所以皮肤放的时候要先把字体从自己身上摘出去
 * （{@link #dispose()}），字体留到最后由应用统一放（{@link #disposeFonts()}）。</p>
 *
 * <p>增量字体（{@link BsFonts#incremental}）：启动只烘焙缺省字符集（ASCII 加几个常用的），汉字这些头一回画到才生成——
 * 所以不用给字符表，启动也不慢。generator 跟着字体走，{@code font.dispose()} 的时候才放。</p>
 *
 * <p>网页字体版上（Web 启动器登记了平台光栅器：字由浏览器画，不带字体文件和 freetype.js）{@code ttf} 给不给都走平台字体，
 * 所以用这个类的演示应用在 {@code :teavm:buildWebFont} / {@code :teavm:releasePak} 里不用改，见 {@link #font}。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public final class MySkin extends Skin {

    /** 尺寸档 → 字号。皮肤里放的是 {@code default} / {@code font} / {@code font-xs} … {@code font-xxl}，组件按档取。 */
    public static final String[] SIZE_KEYS = {"xs", "sm", "md", "lg", "xl", "xxl"};
    public static final int[] SIZE_PX = {12, 14, 18, 24, 32, 48};

    /** default 字体的字号。 */
    public static final int DEFAULT_SIZE = 18;

    /** 字体缓存：{@code 字体文件:字号} → 字体。几套皮肤共用，应用退出时 {@link #disposeFonts()} 放。 */
    private static final Map<String, BitmapFont> FONTS = new HashMap<>();

    /** 这份皮肤里放进去的字体叫什么（都是缓存里共用的实例，释放皮肤的时候要先把它们摘出去）。 */
    private final List<String> fontKeys = new ArrayList<>();

    private MySkin() {
        super();
    }

    /** 建一套主题的皮肤：default + 六档尺寸的增量字体 + bs-ui 的程序化样式。 */
    public static MySkin build(BsTheme theme, FileHandle ttf) {
        MySkin skin = new MySkin();
        BitmapFont base = font(ttf, DEFAULT_SIZE);
        skin.addFont("default", base);
        skin.addFont("font", base);
        for (int i = 0; i < SIZE_KEYS.length; i++) {
            skin.addFont("font-" + SIZE_KEYS[i], font(ttf, SIZE_PX[i]));
        }
        BsSkinFactory.augmentWithBsStyles(skin, theme);
        return skin;
    }

    /**
     * 某个字号的字体：第一次要的时候才生成，以后都给同一份。给了 TTF 就从它增量生成；<b>不给</b>（null），或者启动器登记了
     * 平台光栅器（{@link BsFonts#platformRasterizer()}：网页字体版，字由浏览器画，包里不带字体文件和 freetype.js），
     * 就走平台字体（{@link BsFonts#platformFonts()}）——这时候给了 TTF 也不用，所以演示应用在网页字体版上不用改。
     */
    public static BitmapFont font(FileHandle ttf, int size) {
        boolean platform = ttf == null || BsFonts.platformRasterizer() != null;
        return FONTS.computeIfAbsent((platform ? "platform" : ttf.path()) + ":" + size,
                key -> platform ? BsFonts.platformFonts().font(size) : BsFonts.incremental(ttf, size));
    }

    /**
     * 往这套皮肤里再加一个字体（比如给 KPI 大数字用的 {@code font-big-num}）。最好用 {@link #font} 从缓存里拿，
     * 这样几套皮肤共用同一份；皮肤放的时候会把它一起摘出去，不会连带放掉别的主题还在用的字体。
     */
    public MySkin addFont(String name, BitmapFont font) {
        add(name, font, BitmapFont.class);
        fontKeys.add(name);
        return this;
    }

    /**
     * 先摘掉共用的字体再放皮肤：libGDX 的 {@code Skin.dispose()} 会把它里面的 Disposable 都放掉，
     * 不摘的话一套皮肤放了，别的主题还在用的字体也跟着没了。
     */
    @Override
    public void dispose() {
        for (String key : fontKeys) {
            try {
                remove(key, BitmapFont.class);
            } catch (Throwable ignored) {
            }
        }
        // 皮肤自己的小纹理（圆角九宫格、勾选框、箭头那些）：包在 Drawable 里头，Skin.dispose() 只放实现了 Disposable 的，
        // 这些要单独放
        BsSkinFactory.disposeSkinTextures(this);
        super.dispose();
    }

    /** 放掉全部字体（应用退出、皮肤都放完了以后调）。平台字体（光栅字体）连它打包字形的那几页位图一起放。 */
    public static void disposeFonts() {
        for (BitmapFont font : FONTS.values()) {
            try {
                BsFonts.dispose(font);
            } catch (Throwable ignored) {
            }
        }
        FONTS.clear();
    }
}
```

### 2. The application: `CodeSkinDemoApp.java`

> Since the evening of 2026-12-16 this demo uses `BsCodeSkin`, the version of the skin that ships in the library (`MySkin` above is its hand-written
> form, plus the "no font" route): `BsCodeSkin.build(theme, ttf)` is the same as `MySkin.build`, `BsCodeSkin.build(theme)` gives no font — on the web
> that means browser fonts and a web build without font files. See [web-fonts-en.md](./web-fonts-en.md).

```java
package cn.pingyuanren.bs.game;

import cn.pingyuanren.bs.ui.BsButton;
import cn.pingyuanren.bs.ui.BsCheckBox;
import cn.pingyuanren.bs.ui.BsCodeSkin;
import cn.pingyuanren.bs.ui.BsDarkTheme;
import cn.pingyuanren.bs.ui.BsFonts;
import cn.pingyuanren.bs.ui.BsLightTheme;
import cn.pingyuanren.bs.ui.BsSwitch;
import cn.pingyuanren.bs.ui.BsTextField;
import cn.pingyuanren.bs.ui.BsTheme;
import cn.pingyuanren.bs.ui.BsUI;
import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

/**
 * 「用代码建皮肤」的完整示例（2026-12-16，照 gdx-md 的做法）：一个小窗口，一个登录表单，一个切主题的开关。
 *
 * <p>三样东西，缺一不可：</p>
 * <ol>
 *   <li><b>字体</b>：给一份 TTF 就从它按需增量生成（随包带的、系统里的都行，<b>不用给字符表</b>）；<b>不给</b>就用平台字体
 *       ——网页上是浏览器字体（{@code ./gradlew :teavm:buildWebFont -Pdemo=codeskin}），桌面上是 bs-ui 自带的那份、或者启动器登记的光栅器
 *       （{@code AwtFontLauncher}）。窗口第二行写着实际用的是哪个。</li>
 *   <li><b>皮肤</b>：{@link BsCodeSkin#build}——字体放进皮肤，再让 {@code BsSkinFactory.augmentWithBsStyles} 把组件样式程序化生成出来。
 *       不调 {@code BsUI.init()}，不加载烘焙好的皮肤文件。</li>
 *   <li><b>登记</b>：{@code BsUI.registerTheme(...)}。组件照常从 {@code BsUI.getSkin()} 取皮肤，别的都不用改。</li>
 * </ol>
 *
 * <p>启动：桌面 {@code ./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher}（缺省不给字体，退到 bs-ui 自带的 TTF；
 * 用系统里的字体：加 {@code -Ddemo.font=C:/Windows/Fonts/msyh.ttc}）；不给字体、连字体文件都不读：
 * {@code -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher}；网页（浏览器字体、不带字体文件）：{@code ./gradlew :teavm:buildWebFont -Pdemo=codeskin}
 * （网页包缺省跑的是皮肤 / 主题演示，{@code -Pdemo=codeskin} 才是这个最小示例）。
 * 完整讲解见 {@code docs/custom-skin-from-code.md}、{@code docs/web-fonts.md}。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public class CodeSkinDemoApp extends Game {

    /**
     * 字体文件：启动参数 {@code -Ddemo.font=<文件>} 给了，就从它按需增量生成；不给（缺省）就是 null——
     * 皮肤用平台字体（{@code BsCodeSkin.build(主题)}）。
     */
    public static final String FONT = System.getProperty("demo.font");

    /** 这次启动用的字体文件（{@link #FONT} 给了才有）；null = 不给，走平台字体。 */
    private static FileHandle ttf;

    @Override
    public void create() {
        // ① 字体：给了就用它（随包带的走 internal，本地的（带盘符 / 以 / 开头的绝对路径）走 absolute）。不给就是 null
        ttf = null;
        if (FONT != null && !FONT.isBlank()) {
            ttf = FONT.matches("^[A-Za-z]:.*|^/.*") ? Gdx.files.absolute(FONT) : Gdx.files.internal(FONT);
        }

        // ② 每套主题建一份皮肤，登记进 BsUI。最先登记的那套自动成为当前主题
        BsUI.registerTheme(BsLightTheme.INSTANCE.name(), BsLightTheme.INSTANCE, build(BsLightTheme.INSTANCE, ttf));
        BsUI.registerTheme(BsDarkTheme.INSTANCE.name(), BsDarkTheme.INSTANCE, build(BsDarkTheme.INSTANCE, ttf));

        // ③ 切主题的时候重建界面：皮肤换了，旧界面上的 actor 还指着旧皮肤那批样式
        BsUI.get().addOnThemeChangeListener(theme -> Gdx.app.postRunnable(() -> setScreen(new DemoScreen())));

        setScreen(new DemoScreen());
    }

    /** 一套主题的皮肤：给了字体文件就从它生成，不给就走平台字体。 */
    private static BsCodeSkin build(BsTheme theme, FileHandle ttf) {
        return ttf == null ? BsCodeSkin.build(theme) : BsCodeSkin.build(theme, ttf);
    }

    /** 现在字体从哪儿来（窗口上那一行说明用）。 */
    private static String fontSource(FileHandle ttf) {
        return ttf == null ? BsFonts.platformFonts().name() : "TTF " + ttf.path();
    }

    @Override
    public void dispose() {
        super.dispose();
        // 先放皮肤（共用的字体它会先从自己身上摘出去），再放字体，最后清全局状态
        for (Skin s : BsUI.registeredSkins()) s.dispose();
        BsCodeSkin.disposeFonts();
        BsUI.dispose();
    }

    /** 一屏：标题 + 登录表单 + 按钮 + 切主题的开关。每回切主题都新建一份。 */
    private final class DemoScreen implements Screen {
        private final Skin skin = BsUI.getSkin();
        private final Stage stage = BsUI.newStage(new ScreenViewport());

        DemoScreen() {
            Table root = new Table();
            root.setFillParent(true);
            root.pad(28);
            root.left().top();
            stage.addActor(root);

            root.add(new Label("用代码建的皮肤", style("font-xxl", "bs-text-primary"))).row();
            // 这一行会很长（网页字体那一串字体栈有一百多个字符）：折行、占满一栏，不然整栏被它撑宽、上面的标题都挤到右边去了
            Label about = new Label("字体：" + fontSource(ttf) + "。用到哪个字才画，不用给字符表。",
                    style("font-md", "bs-text-secondary"));
            about.setWrap(true);
            root.add(about).growX().padTop(8).row();

            // 表单：两行输入
            Table form = new Table();
            form.left();
            form.add(new Label("用户名", style("font-md", "bs-text-primary"))).padBottom(4).row();
            BsTextField user = new BsTextField("", skin);
            form.add(user).width(280).row();
            form.add(new Label("密码", style("font-md", "bs-text-primary"))).padTop(10).padBottom(4).row();
            form.add(new BsTextField("", skin)).width(280).row();
            form.add(new BsCheckBox("记住我", skin)).padTop(10).row();
            root.add(form).left().padTop(20).row();     // 这几行都靠左：上面那行说明折行以后整栏有窗口那么宽，不写 left 就居中了

            // 按钮
            Table buttons = new Table();
            buttons.add(new BsButton("确定", skin,
                    BsButton.Variant.PRIMARY, BsButton.Style.SOLID, BsButton.Size.MD)).padRight(8);
            buttons.add(new BsButton("取消", skin,
                    BsButton.Variant.SECONDARY, BsButton.Style.OUTLINE, BsButton.Size.MD));
            root.add(buttons).left().padTop(16).row();

            // 切主题：开关变了就 BsUI.setTheme，界面由上面登记的监听器重建
            BsTheme now = BsUI.currentTheme();
            BsSwitch dark = new BsSwitch(skin).setLabel("深色主题");
            dark.setChecked(now.isDark());
            dark.setOnChange(on -> {
                BsTheme next = on ? BsDarkTheme.INSTANCE : BsLightTheme.INSTANCE;
                if (next != BsUI.currentTheme()) BsUI.setTheme(next);
            });
            root.add(dark).left().padTop(20).row();

            Gdx.input.setInputProcessor(stage);
        }

        /** 一个文字样式：皮肤里某一档字体 + 皮肤里的某个颜色。 */
        private Label.LabelStyle style(String fontKey, String colorKey) {
            return new Label.LabelStyle(skin.get(fontKey, BitmapFont.class), skin.getColor(colorKey));
        }

        @Override
        public void show() {
            Gdx.input.setInputProcessor(stage);
        }

        @Override
        public void resize(int width, int height) {
            stage.getViewport().update(width, height, true);
        }

        @Override
        public void render(float delta) {
            ScreenUtils.clear(skin.getColor("bs-bg-body"), true);     // 当前主题的页面底色
            stage.act(Math.min(delta, 1 / 30f));
            stage.draw();
        }

        private boolean released;

        /** 放这一屏的 stage。换主题、退出各会调一回，只放一次。 */
        private void release() {
            if (released) return;
            released = true;
            stage.dispose();
        }

        @Override
        public void hide() {
            release();                // 换主题的时候旧界面整个不要了
        }

        @Override
        public void pause() { }

        @Override
        public void resume() { }

        @Override
        public void dispose() {
            release();
        }
    }
}
```

### 3. The launcher: `CodeSkinLauncher.java`

```java
package cn.pingyuanren.bs.test;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import cn.pingyuanren.bs.common.PlatformStatic;
import cn.pingyuanren.bs.common.impl.DeskPlatform;
import cn.pingyuanren.bs.game.CodeSkinDemoApp;

/**
 * 「用代码建皮肤」示例的启动器（见 {@link CodeSkinDemoApp}）。
 * <p>用法（IDEA）：右键 Run；或命令行
 * {@code ./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher}。
 * 用系统里的字体：加 {@code -Ddemo.font=C:/Windows/Fonts/msyh.ttc}。</p>
 * @author authorZhao
 * @since 2026-12-16
 */
public class CodeSkinLauncher {

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("bs-ui：用代码建皮肤");
        config.setWindowedMode(720, 520);
        config.useVsync(true);
        config.setSamples(4);
        PlatformStatic.registerImpl(DeskPlatform.class);
        new Lwjgl3Application(new CodeSkinDemoApp(), config);
    }
}
```

## Step by step

### Fonts: `BsFonts.incremental(ttf, size)`

```java
BitmapFont font = BsFonts.incremental(ttf, 18);      // that's all — no character set
```

- **Incremental**: at startup only libGDX's default character set is baked (ASCII plus a few common characters); Chinese characters and the like
  are generated **the first time they are drawn** and added to the texture pages. That is why no character set is needed and startup stays fast.
- **Local and bundled fonts both work**: `Gdx.files.internal("fonts/MyFont.ttf")` or `Gdx.files.absolute("C:/Windows/Fonts/msyh.ttc")`.
  A `.ttc` collection uses face 0 by default; for another face use the other overload: `BsFonts.incremental(new FreeTypeFontGenerator(file, faceIndex), parameter)`.
- To tune parameters (border, color, characters…) use that overload too: create your own `FreeTypeFontParameter` and set `size`, `borderWidth`
  and friends the libGDX way; `BsFonts.incremental(generator, parameter)` only turns `incremental` on and `kerning` off for you.
- **Two rules** that `BsFonts` enforces for you: the generator must not be disposed after generating (it is needed again for glyphs that were not
  baked yet — it is owned by the font and disposed with `font.dispose()`), and kerning must be off (every time an incremental font adds a glyph,
  libGDX computes kerning between it and every existing glyph; with a few thousand Chinese characters that is millions of calls and it gets slower
  the further you get).
- Do not call it without a GPU (headless self-checks): baking needs textures.

### The skin: `MySkin.build(theme, ttf)`

```java
MySkin skin = new MySkin();
BitmapFont base = font(ttf, DEFAULT_SIZE);
skin.addFont("default", base);      // add("default", font, BitmapFont.class)
skin.addFont("font", base);
for (…) skin.addFont("font-" + SIZE_KEYS[i], font(ttf, SIZE_PX[i]));      // font-xs … font-xxl
BsSkinFactory.augmentWithBsStyles(skin, theme);
```

- **Put the fonts into the skin before calling `augmentWithBsStyles`**: when it derives the small / large style variants it uses the real-size font
  if the skin already has that size, and falls back to the default font otherwise.
- The names are a convention, keep them: `default`, `font`, `font-xs` / `sm` / `md` / `lg` / `xl` / `xxl`. You do not need all six sizes;
  components fall back to default for a size that is missing.
- **What `augmentWithBsStyles` does**: it generates the styles of 90+ components programmatically (rounded corners, switches, sliders and so on
  are drawn on the GPU with distance fields, no images involved) and registers the theme's colors in the skin
  (`skin.getColor("bs-text-primary")`, `"bs-bg-body"`…). So this skin **needs no image assets at all**.
- **`MySkin` is just a `Skin` subclass**, so that `dispose()` can be done right (see below). You can skip the subclass: `new Skin()`, add the fonts
  in the order above, call `augmentWithBsStyles` — and remember to remove the fonts yourself when disposing.
- **Your own styles**: after `build`, simply `skin.add("my-style", style, Label.LabelStyle.class)`.
- **Your own fonts**: `skin.addFont("font-big-num", MySkin.font(ttf, 64))` — that is where the big-number and title fonts of the two dashboard demos come from.
  `addFont` is public: the skin removes such fonts together with the shared ones when it is disposed, so fonts other themes still use stay alive.

### Registering, using, switching themes

```java
BsUI.registerTheme(name, theme, skin);       // the first one registered becomes the current theme
BsUI.setTheme(theme);                        // or by name: setTheme("bs-dark")
Skin skin = BsUI.getSkin();                  // components take it from here as usual; nothing else changes
```

- Theme names are yours to choose; the built-in themes' `theme.name()` is `bs-light` / `bs-dark` / `bs-admin`. A theme that is not registered does not exist, so users cannot switch to it.
- **Rebuild the UI when the theme changes**: the skin was swapped, but the actors of the old UI still point at the old skin's styles.
  Call `setScreen(...)` from `BsUI.get().addOnThemeChangeListener(...)` and wrap it in `Gdx.app.postRunnable` (do not tear things down from
  inside a widget's own event callback).
- Create the Stage with `BsUI.newStage(viewport)`: its batch is a `BsQuadBatch`, which is what makes rounded corners render on the GPU.

### Disposal: the order matters

```java
for (Skin s : BsUI.registeredSkins()) s.dispose();   // 1. the skins
MySkin.disposeFonts();                               // 2. the fonts
BsUI.dispose();                                      // 3. the global state
```

- **Skins first, fonts last**: several skins share the same fonts. libGDX's `Skin.dispose()` disposes every Disposable it contains,
  so `MySkin.dispose()` first removes the fonts from itself and then disposes the skin — otherwise disposing the first skin would also destroy
  the fonts other themes are still using.
- The skin's own small textures (rounded nine-patches, checkboxes, arrows…) are wrapped inside Drawables, and `Skin.dispose()` only disposes
  things that implement Disposable, which is why `MySkin.dispose()` has the extra line `BsSkinFactory.disposeSkinTextures(this)`.
- Do not worry about the generators: they follow the fonts.

### In your own project

```groovy
dependencies {
    implementation 'cn.pingyuanren:bs-ui-core:<version>'
    // freetype natives for the desktop (core brings gdx-freetype itself; the natives are up to you)
    implementation 'com.badlogicgames.gdx:gdx-freetype-platform:1.14.2:natives-desktop'
}
```

Use the library's `BsCodeSkin` directly (`build(theme, ttf)` is the same as `MySkin.build`); to keep a copy of your own, copy `MySkin` and rename it.
Real projects often have more than one font source (body text from the system, code from a bundled
font…); then make the cache key of `font(ttf, size)` "source + size" — that is exactly what gdx-md's `MdSkin.font(face, px, markupEnabled)` does.

## Troubleshooting

| Symptom | Most likely |
|------|--------|
| Chinese shows as boxes or nothing | `BsFonts.incremental` was bypassed: a plain `new BitmapFont()`, or `incremental` was not turned on in the FreeType parameters |
| FreeType's native library is not found at startup (`UnsatisfiedLinkError` / `Couldn't load shared library`) | `gdx-freetype-platform:natives-desktop` is missing on the desktop |
| `BsUI.getSkin()` throws `IllegalStateException` | the skin was requested before any `registerTheme` |
| One skin was disposed and the fonts of the other themes vanished | the shared fonts were not removed from the skin first. `MySkin` takes care of it; if you subclass `Skin` yourself, follow its `dispose()` |
| The UI is garbled / empty after switching themes | the UI was not rebuilt (see "Registering, using, switching themes") |
| Your own `bs-dark` got overwritten | the two routes were mixed. Do not call `BsUI.init()` when building skins in code |
| A program with an `assets.pak` fails at startup with a missing TTF (`File not found: …/LXGWWenKaiScreen.ttf`) | the TTF is not in the pack: `PakPacker` skips `.ttf` by default; pack with the `-ttf` switch when skins are built in code |
| A web build without font files (saves tens of MB) | use browser fonts: `BsJsGlyphRasterizer.register()` + `BsCodeSkin.build(theme)`, see [web-fonts-en.md](./web-fonts-en.md) |
| Text looks blurry on a HiDPI display | the font size is in real pixels; if the UI is scaled, scale the font size before generating |

## Do you still need the `assets-skin` module?

- **On this route**, the only thing in `bs-assets-skin` that is used is the TTF (`cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf`, LXGW WenKai Screen).
  With your own font you do not need the module at all.
- So the module **stays** (decided on 2026-12-16): the TTF lives here, and the `BsUI.init()` route still needs its baked skins (the demos in this
  repository no longer use them; the resource packs still carry them for now).
- **If your program ships an `assets.pak`**: the packer `PakPacker` skips `.ttf` by default (only baked bitmap fonts used to be needed at runtime).
  With code-built skins the TTF is read at runtime, so pass the `-ttf` switch when packing — otherwise the program fails at startup with a missing font.
  bs-ui's own executable jars have passed it since 2026-12-16 (see [pak-consumer-guide.md](./pak-consumer-guide.md), Chinese).
  The web release (`:teavm:releasePak`) switched to browser fonts on 2026-12-17 and no longer carries the TTF.
- `bs-assets-icons` / `bs-assets-emoji` have nothing to do with the skin; they are the icon and emoji atlases (needed by `BsIcon`, `BsIconLabel` and friends) — add them as you need them.
