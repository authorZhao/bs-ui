# 不给字体：平台字体与网页字体（Web 包不带字体文件）

**[English](./web-fonts-en.md)** | 中文

皮肤可以**不带任何字体文件**：字形交给平台的"光栅器"现画，用到哪个字才生成。网页上是浏览器 Canvas 画、系统字体栈出字——
Web 包里不用放 TTF、不用放烘焙好的位图字体，也不用放 freetype.js。搬自 gdx-md 的 Web 版（2026-11-30 做的，12-16 下沉到 bs-ui）。

- [省了多少](#省了多少)
- [怎么用：三步](#怎么用三步)（放服务器上的发布包 `releasePak` 也在这一节）
- [不给字体时字体从哪儿来](#不给字体时字体从哪儿来)
- [公开的 API](#公开的-api)
- [网页那个光栅器：`BsJsGlyphRasterizer`](#网页那个光栅器bsjsglyphrasterizer)
- [桌面上](#桌面上)
- [别的工程怎么接](#别的工程怎么接)
- [验过什么、没验什么](#验过什么没验什么)
- [常见问题](#常见问题)

---

## 省了多少

bs-ui 自己的网页演示，同一台开发机上量的（2026-12-16，`teavm/build/dist/webapp` 整个目录的字节数）：

| | `:teavm:buildRelease`（TTF + freetype.js） | `:teavm:buildWebFont`（浏览器字体） |
|---|---:|---:|
| 总共 | 82,890,413 | **8,819,276** |
| 其中字体文件（TTF） | 52,862,730 | 0 |
| 其中烘焙的位图字体（`font-*.fnt` / `.png`） | 18,756,964 | 0 |
| 其中 freetype.js | 1,091,924 | 0 |
| 其中 app.wasm | 1,896,324 | 745,955 |
| 其中 emoji + icons 图集 | 6,707,858 | 6,707,858 |

- 左边那列是改动之前的 `master`（`6914ad8`），右边是现在。两边跑的**不是同一个演示应用**（左边是整套控件演示，右边是「用代码建皮肤」那个小窗口），
  所以 wasm 那一行不能当成"变小了"——省下来的全在字体和 freetype.js 上。
- 左边有约 28 MB 来自开发机上一份没进仓库的本地字体目录（`teavm` 模块把根 `assets/` 整个当资源带进去了，同名的文件还盖掉了仓库里的）。
  **干净检出**上按文件加起来左边约 55.7 MB（这个数是加出来的，不是另跑一回量的）。
- 右边剩的 8.8 MB 里，emoji 和 icons 的图集占 6.7 MB——演示界面并不用它们，是 `TeaVMBuilder` 照单拷的。自己的工程按需带，不带就是 **2.1 MB**
  （wasm 0.75 + 两个脚本 0.23 + 启动图、翻译包这些零头）。
- **发布包**（`:teavm:releasePak`，2026-12-17 起）只带用得上的，带什么跟着演示走（`-Pdemo=`，见下一节）：
  - **皮肤 / 主题演示**（缺省）约 **4.9 MB**：wasm 3.3（加密的——演示台把 90 多个组件全用上了）+ 图标集 1.12 + 3 张样例图 0.32 + 两个脚本 0.23 + 词表这些零头；
  - **Windows 设置**（`-Pdemo=winsettings`）约 **6.9 MB**，其中彩色 emoji 图集 5.2 MB；不带图集（`-PdemoEmoji=off`）约 1.7 MB，但图标大半没了；
  - **「用代码建皮肤」的最小示例**（`-Pdemo=codeskin`，登录表单）约 **1.1 MB**——wasm 0.78 + 两个脚本 0.23 + `assets.pak` 0.06 + 启动图、页面、`loader.js`。
- 上面表里右边那列（散装的 8.8 MB）是 12-16 拿最小示例那个应用量的。散装版会把仓库里的图集、样例图全拷上（约 7.8 MB），换哪个演示都小不了：
  Windows 设置 9.5 MB（量的），皮肤演示约 11.4 MB（按文件加出来的，没另跑一回）。要小就用发布包。

## 怎么用：三步

```java
// ① 网页启动器里登记：字由浏览器画
BsJsGlyphRasterizer.register();          // = BsFonts.setPlatformRasterizer(new BsJsGlyphRasterizer())

// ② 应用里照常建皮肤，只是不给字体
BsUI.registerTheme("dark", BsDarkTheme.INSTANCE, BsCodeSkin.build(BsDarkTheme.INSTANCE));
```

```java
// ③ 打包的时候：皮肤目录别带（TTF 和烘焙的皮肤都用不着），freetype.js 别带
AssetFileHandle handle = new AssetFileHandle("cn/pingyuanren/bs/ui/skin/", FileType.Classpath);
handle.filter = file -> false;                                       // 这个目录整个不要
webBackend.setScriptFilter(file -> !file.endsWith("freetype.js"));    // 启动器里也别再 loadScript("freetype.js")
```

演示：`./gradlew :teavm:buildWebFont`（产出 `teavm/build/dist/webapp`），`./gradlew :teavm:runWebFont` 起 Jetty 边看边改
（`-PjettyPort=8099` 换端口），带源码映射的调试版是 `buildWebFontDebug` / `runWebFontDebug`。

**跑哪个演示**（2026-12-17）：`-Pdemo=` 选，缺省 `skin`。

| `-Pdemo=` | 应用（和桌面上是同一个） | 窗口 | 入口（`teavm` 模块） |
|---|---|---|---|
| `skin`（缺省） | `BsSkinApp`：皮肤 / 主题演示 | 1280×800 | `BsWebFontLauncher` |
| `winsettings` | `WinSettingsApp`：Windows 设置复刻 | 1100×720 | `WinSettingsWebFontLauncher` |
| `codeskin` | `CodeSkinDemoApp`：「用代码建皮肤」的最小示例，登录表单（[custom-skin-from-code.md](./custom-skin-from-code.md)） | 720×520 | `CodeSkinWebFontLauncher` |

要长期换，改 `teavm/build.gradle` 里 `demo` 那一行的默认值。三个入口都是十几行，公共部分在 `WebLaunch`；别的工程不用 TTF 的时候把
`BsWebFontLauncher`、`WebLaunch`、`BsJsGlyphRasterizer` 当样板抄。演示里的 `MySkin.build(主题, ttf)` 在网页字体版上走平台字体
（`MySkin.font`：登记了平台光栅器就不碰 TTF），所以这几个演示应用一行不用改。

**放到服务器上用发布包**（2026-12-17，照 java-decompile / cube-rubik 的做法）：

```bash
./gradlew :teavm:releasePak                      # → teavm/build/dist/webapp，缺省皮肤 / 主题演示，约 4.9 MB：
                                                #   资源全在一个加密的 assets.pak 里（词表 + 图标集 + 3 张样例图 + libGDX 自带的着色器和默认字体，20 项、1.3 MB）；
                                                #   皮肤（TTF 和烘焙的位图字体）不带；app.wasm 整体加密，页面里的 loader.js 在浏览器里解开再编译
./gradlew :teavm:releasePak -Pdemo=winsettings   # Windows 设置，约 6.9 MB（彩色 emoji 图集 5.2 MB；
                                                #   加 -PdemoEmoji=off 不带它 → 约 1.7 MB，但左栏和列表里的图标大半没了）
./gradlew :teavm:releasePak -Pdemo=codeskin      # 最小示例，约 1.1 MB（资源只有词表）
./gradlew :teavm:releasePak -PwasmCrypt=off      # 不加密 wasm（排查用）
./gradlew :teavm:serve -Pdir=<目录>              # 起 Jetty 看一份现成的 webapp 目录，不重新出包
```

三个演示共用这一个产物目录：出了哪个就是哪个，换演示要重新出（出好的先拷走）。每个演示往 pak 里带什么，清单在 `teavm/build.gradle` 的 `packResources` 上头。

放上去就是一堆静态文件：`index.html`、`app.wasm`、`loader.js`、`wasm-gc-runtime.min.js`、`scripts/`、`assets/`（pak + 启动图）。
页面地址要以 `/` 结尾或者叫 `index.html`；`loader.js` 不能丢（没有它 wasm 解不开）。加密是**混淆级**的：pak 的 key 在 wasm 里，
wasm 的 key 在 `loader.js` 里（和 bs-res 的 `PakKeys` / `WasmEncrypter` 是同一把），挡不住有意去扒。
别的工程照 java-decompile 的 teavm 模块抄（它有自己的密钥类，写法一样）。

## 不给字体时字体从哪儿来

`BsCodeSkin.build(主题)` 不给字体 → 走 `BsFonts.platformFonts()`，按这个次序定，**定了就不再变**：

1. 登记过的平台光栅器，并且它 `available()`（网页上 = 浏览器字体，**不带字体文件**）；
2. 不然：bs-ui 自带的那份 TTF（`cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf`，要 `bs-assets-skin` 在 classpath 上）——
   **桌面上一直就是这个**，没登记光栅器的工程行为不变；
3. 再不然：libGDX 的默认字体（只有英文）。

实际用的是哪个：`BsFonts.platformFonts().name()`。

## 公开的 API

都在 `cn.pingyuanren.bs.ui` 和 `cn.pingyuanren.bs.ui.font`（`bs-ui-core`，0.4.16 起）。只加没改，已有的用法一个字不用动。

```java
package cn.pingyuanren.bs.ui.font;

// 字体样式：一个"族"加字重、斜不斜体
public record BsFontStyle(String family, int weight, boolean italic) {
    public static final String SANS = "sans", SERIF = "serif", MONO = "mono";
    public static final int NORMAL = 400, BOLD = 700;
    public static final BsFontStyle DEFAULT = new BsFontStyle(SANS, NORMAL, false);
    public BsFontStyle(String family)                                   // 常规、不斜
    public BsFontStyle(String family, int weight)                       // 不斜
    public boolean bold()                                               // 600 起算粗
}

// 字形光栅器（平台 SPI）：把码点画成位图 + 度量
public interface BsGlyphRasterizer {
    String name();                                                      // 描述（日志 / 界面用）
    default boolean available()                                         // 能不能显示常用汉字；false = 调用方退回字体文件
    default BsGlyphRasterizer forStyle(BsFontStyle style)               // 换一个样式的光栅器；给不出返回 null
    Metrics metrics(int px);
    Raster rasterize(int codePoint, int px);                            // null = 没有字形；pixmap 为 null = 空白字符
    record Metrics(float ascent, float descent, float lineHeight, float capHeight, float xHeight, float spaceAdvance) {}
    record Raster(Pixmap pixmap, int left, int top, int advance) {}     // 位图行 0 = 字形顶；left / top 同 FreeType 的 bitmap_left / bitmap_top
}

// 字体来源：按字号给字体
@FunctionalInterface
public interface BsFontSource {
    BitmapFont font(int px);
    default String name()                                               // 描述
}

// 字形懒生成的 BitmapFontData（光栅字体的数据）
public final class BsRasterFontData extends BitmapFont.BitmapFontData implements Disposable {
    public BsRasterFontData(BsGlyphRasterizer rasterizer, int px);
    public BsGlyphRasterizer rasterizer();
    public int px();
    public Array<TextureRegion> regions();                              // 给 BitmapFont 构造用
    public Glyph getGlyph(char ch);                                     // 第一次画到才光栅化、进贴图页
    public boolean hasGlyph(char ch);                                   // 有没有字形；不建纹理
    public void dispose();                                              // 放打包器；走 BsFonts.dispose(font) 一起放
}
```

```java
package cn.pingyuanren.bs.ui;

public final class BsFonts {
    public static final String BUNDLED_TTF = "cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf";

    public static BitmapFont incremental(FileHandle ttf, int size)                         // 原有：FreeType 增量
    public static BitmapFont incremental(FreeTypeFontGenerator generator, FreeTypeFontParameter p)   // 原有

    public static BitmapFont raster(BsGlyphRasterizer rasterizer, int px)                  // 光栅字体：用到哪个字才生成
    public static void dispose(BitmapFont font)                                           // 放字体（光栅的连页位图一起放）

    public static void setPlatformRasterizer(BsGlyphRasterizer rasterizer)                 // 登记；传 null 取消
    public static BsGlyphRasterizer platformRasterizer()                                  // 登记过的；没登记 null
    public static BsGlyphRasterizer platformRasterizer(BsFontStyle style)                  // 某个样式的；给不出 null

    public static BsFontSource platformFonts()                                            // 不给字体时的来源（见上一节）
    public static BsFontSource fromTtf(FileHandle ttf)                                    // 同一个文件 = 同一个来源
    public static BsFontSource fromRasterizer(BsGlyphRasterizer rasterizer)               // 同一个光栅器 = 同一个来源
}

// 用代码建的皮肤：演示里的 MySkin 就是它的手写版，这个是库里现成的
public final class BsCodeSkin extends Skin {
    public static final String[] SIZE_KEYS = {"xs", "sm", "md", "lg", "xl", "xxl"};
    public static final int[] SIZE_PX = {12, 14, 18, 24, 32, 48};
    public static final int DEFAULT_SIZE = 18;

    public static BsCodeSkin build(BsTheme theme)                        // 不给字体
    public static BsCodeSkin build(BsTheme theme, FileHandle ttf)        // 一份 TTF：FreeType 按需增量
    public static BsCodeSkin build(BsTheme theme, BsFontSource source)   // 来源自己定
    public static BitmapFont font(BsFontSource source, int px)           // 共用缓存：同来源同字号只一份
    public BsCodeSkin addFont(String name, BitmapFont font)              // 往皮肤里加字体（皮肤放的时候会摘出去）
    public void dispose()                                                // 先摘字体、再放皮肤自己的小纹理
    public static void disposeFonts()                                    // 应用退出、皮肤都放完了以后调
}
```

生命周期同 [用代码建皮肤](./custom-skin-from-code.md)：先放皮肤，再放字体，最后清全局状态：

```java
for (Skin s : BsUI.registeredSkins()) s.dispose();
BsCodeSkin.disposeFonts();
BsUI.dispose();
```

自己排版、不只要皮肤里那几档字号的时候（像 gdx-md 的排版引擎那样按"字体面 + 字号"要字体）：

```java
BsGlyphRasterizer mono = BsFonts.platformRasterizer(new BsFontStyle(BsFontStyle.MONO));   // 等宽；没有这个样式返回 null
BitmapFont font = BsFonts.raster(mono, 16);                 // 之后 font.getData().markupEnabled 随你设
boolean has = ((BsRasterFontData) font.getData()).hasGlyph('中');
```

## 网页那个光栅器：`BsJsGlyphRasterizer`

在 bs-ui 仓库的 `teavm` 模块（`cn.pingyuanren.teavm.font.BsJsGlyphRasterizer`）。**这个模块没有坐标、不发到仓库**——
它只依赖 `bs-ui-core` 和 TeaVM 的 jso，别的工程用的时候把这个文件拷过去就行。

```java
public final class BsJsGlyphRasterizer implements BsGlyphRasterizer {
    public static final String STACK_SANS, STACK_MONO, STACK_SERIF;   // 三个通用族的字体栈（CSS font-family 的值）

    public BsJsGlyphRasterizer()                                   // 无衬线、常规字重、系统字体栈
    public BsJsGlyphRasterizer(String cssStack)                    // 自己的字体栈
    public BsJsGlyphRasterizer(BsFontStyle style, String cssStack)  // 样式和字体栈都自己定
    public static BsJsGlyphRasterizer register()                   // 建一个、登记成平台字体、返回
    public static String stackFor(String family)                   // 族 → 字体栈
}
```

- **画法**：`fillText` 到一张离屏 Canvas，`getImageData` 取 alpha 进 Pixmap（RGB 恒白，只让 alpha 变——线性过滤才不会把细横杠插成灰杠）。
  度量取 `measureText`：字号级用 `fontBoundingBox`，capHeight / xHeight 取 M / x 的 `actualBoundingBoxAscent`。
- **族**：`sans` / `serif` / `mono` 各有一串候选（同 CSS 的字体栈，逐个回退）。别的名字直接当 CSS 的 font-family 用——
  页面上用 `@font-face` 登记过的网页字体（文件放在站点上，浏览器自己按需取、自己缓存），写名字就能用：
  `new BsJsGlyphRasterizer("LXGW WenKai")`，或者 `forStyle(new BsFontStyle("LXGW WenKai"))`。
  **要等字体加载完再画第一帧的字**（比如在 `index.html` 里先 `document.fonts.load(...)` 再启动应用），不然头一批字是回退字体的。
- **字重、斜体**：`forStyle` 按样式换（`bold` / `italic` 是 CSS font 的那两个词）。
- **`available()`**：拿"中"和一个未分配码位（U+0378）各画一张，像素一样 = 系统没有中文字体（都是豆腐块）→ false，
  `BsFonts.platformFonts()` 就退到字体文件。只做西文界面的不用管它。
- 只认基本平面里的字（`char`），同 libGDX 的增量字体。彩色 emoji 画不了。

## 桌面上

- **不登记光栅器就是老样子**：`BsCodeSkin.build(主题)` 不给字体 → bs-ui 自带的那份 TTF（FreeType 按需增量）。
  gdx-md、cube-rubik 这些已有工程不受影响。
- 想在桌面上也不读字体文件：自己实现一个 `BsGlyphRasterizer` 登记上去。仓库里有一个演示用的 `AwtGlyphRasterizer`
  （`lwjgl3` 模块，Java2D 画、系统字体），入口 `./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher`。
  它用了 `java.desktop`，进 native-image 的包会带一串 awt 的东西——真实项目要不要这么干自己定。
- 无界面自检（藏着窗口跑几秒、核一遍光栅字体再退）：`./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher -PrasterProbe=2`，
  输出里找 `[raster] 结果：对`。核三样：皮肤里的字体是 `BsRasterFontData`；"中"和"A"的字形尺寸说得过去；
  拿这份字体往屏上画一个"中"，读回来的像素里有墨、位置同光栅器自己的像素框差不过 1 行。

## 别的工程怎么接

以一个 TeaVM 工程为例，四样东西：

1. **拷一个类**：`teavm/.../font/BsJsGlyphRasterizer.java` 原样拷进你的 `teavm` 模块。
2. **启动器里登记**、并且不要加载 freetype.js：
   ```java
   PlatformStatic.registerInstance(new TeaVmPlatform());
   BsJsGlyphRasterizer.register();
   // 不要写 config.preloadListener = assetLoader -> assetLoader.loadScript("freetype.js");
   new WebApplication(new MyGame(), config);
   ```
3. **建皮肤不给字体**：`BsCodeSkin.build(主题)`（原来写 `MySkin.build(主题, ttf)` 的地方）。
   桌面版同一个应用不用改：没登记光栅器，自然退到 TTF。
4. **打包**：皮肤目录和 freetype.js 不带（见上面第 ③ 步）。

`gdx-freetype-web` 这个依赖可以留着：皮肤那条 FreeType 的路在代码上还可达，TeaVM 编译时要能解析它；
只是运行期不走（所以不加载 freetype.js 也没事）。gdx-md 的 Web 版就是这么做的。

## 验过什么、没验什么

**验了**（2026-12-16，开发机）：

- 桌面：藏着窗口的自检过（`AwtFontLauncher -PrasterProbe`），5 处变异全红——不传贴图（画到屏上没墨）、
  光栅器报没字形（尺寸不对）、`yoffset` 漏减字体顶到基线那一截 / 正负号反（位置不对）、不给字体时不认光栅器（退成了 TTF）。
- 网页：`:teavm:buildWebFont` 的正式包（12-16 时入口跑的是最小示例 `CodeSkinDemoApp`，现在是 `-Pdemo=codeskin`）在无头 Chrome 里整个界面画出来了
  （标题、折行的说明、两个输入框、勾选框、两个按钮、开关，全是浏览器字体；中文由系统字体出）。控制台里除了 gdx-teavm 自己收摊那一下没有别的错（见下）。
- TTF 那条路：`:teavm:buildRelease` 照旧编得出；桌面上"不认光栅器"那一处变异跑的时候，皮肤就是从自带的 TTF 建起来的、界面照常出来了。

**没验**：

- 真浏览器、真显卡上没看（只在无头 Chrome + 软件渲染里验的）；高分辨率屏上的清晰度、不同系统上的字体效果没逐个看。
- `@font-face` 网页字体那条（自定义字体栈）没试；`serif` 族、粗体 / 斜体样式没在界面上看过。
- 图标 / emoji 的图集：皮肤演示要用图标集和 3 张样例图（不带：图标的位置是空的，卡片页按代码会显示「图片加载失败」——这条没试），
  Windows 设置要用彩色 emoji 和头像图集（不带会退成文字 emoji / 纯色圆，见下）。发布包按演示带，清单在 `teavm/build.gradle` 的 `packResources` 上头；
  别的界面自己看。
- 发布包 `:teavm:releasePak`（2026-12-17 验的，无头 Chrome + 软件渲染）：三个演示都起来了。
  - 皮肤 / 主题演示（缺省）：加密的 wasm 经 `loader.js` 解开编译、`PakBootstrap` 从 pak 挂上 20 个资源、首页画出来；点进「卡片」页两张样例图读出来了，
    点开带图标的模态框图标集（2078 个图标）从 pak 里加载成功；切到浅色主题界面重建，左栏照常能点。
  - Windows 设置（`-Pdemo=winsettings`）：主页和「系统」二级页正常，彩色 emoji 图标、头像都从 pak 里读出来。不带图集（`-PdemoEmoji=off`）功能不受影响，
    但左栏和列表里的图标大半没了（文字 emoji 网页字体画不出来）、头像成了纯色圆。
  - 最小示例（`-Pdemo=codeskin`）：同 12-16 那次，`PakBootstrap` 挂上 13 个资源、登录表单画出来。
  - 另外两条出包路径各点了一下：散装的 `:teavm:buildWebFont -Pdemo=winsettings`、老的 TTF 版 `:teavm:buildRelease -Pdemo=winsettings`（freetype.js 出字）都起来了。
  没验的：真浏览器、真服务器；三个包都只看了头一屏和点到的那几页，其余页面没逐页看。
- 无头 Chrome 截图收摊时会报一个 `dereferencing a null pointer`：页面还没起来就 `pagehide` 的话是 gdx-teavm 的
  `WebPreloadApplicationListener.dispose()`（`stage` 还没建，调用栈里看到的）；起来了的话是它的 `visibilitychange` 监听
  （`pagehide` 里已经把 `curListener` 置空了又去 `pause()`——这个是照调用栈和事件先后推的）。都是 gdx-teavm 收摊那一下的事，
  不是应用代码；真浏览器里关标签页的时候会不会在控制台看到，没试。

## 常见问题

| 现象 | 多半是 |
|------|--------|
| 网页上字还是从 TTF 来的（界面那行写着 `TTF …`） | 启动器没登记光栅器（`BsJsGlyphRasterizer.register()`），或者系统的中文字体没装（`available()` 为 false，退到了 TTF） |
| 退到了 TTF，可是报 FreeType 的错 / 一片空白 | 网页字体版没带字体文件和 freetype.js，系统又没有中文字体：要么带上，要么界面只用西文 |
| 网页字体版一启动报找不到 `…/LXGWWenKaiScreen.ttf` | 代码里哪处还显式给了 TTF（`build(主题, ttf)` / `BsFonts.incremental`），而皮肤目录没带 |
| 用 `@font-face` 的字体，头一批字不是它 | 字体还没加载完就画了：先 `document.fonts.load` 再启动应用 |
| 粗体不粗 | 那套皮肤里的字体是按常规字重登记的；要粗体拿 `forStyle(new BsFontStyle(BsFontStyle.SANS, BsFontStyle.BOLD))` 另建一份 |
| 中文是方块 | `available()` 那一关没过却硬用了光栅器（系统没有中文字体）；或者字体里没有这个字：基本平面里缺的字浏览器画成豆腐块，增补区的字（emoji、部分生僻字）libGDX 排文字时拆成两个代理字符、当缺字跳过（12-17 起以前是两个"坏字符"小方块） |
| 无界面自检不出来东西 | 这个模块没挂 slf4j 的实现，`log` 不出东西；自检结果是用 `System.out` 打的 |
