# No font files: platform fonts and web fonts (a web build without fonts)

English | **[中文](./web-fonts.md)**

A skin can ship **without any font file**: glyphs are drawn on demand by the platform's "rasterizer" — a glyph is generated the first time it is drawn.
On the web the browser's Canvas does the drawing with the system font stack, so the web build needs no TTF, no pre-baked bitmap fonts and no freetype.js.
Moved over from gdx-md's web build (built there on 2026-11-30, moved down into bs-ui on 12-16).

- [How much it saves](#how-much-it-saves)
- [How to use it: three steps](#how-to-use-it-three-steps)
- [Where fonts come from when none is given](#where-fonts-come-from-when-none-is-given)
- [Public API](#public-api)
- [The web rasterizer: `BsJsGlyphRasterizer`](#the-web-rasterizer-bsjsglyphrasterizer)
- [On the desktop](#on-the-desktop)
- [Hooking up another project](#hooking-up-another-project)
- [What was verified, what was not](#what-was-verified-what-was-not)
- [Troubleshooting](#troubleshooting)

---

## How much it saves

bs-ui's own web demo, measured on one development machine (2026-12-16, bytes of the whole `teavm/build/dist/webapp` directory):

| | `:teavm:buildRelease` (TTF + freetype.js) | `:teavm:buildWebFont` (browser fonts) |
|---|---:|---:|
| Total | 82,890,413 | **8,819,276** |
| of which font files (TTF) | 52,862,730 | 0 |
| of which pre-baked bitmap fonts (`font-*.fnt` / `.png`) | 18,756,964 | 0 |
| of which freetype.js | 1,091,924 | 0 |
| of which app.wasm | 1,896,324 | 745,955 |
| of which emoji + icon atlases | 6,707,858 | 6,707,858 |

- The left column is `master` before the change (`6914ad8`), the right column is now. The two columns run **different demo apps** (left: the full
  controls demo; right: the small "build the skin in code" window), so the wasm row is not "it got smaller" — everything saved is fonts and freetype.js.
- About 28 MB of the left column comes from a local font directory on the development machine that is not in the repository (the `teavm` module
  adds the whole root `assets/` directory as resources, and same-named files overwrite the repository's). On a **clean checkout** the left column
  adds up to about 55.7 MB (added up from file sizes, not measured by a separate run).
- Of the remaining 8.8 MB on the right, 6.7 MB are the emoji and icon atlases — the demo UI does not use them; `TeaVMBuilder` just copies them.
  In your own project leave them out if you don't need them and the build is **2.1 MB**
  (wasm 0.75 + the two scripts 0.23 + the startup logo, translation bundles and other small bits).
- The **release package** (`:teavm:releasePak`, since 2026-12-17) only takes what is used: **about 1.1 MB** — wasm 0.78 (encrypted) + the two scripts 0.23
  + `assets.pak` 0.06 + startup logo, page and `loader.js`.

## How to use it: three steps

```java
// ① In the web launcher: register — the browser draws the glyphs
BsJsGlyphRasterizer.register();          // = BsFonts.setPlatformRasterizer(new BsJsGlyphRasterizer())

// ② In the app: build the skin as usual, just without a font
BsUI.registerTheme("dark", BsDarkTheme.INSTANCE, BsCodeSkin.build(BsDarkTheme.INSTANCE));
```

```java
// ③ When packaging: leave out the skin directory (neither the TTF nor the baked skins are needed) and freetype.js
AssetFileHandle handle = new AssetFileHandle("cn/pingyuanren/bs/ui/skin/", FileType.Classpath);
handle.filter = file -> false;                                       // skip this directory entirely
webBackend.setScriptFilter(file -> !file.endsWith("freetype.js"));    // and do not loadScript("freetype.js") in the launcher either
```

Demo: `./gradlew :teavm:buildWebFont` (output in `teavm/build/dist/webapp`), `./gradlew :teavm:runWebFont` starts Jetty to look while you change things
(`-PjettyPort=8099` picks another port); the debug variants with source maps are `buildWebFontDebug` / `runWebFontDebug`.
The entry point is `BsWebFontLauncher` in the `teavm` module; the app is the same `CodeSkinDemoApp` as the desktop demo.

**Release package for a server** (2026-12-17, done the way java-decompile / cube-rubik do it):

```bash
./gradlew :teavm:releasePak                  # → teavm/build/dist/webapp, about 1.1 MB:
                                            #   every asset is in one encrypted assets.pak (translation bundles + libGDX's own shaders
                                            #   and default font, 13 entries, 61 KB); what the demo does not use is left out
                                            #   (skins, emoji / icon atlases, the root assets directory);
                                            #   app.wasm is encrypted as a whole and loader.js in the page decrypts it before compiling
./gradlew :teavm:releasePak -PwasmCrypt=off  # no wasm encryption (troubleshooting)
./gradlew :teavm:serve -Pdir=<dir>          # host an existing webapp directory with Jetty, no rebuild
```

Put on a server it is just static files: `index.html`, `app.wasm`, `loader.js`, `wasm-gc-runtime.min.js`, `scripts/`, `assets/` (the pak + startup logo).
The page address has to end with `/` or be called `index.html`; `loader.js` must not get lost (without it the wasm cannot be decrypted).
The encryption is **obfuscation-grade**: the pak key lives in the wasm, the wasm key in `loader.js` (the same key as bs-res's `PakKeys` / `WasmEncrypter`);
it stops casual copying, not someone determined. Other projects can copy java-decompile's teavm module (it has its own key class, same shape).

## Where fonts come from when none is given

`BsCodeSkin.build(theme)` without a font → `BsFonts.platformFonts()`, resolved in this order and then **fixed**:

1. the registered platform rasterizer, if it is `available()` (on the web = browser fonts, **no font files**);
2. otherwise the TTF bundled with bs-ui (`cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf`, needs `bs-assets-skin` on the classpath) —
   **this is what the desktop has always done**; projects that register no rasterizer are unchanged;
3. otherwise libGDX's default font (English only).

Which one is in use: `BsFonts.platformFonts().name()`.

## Public API

Everything lives in `cn.pingyuanren.bs.ui` and `cn.pingyuanren.bs.ui.font` (`bs-ui-core`, since 0.4.16). Additions only; existing usage is untouched.

```java
package cn.pingyuanren.bs.ui.font;

// Font style: a "family" plus weight and italic
public record BsFontStyle(String family, int weight, boolean italic) {
    public static final String SANS = "sans", SERIF = "serif", MONO = "mono";
    public static final int NORMAL = 400, BOLD = 700;
    public static final BsFontStyle DEFAULT = new BsFontStyle(SANS, NORMAL, false);
    public BsFontStyle(String family)                                   // normal weight, upright
    public BsFontStyle(String family, int weight)                       // upright
    public boolean bold()                                               // 600 and up
}

// Glyph rasterizer (platform SPI): draws code points into bitmaps + metrics
public interface BsGlyphRasterizer {
    String name();                                                      // description (logs / UI)
    default boolean available()                                         // can it show common CJK characters; false = caller falls back to a font file
    default BsGlyphRasterizer forStyle(BsFontStyle style)               // rasterizer for another style; null if unavailable
    Metrics metrics(int px);
    Raster rasterize(int codePoint, int px);                            // null = no glyph; pixmap null = whitespace character
    record Metrics(float ascent, float descent, float lineHeight, float capHeight, float xHeight, float spaceAdvance) {}
    record Raster(Pixmap pixmap, int left, int top, int advance) {}     // row 0 of the bitmap = top of the glyph; left / top as in FreeType's bitmap_left / bitmap_top
}

// Font source: hands out a font per size
@FunctionalInterface
public interface BsFontSource {
    BitmapFont font(int px);
    default String name()                                               // description
}

// Lazily generated BitmapFontData (the data of a raster font)
public final class BsRasterFontData extends BitmapFont.BitmapFontData implements Disposable {
    public BsRasterFontData(BsGlyphRasterizer rasterizer, int px);
    public BsGlyphRasterizer rasterizer();
    public int px();
    public Array<TextureRegion> regions();                              // for the BitmapFont constructor
    public Glyph getGlyph(char ch);                                     // rasterized and packed the first time it is drawn
    public boolean hasGlyph(char ch);                                   // is there a glyph; creates no texture
    public void dispose();                                              // frees the packer; use BsFonts.dispose(font) to free everything
}
```

```java
package cn.pingyuanren.bs.ui;

public final class BsFonts {
    public static final String BUNDLED_TTF = "cn/pingyuanren/bs/ui/skin/LXGWWenKaiScreen.ttf";

    public static BitmapFont incremental(FileHandle ttf, int size)                         // existing: FreeType incremental
    public static BitmapFont incremental(FreeTypeFontGenerator generator, FreeTypeFontParameter p)   // existing

    public static BitmapFont raster(BsGlyphRasterizer rasterizer, int px)                  // raster font: a glyph is made when first drawn
    public static void dispose(BitmapFont font)                                           // frees a font (raster fonts: their page bitmaps too)

    public static void setPlatformRasterizer(BsGlyphRasterizer rasterizer)                 // register; null unregisters
    public static BsGlyphRasterizer platformRasterizer()                                  // the registered one; null if none
    public static BsGlyphRasterizer platformRasterizer(BsFontStyle style)                  // for one style; null if unavailable

    public static BsFontSource platformFonts()                                            // the source used when no font is given (previous section)
    public static BsFontSource fromTtf(FileHandle ttf)                                    // same file = same source
    public static BsFontSource fromRasterizer(BsGlyphRasterizer rasterizer)               // same rasterizer = same source
}

// A skin built in code: MySkin in the demo is the hand-written version of it; this one ships in the library
public final class BsCodeSkin extends Skin {
    public static final String[] SIZE_KEYS = {"xs", "sm", "md", "lg", "xl", "xxl"};
    public static final int[] SIZE_PX = {12, 14, 18, 24, 32, 48};
    public static final int DEFAULT_SIZE = 18;

    public static BsCodeSkin build(BsTheme theme)                        // no font
    public static BsCodeSkin build(BsTheme theme, FileHandle ttf)        // one TTF: FreeType, incremental
    public static BsCodeSkin build(BsTheme theme, BsFontSource source)   // your own source
    public static BitmapFont font(BsFontSource source, int px)           // shared cache: one font per source and size
    public BsCodeSkin addFont(String name, BitmapFont font)              // add a font to the skin (removed again when the skin is disposed)
    public void dispose()                                                // removes the fonts first, then frees the skin's own small textures
    public static void disposeFonts()                                    // on exit, after all skins are disposed
}
```

The lifecycle is the same as in [Building the skin in code](./custom-skin-from-code-en.md): skins first, then fonts, then global state:

```java
for (Skin s : BsUI.registeredSkins()) s.dispose();
BsCodeSkin.disposeFonts();
BsUI.dispose();
```

Doing your own text layout and needing more than the skin's size steps (the way gdx-md's layout engine asks for a font by "face + size"):

```java
BsGlyphRasterizer mono = BsFonts.platformRasterizer(new BsFontStyle(BsFontStyle.MONO));   // monospaced; null if there is no such style
BitmapFont font = BsFonts.raster(mono, 16);                 // font.getData().markupEnabled is yours to set afterwards
boolean has = ((BsRasterFontData) font.getData()).hasGlyph('中');
```

## The web rasterizer: `BsJsGlyphRasterizer`

Lives in the `teavm` module of the bs-ui repository (`cn.pingyuanren.teavm.font.BsJsGlyphRasterizer`). **That module has no coordinates and is not
published** — the class only depends on `bs-ui-core` and TeaVM's jso, so other projects simply copy the file.

```java
public final class BsJsGlyphRasterizer implements BsGlyphRasterizer {
    public static final String STACK_SANS, STACK_MONO, STACK_SERIF;   // font stacks of the three generic families (CSS font-family values)

    public BsJsGlyphRasterizer()                                   // sans-serif, normal weight, system font stack
    public BsJsGlyphRasterizer(String cssStack)                    // your own font stack
    public BsJsGlyphRasterizer(BsFontStyle style, String cssStack)  // style and stack both yours
    public static BsJsGlyphRasterizer register()                   // creates one, registers it as the platform rasterizer, returns it
    public static String stackFor(String family)                   // family → font stack
}
```

- **How it draws**: `fillText` onto an off-screen canvas, `getImageData` to pull the alpha channel into a Pixmap (RGB stays white, only alpha varies —
  that way linear filtering does not turn thin bars grey). Metrics come from `measureText`: size-level from `fontBoundingBox`,
  capHeight / xHeight from the `actualBoundingBoxAscent` of M / x.
- **Families**: `sans` / `serif` / `mono` each have a list of candidates (a CSS font stack, falling back one by one). Any other name is used as the CSS
  font-family as is — a web font registered on the page with `@font-face` (the font file sits on your site; the browser fetches and caches it as needed)
  works by name: `new BsJsGlyphRasterizer("LXGW WenKai")`, or `forStyle(new BsFontStyle("LXGW WenKai"))`.
  **Wait for the font to load before the first frame draws text** (for example `document.fonts.load(...)` in `index.html` before starting the app),
  otherwise the first glyphs come out in the fallback font.
- **Weight and italic**: `forStyle` switches by style (`bold` / `italic` are the CSS font keywords).
- **`available()`**: draws "中" and an unassigned code point (U+0378); if both come out identical the system has no CJK font (both are tofu) → false,
  and `BsFonts.platformFonts()` falls back to a font file. Irrelevant for Latin-only UIs.
- Basic plane only (`char`), like libGDX's incremental fonts. Color emoji cannot be drawn.

## On the desktop

- **No rasterizer registered = business as usual**: `BsCodeSkin.build(theme)` without a font → the TTF bundled with bs-ui (FreeType, incremental).
  Existing projects such as gdx-md and cube-rubik are not affected.
- To skip font files on the desktop too, implement a `BsGlyphRasterizer` and register it. The repository has a demo one, `AwtGlyphRasterizer`
  (`lwjgl3` module: Java2D, system fonts), run with `./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher`.
  It uses `java.desktop`, so a native-image build carries a string of awt pieces — whether that is what you want in a real project is your call.
- Headless self-check (hidden window, a few seconds, checks the raster font, then exits):
  `./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher -PrasterProbe=2`; look for `[raster] 结果：对` in the output.
  It checks three things: the skin's font is a `BsRasterFontData`; the glyphs of "中" and "A" have sane sizes; drawing a "中" on screen with that font
  leaves ink, in rows that match the rasterizer's own pixel bounds to within one row.

## Hooking up another project

For a TeaVM project, four things:

1. **Copy one class**: `teavm/.../font/BsJsGlyphRasterizer.java` into your `teavm` module, as is.
2. **Register in the launcher** and do not load freetype.js:
   ```java
   PlatformStatic.registerInstance(new TeaVmPlatform());
   BsJsGlyphRasterizer.register();
   // do NOT write config.preloadListener = assetLoader -> assetLoader.loadScript("freetype.js");
   new WebApplication(new MyGame(), config);
   ```
3. **Build the skin without a font**: `BsCodeSkin.build(theme)` (where it used to say `MySkin.build(theme, ttf)`).
   The desktop build of the same app needs no change: no rasterizer is registered there, so it falls back to the TTF.
4. **Package**: leave out the skin directory and freetype.js (step ③ above).

The `gdx-freetype-web` dependency can stay: the FreeType path of the skin is still reachable in the code and TeaVM must be able to resolve it at
compile time; it is simply not taken at run time (which is why not loading freetype.js is fine). That is how gdx-md's web build does it.

## What was verified, what was not

**Verified** (2026-12-16, development machine):

- Desktop: the hidden-window self-check passes (`AwtFontLauncher -PrasterProbe`), and all 5 mutations turned it red — not uploading the texture
  (no ink on screen), the rasterizer reporting no glyph (bad sizes), `yoffset` missing the font-top-to-baseline term / with its sign flipped
  (wrong position), and ignoring the rasterizer when no font is given (it fell back to the TTF).
- Web: the release output of `:teavm:buildWebFont` draws the whole UI in headless Chrome (title, the wrapped description, two text fields, a check box,
  two buttons, a switch — all in browser fonts; CJK comes from the system fonts). Apart from gdx-teavm's own shutdown below, the console shows no errors.
- The TTF path: `:teavm:buildRelease` still builds; in the "ignore the rasterizer" mutation run on the desktop the skin was built from the bundled TTF
  and the UI came up as usual.

**Not verified**:

- Not seen in a real browser on a real GPU (headless Chrome with software rendering only); sharpness on high-DPI screens and the look on other
  operating systems were not inspected one by one.
- The `@font-face` route (custom font stack) was not tried; the `serif` family and the bold / italic styles were not looked at on screen.
- Whether any UI needs the icon / emoji atlases when they are left out (those 6.7 MB) was not tried — the demo UI does not, check your own.
- The release package `:teavm:releasePak` (checked 2026-12-17): it came up in headless Chrome — the encrypted wasm was decrypted by `loader.js`
  and compiled (main entered after 1.7 s), `PakBootstrap` mounted the 13 resources from the pak, the login form was drawn.
  Not tried in a real browser or on a real server; the pak carries no emoji / icon atlases, so what a UI that uses them
  (`BsIcon.loadEmoji` and friends) looks like in the release package was not tried.
- When headless Chrome takes its screenshot and tears the page down it reports a `dereferencing a null pointer`: if the page had not come up yet it is
  gdx-teavm's `WebPreloadApplicationListener.dispose()` (`stage` not built yet — seen in the stack); once the app is up it is its `visibilitychange`
  listener (`pagehide` already nulled `curListener` and then calls `pause()` — inferred from the stack and the event order). Both happen in gdx-teavm's
  shutdown, not in application code; whether a real browser shows anything in the console when a tab is closed was not tried.

## Troubleshooting

| Symptom | Most likely |
|---------|-------------|
| On the web the text still comes from the TTF (the UI line says `TTF …`) | The launcher did not register the rasterizer (`BsJsGlyphRasterizer.register()`), or the system has no CJK font (`available()` is false, fell back to the TTF) |
| Fell back to the TTF, and now a FreeType error / a blank screen | The web-font build ships neither font files nor freetype.js, and the system has no CJK font: ship them, or keep the UI Latin-only |
| The web-font build fails at startup with `…/LXGWWenKaiScreen.ttf` not found | Somewhere the code still passes a TTF explicitly (`build(theme, ttf)` / `BsFonts.incremental`) while the skin directory was left out |
| With an `@font-face` font the first glyphs are not that font | Text was drawn before the font finished loading: `document.fonts.load` first, then start the app |
| Bold is not bold | The skin's fonts are registered at normal weight; for bold build another one with `forStyle(new BsFontStyle(BsFontStyle.SANS, BsFontStyle.BOLD))` |
| CJK shows as boxes | The rasterizer was used although `available()` was false; or the character is outside the basic plane (emoji, some rare characters) |
| The headless self-check prints nothing | This module has no slf4j binding, so `log` goes nowhere; the self-check prints with `System.out` |
