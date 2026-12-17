# bs-ui 性能与内存审计报告

> 日期：2026-07-24（2026-07-24 二次复审，组件重写后全量重扫）
> 范围：core 模块全部 draw()/act() 方法 + skin "white" drawable 使用模式 + defects-audit 内存泄漏项
> 目的：定位**每帧 GC 压力**与**drawable 复用陷阱**，给出修复优先级与统一方案

---

## 〇、复审结论（2026-07-24 二次扫描）

> 在 Spinner/Progress/CircularProgress/Carousel/Comment 等组件重写后，重新全量扫描全部 draw()/act() 方法。
> **结论：所有 P0/P1/P2 修复均完整保留，新重写组件干净，无回归。**
> 二次扫描额外修复了 3 个非严重残留点（见下文 P4）。
> defects-audit 的内存泄漏项：BsSwitch ShapeRenderer 已修、BsChart BitmapFont 已修、BsImage dispose 是有意设计（非 bug）。

---

## 一、每帧 new 对象审计（GC 压力）

> 重要澄清：全量扫描 25+ 个 draw/act 方法，**未发现任何每帧 `new Texture` / `new Pixmap` / `new BitmapFont` / `new ShapeRenderer`**——无 native 资源泄漏型问题。下列问题均为 **Java 对象垃圾**（会被 GC 回收，但频繁分配触发 GC 卡顿）。
> 另外 `bs-ui-defects-audit.md` 里记录的 "BsSwitch 每实例 new ShapeRenderer" **已修复**（现在是 `static final SR` 共享），可从缺陷清单移除。

### 🔴 P0：每帧分配 × 子项数线性放大（最严重）

> **状态：2026-07-24 已全部修复**。三项 P0 改动均为"把 new 提到实例字段，draw 里复用"，行为不变，GC 降为 0。

#### #1 BsSteps（StepNodeActor.draw）—— 每步每帧 4 对象 ✅ 已修

**位置**：`core/.../BsSteps.java:276-298`

```java
// 圆内的数字/勾 —— 每帧 new
Label.LabelStyle clStyle = new Label.LabelStyle(skin.get(Label.LabelStyle.class));
clStyle.font = skin.getFont("font-sm");
Label cl = new Label(circleLabel, clStyle);          // ← 每帧 new Label
...
// 圆下方的标题 —— 每帧 new
Label.LabelStyle tlStyle = new Label.LabelStyle(...);
Label tl = new Label(title, tlStyle);                // ← 每帧 new Label
```

**量级**：N 步 = **4N 对象/帧**（2 LabelStyle + 2 Label）。Label 内部还含 GlyphLayout，实际更重。
**根因**：Label 被当一次性画笔用，每帧重建只为了画文字。

---

#### #2 BsMiniMap（draw）—— Color 泛滥 + canvasToMini 数组爆炸 ✅ 已修

**位置**：`core/.../BsMiniMap.java:168-217` + `canvasToMini:231`

```java
Color bgHeader = new Color(BsTheme.bhH());   bgHeader.a = parentAlpha;   // 每帧
Color bds      = new Color(BsTheme.bds());   bds.a      = parentAlpha;   // 每帧
Color tm       = new Color(BsTheme.tm());    tm.a       = parentAlpha;   // 每帧
Color primarySoft   = new Color(BsPalette.PRIMARY.getMain());             // 每帧
Color primaryStroke = new Color(BsPalette.PRIMARY.getMain());             // 每帧
...
for (float[] c : connections) {
    float[] p1 = canvasToMini(c[0], c[1]);   // ← canvasToMini 每次 return new float[]{mx,my}
    float[] p2 = canvasToMini(c[2], c[3]);
}
for (Node n : nodes) {
    float[] p = canvasToMini(n.x, n.y);      // ← 每节点 1 个 float[]
}

private float[] canvasToMini(float cx, float cy) {
    ...
    return new float[]{mx, my};              // ← 根源：每次 new 数组
}
```

**量级**：**5 Color + (2×连线数 + 节点数 + 2) float[]/帧**。节点/连线多时数组分配线性放大。

