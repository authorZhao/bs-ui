# 用代码建皮肤：自定义初始化 + TTF 增量字体

**[English](./custom-skin-from-code-en.md)** | 中文

这是**真实项目推荐的做法**：不加载烘焙好的皮肤文件，自己写代码初始化皮肤；字体从一份 TTF **按需增量**生成，不用给字符表。
gdx-md 是这么做的，bs-ui 自己的 `BsControlsLauncher` / `BsSkinLauncher` 两个演示启动器也是（2026-12-16 改过来的）。

> 2026-12-16 晚起这套皮肤库里有现成的：**`BsCodeSkin`**（下面 `MySkin` 的库版本）。还可以**不给字体**——网页上用浏览器字体，
> Web 包不带字体文件、也不带 freetype.js，见 [web-fonts.md](./web-fonts.md)。

- [和 `BsUI.init()` 的区别](#和-bsuiinit-的区别)
- [完整的 demo](#完整的-demo)
- [逐段说明](#逐段说明)
- [常见问题](#常见问题)
- [`assets-skin` 模块还要不要](#assets-skin-模块还要不要)

---

## 和 `BsUI.init()` 的区别

`BsUI.init()` 走的是"加载烘焙好的皮肤文件"那条路：读三套 `json` + `atlas` + `png`，字体是烘焙时生成的位图字体。
这条路还留着，给手里有 JSON 皮肤文件的项目用；本仓库的六个演示 2026-12-16 起全改成代码建皮肤了。两条路的差别：

| | `BsUI.init()`（加载皮肤文件） | 用代码建（这篇） |
|---|---|---|
| 需要 `bs-assets-skin` 里的什么 | 整个模块：三套 json / atlas / png、位图字体、TTF | **只要那份 TTF**；用自己的字体连它也不要 |
| 字体 | 位图字体，字符集在烘焙的时候就定了 | FreeType **增量**：用到哪个字才生成哪个，不用字符表 |
| 启动 | 读 json、加载图集 | 程序化生成样式；三套皮肤连头一批字大约 1 秒（本机实测） |
| 定制 | 改 json | 改代码：自己的 `Skin` 子类，样式想加就加 |
| 依赖 | `bs-assets-skin` | 桌面端要 freetype 的 natives（见下面「常见问题」）；网页上用浏览器字体的话连字体文件和 freetype.js 都不要（[web-fonts.md](./web-fonts.md)） |

两条路**别混用**：`BsUI.init()` 会把烘焙的三套按 `bs-light` / `bs-dark` / `bs-admin` 登记进去，和你自己登记的撞名。

## 完整的 demo

三个文件，抄下来就能跑。它们在仓库里是真有的：`MySkin` 和 `CodeSkinDemoApp` 在 `demo` 模块，`CodeSkinLauncher` 在 `lwjgl3` 模块。
（`CodeSkinDemoApp` 12-16 晚起直接用库里的 `BsCodeSkin`；`MySkin` 留在这儿当手写版的例子，另外几个老演示也还在用它。）

```bash
./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher

# 用系统里的字体（本地的），不用 bs-ui 自带的那份
./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.CodeSkinLauncher -Ddemo.font=C:/Windows/Fonts/msyh.ttc

# 不给字体、连字体文件都不读（系统字体，Java2D 画）；网页上同一个应用换成浏览器字体：./gradlew :teavm:buildWebFont -Pdemo=codeskin
./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher
```

出来一个小窗口：一个登录表单、两个按钮、一个"深色主题"的开关——拨一下就换皮肤、重建界面。

### 1. 皮肤：`MySkin.java`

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

### 2. 应用：`CodeSkinDemoApp.java`

> 2026-12-16 晚起这个演示用的是库里现成的 `BsCodeSkin`（下面这一段就是它的手写版，多了"不给字体"那条路）：
> `BsCodeSkin.build(主题, ttf)` 同 `MySkin.build`，`BsCodeSkin.build(主题)` 不给字体——网页上就是浏览器字体，
> Web 包不带字体文件，见 [web-fonts.md](./web-fonts.md)。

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

### 3. 启动器：`CodeSkinLauncher.java`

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

## 逐段说明

### 字体：`BsFonts.incremental(ttf, size)`

```java
BitmapFont font = BsFonts.incremental(ttf, 18);      // 就这一下，不用字符表
```

- **增量**：启动只烘焙 libGDX 的缺省字符集（ASCII 加几个常用的），汉字这些**头一回画到才生成**、进贴图页。所以不用给字符表，启动也不慢。
- **本地字体、随包字体都行**：`Gdx.files.internal("fonts/MyFont.ttf")` 或者 `Gdx.files.absolute("C:/Windows/Fonts/msyh.ttc")`。
  `.ttc` 字体集合缺省用第 0 个面；要别的面用另一个重载：`BsFonts.incremental(new FreeTypeFontGenerator(file, 面号), parameter)`。
- 要调参数（描边、颜色、字符集……）也用那个重载：自己建 `FreeTypeFontParameter`，`size`、`borderWidth` 这些照 libGDX 的写，
  `BsFonts.incremental(generator, parameter)` 只替你把 `incremental` 打开、`kerning` 关上。
- **两条规矩** `BsFonts` 替你守着：生成完 generator 不能放（往后遇到没烘焙的字还要用它——它跟着字体走，`font.dispose()` 的时候才放）；
  字距调整要关（增量字体每加一个新字形，libGDX 都让它和已有字形两两算一遍字距，中文几千个字就是几百万次调用，越往后越卡）。
- 没有显卡的地方（无头自检）别调：烘焙要贴图。

### 皮肤：`MySkin.build(theme, ttf)`

```java
MySkin skin = new MySkin();
BitmapFont base = font(ttf, DEFAULT_SIZE);
skin.addFont("default", base);      // add("default", font, BitmapFont.class)
skin.addFont("font", base);
for (…) skin.addFont("font-" + SIZE_KEYS[i], font(ttf, SIZE_PX[i]));      // font-xs … font-xxl
BsSkinFactory.augmentWithBsStyles(skin, theme);
```

- **字体要先放进皮肤，再调 `augmentWithBsStyles`**：它生成小号 / 大号的变体样式时，皮肤里已经有对应档的字体就直接用真字号，
  没有就拿 default 字体凑合。
- 名字是约定好的，别改：`default`、`font`、`font-xs` / `sm` / `md` / `lg` / `xl` / `xxl`。六档不全要也行，少的那档组件会退回 default。
- **`augmentWithBsStyles` 做的事**：把 90 多个组件的样式全部程序化生成（圆角、开关、滑块这些是 GPU 距离场画的，不用一张图），
  再把主题的颜色登记进皮肤（`skin.getColor("bs-text-primary")`、`"bs-bg-body"`……）。所以这套皮肤**不需要任何图片资源**。
- **`MySkin` 只是 `Skin` 的一个子类**，为的是把 `dispose()` 改对（见下面）。不想继承也行：`new Skin()` 照上面的顺序放字体、调 `augmentWithBsStyles`，
  释放的时候自己记得先把字体摘出去。
- **加自己的样式**：`build` 完了以后照常 `skin.add("my-style", style, Label.LabelStyle.class)`。
- **加自己的字体**：`skin.addFont("font-big-num", MySkin.font(ttf, 64))`——两个大屏演示的大数字、标题字体就是这么来的。
  `addFont` 是公开的：皮肤放的时候会把它一起摘出去，不会连带放掉别的主题还在用的字体。

### 登记、取用、切主题

```java
BsUI.registerTheme(name, theme, skin);       // 最先登记的那套自动成为当前主题
BsUI.setTheme(theme);                        // 或按名字 setTheme("bs-dark")
Skin skin = BsUI.getSkin();                  // 组件照常从这儿拿，别的都不用改
```

- 主题名随你起；内置主题的 `theme.name()` 是 `bs-light` / `bs-dark` / `bs-admin`。没登记的主题就不存在，用户切不过去。
- **切主题要重建界面**：皮肤换了，旧界面上的 actor 还指着旧皮肤那批样式。`BsUI.get().addOnThemeChangeListener(...)` 里 `setScreen(...)`，
  记得套一层 `Gdx.app.postRunnable`（别在控件自己的事件回调里当场拆台）。
- Stage 用 `BsUI.newStage(viewport)` 建：批处理器是 `BsQuadBatch`，圆角这些才走 GPU 画。

### 释放：顺序不能乱

```java
for (Skin s : BsUI.registeredSkins()) s.dispose();   // ① 皮肤
MySkin.disposeFonts();                               // ② 字体
BsUI.dispose();                                      // ③ 全局状态
```

- **先皮肤、后字体**：几套皮肤共用同一批字体。libGDX 的 `Skin.dispose()` 会把它里面的 Disposable 全放掉，
  所以 `MySkin.dispose()` 先把字体从自己身上摘出去再放皮肤——不摘的话放了第一套皮肤，别的主题还在用的字体也跟着没了。
- 皮肤自己的小纹理（圆角九宫格、勾选框、箭头那些）包在 Drawable 里头，`Skin.dispose()` 只放实现了 Disposable 的，
  所以 `MySkin.dispose()` 里多一句 `BsSkinFactory.disposeSkinTextures(this)`。
- generator 不用管：它跟着字体走。

### 自己的项目里怎么放

```groovy
dependencies {
    implementation 'cn.pingyuanren:bs-ui-core:<版本>'
    // 桌面端 freetype 的 natives（core 带的是 gdx-freetype 本身，natives 要自己加）
    implementation 'com.badlogicgames.gdx:gdx-freetype-platform:1.14.2:natives-desktop'
}
```

直接用库里的 `BsCodeSkin`（`build(主题, ttf)` 同 `MySkin.build`）；想自己攥一份就照 `MySkin` 抄、改个名。
真实项目里字体往往不止一个来源（正文用系统的、代码用随包的等），
那就把 `font(ttf, size)` 的缓存键换成"来源 + 字号"——gdx-md 的 `MdSkin.font(face, px, markupEnabled)` 就是这么干的。

## 常见问题

| 现象 | 多半是 |
|------|--------|
| 中文是方块或者空白 | 没走 `BsFonts.incremental`：用了 `new BitmapFont()`，或者 FreeType 参数里 `incremental` 没打开 |
| 启动报 FreeType 的原生库找不到（`UnsatisfiedLinkError` / `Couldn't load shared library`） | 桌面端没加 `gdx-freetype-platform:natives-desktop` |
| `BsUI.getSkin()` 抛 `IllegalStateException` | 还没 `registerTheme` 就取皮肤 |
| 放了一套皮肤，别的主题的字全没了 | 没先把共用的字体从皮肤里摘出去。用 `MySkin` 就没这事；自己继承 `Skin` 的话照它 `dispose()` 的写法来 |
| 切完主题界面是花的 / 空的 | 没重建界面（见「登记、取用、切主题」） |
| 自己登记的 `bs-dark` 被 `BsUI.init()` 的覆盖了 | 两条路混用了。用代码建就别调 `BsUI.init()` |
| 带 `assets.pak` 的程序一启动报找不到 TTF（`File not found: …/LXGWWenKaiScreen.ttf`） | 资源包没把 TTF 收进去：`PakPacker` 缺省跳过 `.ttf`，皮肤用代码建的时候要带 `-ttf` 开关打包 |
| 网页上想不带字体文件（省几十 MB） | 用浏览器字体：`BsJsGlyphRasterizer.register()` + `BsCodeSkin.build(主题)`，见 [web-fonts.md](./web-fonts.md) |
| 高分屏上字发虚 | 字号是实际像素。界面有缩放的话，字号要按比例换算以后再生成 |

## `assets-skin` 模块还要不要

- **走这条路的时候**，`bs-assets-skin` 里真正用到的只有那份 TTF（`cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf`，霞鹜文楷屏幕版）。
  用自己的字体的话，这个模块整个不用引。
- 所以这个模块**留着**（2026-12-16 定的）：TTF 在这儿；`BsUI.init()` 那条路还要它的烘焙皮肤（仓库里的演示已经不用了，资源包里暂时还带着）。
- **带资源包（`assets.pak`）的程序注意**：打包工具 `PakPacker` 缺省跳过 `.ttf`（以前运行期只用烘焙好的位图字体）。皮肤用代码建的时候
  运行期要读 TTF，打包时得带 `-ttf` 开关，不然程序一启动就报找不到字体——bs-ui 自己的可执行 jar 2026-12-16 起带上了
  （见 [pak-consumer-guide.md](./pak-consumer-guide.md)）。Web 线上包（`:teavm:releasePak`）2026-12-17 起改走浏览器字体，不带 TTF 了。
- `bs-assets-icons` / `bs-assets-emoji` 和皮肤无关，是图标和 emoji 的图集（`BsIcon`、`BsIconLabel` 这些要用），按需引。