---

#### #3 BsRating（StarActor.drawStar）—— float[10] 数组泛滥 ✅ 已修

**位置**：`core/.../BsRating.java:184-185` 等

```java
float[] xs = new float[10];   // 每星每帧
float[] ys = new float[10];   // 每星每帧
// 半星分支再加：
float[] hx = new float[10]; float[] hy = new float[10];
// 空星分支再加：
float[] ix = new float[10]; float[] iy = new float[10];
```

**量级**：每星每帧至少 2 个数组，5 星 = **至少 10 个 float[10]/帧**。

---

### 🟡 P1：每帧固定分配（量不大但白白浪费）

| # | 组件 | 位置 | 每帧 new | 根因 |
|---|------|------|---------|------|
| #4 | **BsRingProgress** | `draw:89,93` | 2 Color | track/progress 各拷贝一份仅为改 alpha |
| #5 | **BsAffix** | `act:102` | 1 Vector2 | `localToParentCoordinates(new Vector2(...))` 仅为传参 |

```java
// BsRingProgress
Color tc = new Color(trackColor); tc.a *= alpha;   // 每帧
Color pc = new Color(progColor);  pc.a *= alpha;    // 每帧

// BsAffix
float myYInScroll = localToParentCoordinates(
    new com.badlogic.gdx.math.Vector2(0, getY())).y;   // 每帧 new Vector2
```

---

### 🟢 P2：条件触发（非每帧，优先级低）

| 组件 | 位置 | 触发条件 | new 类型 |
|------|------|----------|----------|
| BsVirtualList | `updateVisible:172` | 滚动且有越界 cell | ArrayList |
| BsCircularProgress | `drawCenterLabel:211` | showLabel 开启 | String 拼接 |
| BsRating | `drawStar:204-206,225-226` | 半星/空星分支 | float[10] ×2 |
| BsAnchor | `contentBounds:172` | 点击锚点跳转（非每帧） | float[4] |
| BsTooltip | `positionNearTarget:185` | 首次 show（非每帧） | Vector2 |

---

### 干净（无每帧分配，无需改）

BsSlider, BsRangeSlider, BsSwitch（已修）, BsSpinner, BsProgress, BsStatusBar, BsText, BsCarousel, BsInputNumber, BsLoadingOverlay, BsTextField, BsAnchor（act 本身）, BsTooltip（act 本身）, BsSteps.LineActor

---

### P0/P1 统一修复模式

所有问题同一个套路：**把 new 提到实例字段，draw 里 `.set()` 复用**。

| 组件 | 修复要点 |
|------|---------|
| **BsSteps** | Label 提到构造期 new 一次（Label 本身是 Actor，可复用）。draw 里只 `setText/setColor/setBounds/draw` |
| **BsMiniMap** | `canvasToMini` 改 out 参数（`float[] out`），draw 用一个 `float[] tmp2` 实例字段复用；5 个 Color 提实例字段 |
| **BsRating** | `xs/ys/hx/hy/ix/iy` 提 `final` 实例字段，drawStar 直接写这些数组 |
| **BsRingProgress** | `tmpTrack/tmpProg` 提实例 Color，draw 里 `.set()` |
| **BsAffix** | `tmp` 提实例 Vector2，act 里 `tmp.set(0, getY())` |

---

## 二、`skin.newDrawable("white", color)` 坑的完整复盘

### 背景：坑的三层历史

#### 第一层（已修复，2026-07-24）：NinePatch 切边导致大尺寸只画角

**原始注册**（`BsSkinFactory.java:141` 旧版）：
```java
skin.add("white", new NinePatchDrawable(new NinePatch(new TextureRegion(whiteTex), 1,1,1,1)), Drawable.class);
//  whiteTex 是 2×2，切边 1+1=2=width → middleWidth=0
```

**libgdx 源码实证**：NinePatch 构造时 `middleWidth = regionWidth - left - right = 0`，中段/边段 patch 全部为 null、索引=-1，`draw()` 静默跳过。**200×40 目标只画四个 1×1 角，中间镂空**——setBackground 几乎看不见。

**修复**（2026-07-24，方案 B）：改为 TextureRegionDrawable
```java
skin.add("white", new TextureRegionDrawable(new TextureRegion(whiteTex)), Drawable.class);
```
47 处旧调用自动修复（`Skin.newDrawable(name, tint)` 对 TextureRegionDrawable 走 `TextureRegionDrawable.tint()` 返回 SpriteDrawable，任意尺寸正确填满）。

---

#### 第二层（未修，GC 压力）：每次调用 new 4 个对象

**libgdx 源码实证**：`TextureRegionDrawable.tint(Color)` 每次产生 **4 个对象**：

```java
public Drawable tint(Color tint) {
    Sprite sprite = new Sprite(region);              // ① Sprite（extends TextureRegion）
    sprite.setColor(tint);                            //   内部 new float[20] vertices + new Color
    SpriteDrawable drawable = new SpriteDrawable(sprite); // ② SpriteDrawable
    return drawable;
}
```

| 对象 | 大小 |
|------|------|
| Sprite | 含 float[20] vertices（80 字节）+ Color |
| SpriteDrawable | 外层包装 |
| **合计** | 4 个对象/次 |

**与 NinePatchDrawable.tint() 对比**：两者都是 4 个对象，但 TextureRegionDrawable 的顶点数组更小（float[20] vs NinePatch float[180]），**堆占用略优**。

**结论**：47 处 `newDrawable("white")` 每次都产生 4 个 GC 对象。setBackground 场景（构造期一次性调用）无所谓；**在 draw/act/事件回调里频繁调用的地方需要改**。

---

#### 第三层（误判澄清）：tint 不串色，无 TintedDrawable 缓存

**旧注释误判**（`BsColorPickerPopup.java:452`）：
> 不能改用 skin.newDrawable("white", c)：反复 tint 同名 drawable 会命中 libgdx 的 TintedDrawable 缓存，导致预设色板色块渲染为透明/错误颜色。

**libgdx 源码实证**：`Skin.newDrawable(name, tint)` 调 `NinePatchDrawable.tint()` / `TextureRegionDrawable.tint()`，**每次 new 全新 Drawable + 全新 Sprite/NinePatch，原对象不受影响，无运行时缓存**。TintedDrawable 只用于 **JSON 反序列化**，运行时 newDrawable 不走它。

**该注释是误判**——BsColorPickerPopup 的真坑是色板循环里每色块都 newDrawable（GC 压力），不是串色。但它走的是 `BsSkinFactory.solidTexture` 自建 Texture + 登记生命周期（close 时统一 dispose），这个设计本身是对的，只是注释理由写错了。

---

### 当前残留问题清单

| # | 位置 | 类型 | 严重度 | 说明 |
|---|------|------|--------|------|
| R1 | `BsSkinFactory.java:403,468` | newDrawable 调用 | 低 | skin 注册阶段一次性调用，无 GC 风险。但语义不清——直接 `drawableOf(bds)` 更明确 |
| R2 | 47 处组件/demo 调用 | newDrawable 调用 | 低 | 全部是 setBackground/setTitleIcon 构造期一次性调用，4 对象/次可接受 |
| R3 | `BsColorPickerPopup.java:452` 注释 | 文档错误 | 低 | 把"GC 压力"误写成"串色"，需更新注释 |
| R4 | MEMORY.md | 文档过时 | 低 | 需同步本报告结论 |

**核心结论**：方案 B 之后，`newDrawable("white")` **已无视觉 bug**，残留的只是"每次 4 对象的 GC"和"语义不如 drawableOf 清晰"，**优先级低于 P0/P1 的每帧 new 问题**。

---

### 推荐策略

按优先级分两批处理：

**第一批（与 P0/P1 一起修）**：保持现状，只把注释和 MEMORY 更新准确。47 处 `newDrawable("white")` 不动——它们都是构造期一次性调用，4 对象/次的代价可接受，且方案 B 后行为正确。

**第二批（可选，长期清理）**：把 47 处 `newDrawable("white", color)` 替换为 `BsSkinFactory.drawableOf(color)`：
- 语义更清晰（纯色背景用纯色 drawable）
- 走全局缓存（相同颜色返回同一实例，零 GC）
- 不依赖 skin 里 "white" 的类型

但这是**风格统一**层面的优化，非 bug 修复。建议放在 P0/P1 修完后再做，避免一次改动太多文件难 review。

---

## 三、修复优先级总表

| 优先级 | 问题 | 修复成本 | 收益 | 状态 |
|--------|------|---------|------|------|
| **P0-1** | BsSteps draw 每帧 new Label | 中（重构 StepNodeActor） | 高（4N 对象/帧 → 0） | ✅ 已修 |
| **P0-2** | BsMiniMap draw Color/数组泛滥 | 中（改 canvasToMini 签名） | 高（节点多时数组爆炸） | ✅ 已修 |
| **P0-3** | BsRating drawStar float[10] 泛滥 | 低（提实例字段） | 中（每星 2 数组 → 0） | ✅ 已修 |
| **P1-4** | BsRingProgress draw 2 Color | 低（提实例字段） | 低（2 对象/帧 → 0） | ✅ 已修 |
| **P1-5** | BsAffix act 1 Vector2 | 低（提实例字段） | 低（1 对象/帧 → 0） | ✅ 已修 |
| P2 | newDrawable("white") 47 处 → drawableOf | 低（机械替换） | 低（构造期 GC，可接受） | ✅ 已修（2026-07-24） |
| P3 | 更新 BsColorPickerPopup:452 注释 + MEMORY | 低 | 低（文档准确性） | ✅ 已修（2026-07-24） |
| **P4-1** | BsCircularProgress drawCenterLabel 每帧 String 拼接 | 低（加缓存） | 低（showLabel 时每帧） | ✅ 已修（2026-07-24 二次扫描） |
| **P4-2** | BsTooltip onStageMouseMoved/positionNearTarget new Vector2 | 低（提实例字段） | 低（鼠标高频移动） | ✅ 已修（2026-07-24 二次扫描） |
| **P4-3** | BsVirtualList updateVisible 滚动时 new ArrayList | 低（提实例字段+clear） | 低（仅滚动时） | ✅ 已修（2026-07-24 二次扫描） |

---

## 四、defects-audit 内存泄漏项复审（2026-07-24）

| 缺陷项 | 原状态 | 当前状态 | 说明 |
|--------|--------|---------|------|
| **#1 ShapeRenderer 泄漏**（BsSwitch 每实例 new） | 严重 | ✅ 已修 | BsSwitch 改 `static final SR` 共享；BsChart/BsRating/BsSteps/BsStatusBar 的 static 单例保留（单例泄漏 1 个，可接受） |
| **#2 BsChart 构造 new BitmapFont** | 严重 | ✅ 已修 | BsChart.java:198-199 改为从 skin 取 default font 引用，注释明确"不 new 避免泄漏" |
| **#9 BsImage 没 dispose 钩子** | 中等 | ⚠️ 有意设计（非 bug） | BsImage.java:210-211 注释：remove() 在 Scene2d 里可能只是 reparent/动画移除，自动 dispose 会导致 reparent 后 Texture 失效崩溃。显式 dispose() 是正确的，defects-audit 的"override remove"建议是错的。 |
| **#10 BsSpinner 图形画错** | 中等 | ✅ 已修 | BsSpinner 重写为 ShapeRenderer 连续弧（见第二节方案 A） |

---

## 附：审计方法

1. `grep "public void draw\|public void act"` 列出全部 25 个 draw/act 方法
2. 逐个读方法体，找 `new XXX(...)` 表达式，标注是否无条件执行
3. 对 `newDrawable("white")` 全量 grep（47 处），结合 libgdx 源码实证 tint 行为
4. 用 libgdx 1.14.x 源码（NinePatch.java / TextureRegionDrawable.java / Skin.java / Sprite.java）逐行验证 draw/tint 路径的对象分配
