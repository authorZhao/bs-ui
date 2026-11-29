# 以 bs-ui 为基础实现类 Typora 的 Markdown 编辑器 —— 可行性与难度分析

- 日期：2026-11-30　状态：**只分析，未写代码**　目标工程：`J:\work_note\workspace\gdx-md`（目前空目录）
- 范围：桌面（lwjgl3）为主，Web（TeaVM）/ 安卓（AGP）跟着跑；架构参照 Rust GPUI（Zed）的 **GPU 为中心的渲染模型**
- 核实口径：bs-ui 部分读了源码（`BsTextField` / `BsTextArea` / `BsText` / `WebIme` / `Platform` / `BsVirtualList`）；libGDX 部分是通用知识 + cube-rubik 实战经验，未逐行核对 1.14.2 源码；GPUI 部分来自官方站点 / docs.rs / Zed 仓库检索结果（见文末来源）。

---

## 0. 结论先行

**能做，但它不是"拿 bs-ui 组件拼一拼"的任务，而是在 libGDX 上补一个文本排版 + 富文本编辑内核。** bs-ui 能给的是"壳"（窗口、面板、滚动、树、菜单、虚拟列表、主题、图标），这些占工作量约 30%；剩下 70% 是 bs-ui 和 libGDX 都没有的东西：排版引擎、编辑模型、IME 桥。

**渲染架构定调（§2，关键）**：libGDX 和 GPUI 一样是 **GPU 为中心**的渲染——界面就是一堆带纹理的四边形，一次批提交；libGDX 的 UI 是**有状态的**（Actor 树 / 排版缓存常驻，不每帧重建），这正好是编辑器要的。原则是：**重活（重解析 / 重排版 / 光栅化）都不放在绘制路径上，脏矩形的计算允许慢（增量 / 分帧 / 后台线程），绘制帧只读缓存。** 这一条直接决定"正文区自绘 + 壳用 bs-ui"的架构。

| 目标档次 | 难度 | 单人全职工时 | 说明 |
|---|---|---|---|
| 分屏预览版（左源码 `TextArea` + 右渲染） | ★★☆☆☆ | 2～3 周 | 最稳，先有能用的 |
| MVP：块级所见即所得（标题 / 段落 / 列表 / 代码 / 引用 / 粗斜体 / 链接）+ 桌面中文输入 + 撤销 + 打开保存 | ★★★☆☆ | 累计 5～6 周 | 排版引擎 + 编辑模型在这里落地 |
| 可日用：+ 表格 / 图片 / 查找替换 / 大纲 / 文件树 / 主题 / Web 输入 / 安卓适配 / HTML 导出 | ★★★★☆ | 累计 2.5～3 个月 | Web IME 桥是最大不确定项 |
| 对齐 Typora 主要功能：+ 公式 / PDF 导出 / front matter / 脚注 / 目录 / 图片本地化 / 图表 | ★★★★★ | 累计 5～7 个月 | 公式和 Mermaid 在纯 libGDX 下各是独立项目 |

三块真正的硬骨头：

1. **文本排版引擎**：CJK 换行 + 禁则、混排字体（正文 / 粗体 / 等宽代码）、字符位置 ↔ 屏幕坐标双向映射。libGDX 的 `GlyphLayout` 只在空白处断行，中文整段会被当一个超长"词"硬截断，行首标点禁则也没有。
2. **富文本编辑模型**：文档 → 块 → 行内 span，光标 / 选区 / IME 合成区间 / 撤销全部要和排版引擎双向映射。scene2d `TextField` 是单字体单颜色、没有撤销栈，连改造的余地都不大，得自写。
3. **Web 端输入**：canvas 收不到 IME 合成事件。bs-ui 现在的 `WebIme` 是"点一下弹 `getTextInput` 模态框、整段回填"——对输入框够用，对编辑器完全不可用（模态、丢光标、丢选区）。要做隐藏 `<textarea>` 桥。

"类比 GPUI"成立的是 **GPU 为中心的渲染模型 + 有状态 + 脏区驱动**；不成立的是 GPUI 自带的四样东西：带 shaping 的文本系统、flexbox 布局、IME 回调、每帧元素树。前三样要自己补，第四样编辑器不需要（Zed 编辑器本体也是常驻 display map + 区间失效，不是每帧重排）。

---

## 1. Typora 功能全景与"完整"的边界

| 组 | 功能 | 档 |
|---|---|---|
| 编辑核心 | 所见即所得（光标所在块显示源码、其余块渲染）、源码模式、鼠标 / 键盘选区、撤销重做、快捷键加粗斜体链接代码、自动配对括号引号、列表续行 / Tab 缩进 / 空项退出 | MVP |
| 基础语法 | 标题 1～6、段落、粗 / 斜 / 删除线、行内代码、链接、图片、有序 / 无序 / 任务列表（嵌套）、引用、围栏代码块、分隔线 | MVP（图片可日用） |
| 高级语法 | 表格（可编辑、对齐）、脚注、`[TOC]`、YAML front matter、上下标、`==高亮==`、内嵌 HTML | 可日用 |
| 扩展语法 | 数学公式（MathJax）、Mermaid / flow / sequence / 类图 | 完整 |
| 视图 | 大纲侧栏、文件树侧栏、专注模式、打字机模式、全屏、字数 / 行数 / 阅读时间、主题（CSS）、行宽 / 字号 / 行距、夜间模式 | 大纲 MVP，其余可日用 |
| 文件 | 打开 / 保存 / 自动保存、最近文件、多标签、导出 PDF / HTML / Word / 图片、图片本地化（复制进目录）、拖拽上传 | 打开保存 MVP，HTML 导出可日用，PDF 完整 |
| 其它 | 查找替换（正则 / 单词 / 大小写）、拼写检查、命令行打开文件 | 查找替换可日用 |

Typora 迭代了十年，"完整"没有终点。建议把"完整"定义为上面"可日用"档，"对齐 Typora"只做减法后的子集。

---

## 2. "类比 GPUI"的准确含义：GPU 为中心 + 有状态 UI + 脏区驱动（关键章节）

### 2.1 渲染层两边是同一类东西

- **GPUI**：Zed 博客的说法是"像做游戏一样画 UI"——界面元素被曲面化为图元（四边形 / 阴影 / 路径 / 字形），塞进图集，一次或几次 draw call 提交 GPU；只有被 `cx.notify()` 标脏的 View 才重新 `render()`，不脏不画。
- **libGDX**：游戏循环 + `SpriteBatch`（把纹理四边形写进一个大顶点缓冲，按纹理排序，一次 draw）就是同一类东西；文字 = 预光栅化字形图集上的四边形；`BitmapFontCache` 本质是常驻的顶点缓存；`FrameBuffer` / `ShaderProgram` / `ScissorStack` / `Mesh` 齐全。
- 区别只在"谁来描述界面"：GPUI 用 Rust 每帧生成元素树再曲面化；libGDX scene2d 用常驻 Actor 树。**对 GPU 来说两者都是"一堆带纹理的四边形"。** 所以类比在渲染模型这一层成立，而且 libGDX 这边能做的事（批、图集、离屏、着色器）一样不少。

### 2.2 libGDX 的 UI 是有状态的——这正是编辑器要的

- Actor 树常驻、布局结果常驻（`Table.layout()` 不每帧重算）。编辑器要的恰好是"状态 = 文档 + 排版缓存（每块的行盒子 / 高度 / y 偏移前缀和）"，"帧 = 把缓存搬到 GPU"。有状态 UI 与此天然一致，**不需要引入每帧重建的框架**。
- Zed 编辑器本体也是这个路数：rope / display map（缓冲区行 → 显示行）/ 换行缓存全是常驻数据，按编辑区间失效，GPUI 的 `render()` 只是把这些常驻数据"描述"出来。GPUI 自带的 `crates/markdown` 只是渲染器，不是编辑器。**编辑器的正确参照是 Zed 编辑器本体的"常驻 display map + 区间失效"，而不是 `render()`。**
- 具体到我们的代码：**正文区不能用 scene2d 的 `Label` / `Table` 堆**（`act()` 每帧遍历所有 Actor、`Table.layout()` 是全量的），而是**一个自绘 Widget（`DocCanvas`）**：覆盖 `draw()`，自己从缓存里取可见块的字形 quad 提交；壳（侧栏 / 菜单 / 滚动条 / 弹窗 / 状态栏）照常用 bs-ui。有状态的是模型和缓存，自绘的只是正文那一个 Actor。

### 2.3 脏区模型：计算可以慢，绘制只吃缓存

原则：**任何重活（重解析 / 重排版 / 光栅化）都不在绘制路径上**；绘制帧只做"查缓存 → 填顶点 → 提交"。脏矩形算得慢的代价只是"某块晚几帧更新"，不是掉帧。

| 脏类型 | 触发 | 代价 | 处理 |
|---|---|---|---|
| 光标闪烁 | 定时 | 极小 | 只重画光标矩形（内容全走缓存） |
| 选区变化 | Shift+方向 / 鼠标拖 | 小 | 重画受影响行的背景 quad |
| 单块文本编辑 | 键入 | 中：当前块重解析 + 重排（目标 ≤1ms） | **同步做**（在输入路径上，保证手感）；块高变化 → 下方块 y 平移 |
| 下方块平移 | 块高变化 | 极小 | y 偏移前缀和**懒更新**；下方块不重排，只换 y |
| 滚动 | 滚轮 / 拖滚动条 | **零排版** | 纯平移；新露出的块若未排版 → 先按估算高度画占位，排完下一帧替换 |
| 粘贴 / 打开大文件 | 粘贴 / 打开 | 大 | 分帧预算 + 可见优先 + 进度提示 |
| 主题 / 字号 / 行宽变化 | 设置 | 全量 | 后台全量重排，完成后一次换入（避免半新半旧） |
| 窗口缩放 | resize | 视口变化 | 拖动期间只拉伸，停稳 ~100ms 后再重排 |

实现手段：

- **块级 dirty 标记 + 每块排版缓存**（行盒子列表、高度、每行 run 的 x 坐标）；块级 y 偏移用前缀和，绘制前发现 `offsetDirty` 才重算——十万块的前缀和也只是毫秒级，而且只需重算受影响的后缀。
- **帧预算**：每帧最多花约 2ms 做"非光标块"的排版；其余交给后台线程。桌面 / 安卓：`GlyphLayout` 不碰 GL，可以在后台线程跑；字形光栅化成 `Pixmap` 也可以后台；只有 `Texture` 上传必须回 GL 线程（`Gdx.app.postRunnable`）。Web（TeaVM）没有线程 → 全靠分帧预算。
- **可见优先**：排版队列按"离视口顶部的距离"排序，用户看得到的先排完。
- **按需渲染**：桌面 lwjgl3 支持 `Gdx.graphics.setContinuousRendering(false)` + `requestRendering()`，没脏区就不画；就算连续渲染，空转画缓存也极便宜。Web / 安卓后端对按需渲染的支持需实测，不支持也只是空转。
- **字形图集**：`BitmapFont` 本来就是字形图集；cube-rubik 的 `GlyphRasterizer` SPI（桌面 FreeType 增量 / Web Canvas / 安卓系统字体）已经解决"任意汉字按需光栅化"。粗体 = 第二个图集（bs-ui 的描边法），斜体 = batch 剪切矩阵（bs-ui 已有），等宽代码字体 = 第三个图集。一行文字 = 几十个 quad。
- **大块纹理缓存（可选加速）**：代码块 / 表格这类重组块可以烤进 `FrameBuffer` 图集，每块只画一个 quad；普通段落直接画字形 quad——可见几百行 = 几万顶点，`SpriteBatch` 一次 draw，没必要烤。烤的代价是主题 / 缩放变化要重烤、内存随文档涨，所以只给重块用。
- 实测参考：cube-rubik 的 3D 页稳定 61 FPS、首页 1200×900 等比缩放稳定——引擎层面画几百行文字是零压力；**压力全在排版侧，所以分帧 / 后台 / 可见优先是唯一要认真设计的点。**

### 2.4 映射表

| 关注点 | GPUI | libGDX + bs-ui | 结论 |
|---|---|---|---|
| 渲染 | 曲面化 → 图集 → GPU，按脏窗口重绘 | `SpriteBatch` → 字形图集 → GPU，可按需渲染 | 同类，直接用 |
| 状态 | Entity 常驻 | Actor / 文档模型 / 排版缓存常驻 | 同类，直接用 |
| 界面描述 | `render()` 每帧元素树 | retained Actor 树 + 正文自绘 | 不照搬元素树；正文一个 `DocCanvas`，壳用 bs-ui |
| 文档排版 | Zed 自带 display map（常驻 + 区间失效） | 自写 `LayoutCache` + `DirtyTracker` | **编辑器的核心工作**（§4.1 / 4.2） |
| 布局 | taffy flexbox | `Table` / bs-ui `layout` 包 + 手算 | 壳够用；正文不用 |
| 文本 | `TextSystem` 带 shaping | `BitmapFont` / `GlyphLayout` | 中英够用；换行自写 |
| IME | `InputHandler` 区间替换 / 标记 | 平台桥（桌面 lwjgl3 可用 / 安卓只提交 / Web 无） | 自写 |
| 长列表 | `uniform_list` | 前缀和 + 可见区间（不靠 Actor 池） | 比 `BsVirtualList` 简单 |
| 异步 | `cx.spawn` | `SequentialRun` / bs-ui `Platform.schedule` / 后台线程 | 已有 |
| 主题 | token | `BsTheme` + `Skin` | **bs-ui 最值钱的部分，直接用** |

结论：GPUI 把"文本排版、布局、输入法"包在框架里，应用层只写状态和元素；我们这边文本排版和输入法要自己写（布局壳够用、渲染层同类），这就是工时差的来源。

---

## 3. 现状盘点

### 3.1 bs-ui 已有（0.4.1）

- `BsTextField`（88 行）= `extends TextField` + `WebIme.attach` + 光标闪烁周期控制；`BsTextArea`（23 行）= `extends TextArea` + `WebIme`。两者都是 scene2d 单字体控件的薄封装。
- `WebIme`：仅 Web 生效，点击文本框 → `Gdx.input.getTextInput` 弹 HTML `<input>` 模态框 → 整段 `setText` 回填。注释里自己标了风险（gdx-teavm 的 `setTimeout` 在 wasm-gc 下会崩）。
- `BsText`（203 行）：`Label` 封装，字号档 × 颜色 token × 粗体（要 skin 里有 `font-{size}-bold`，靠描边法生成）× 斜体（draw 时给 batch 套剪切矩阵）。**单一样式，不能行内混排。**
- `ext/BsVirtualList`：`extends ScrollPane` + 占位 `WidgetGroup` + cell 池，按 stage 坐标算可见区间；行高固定。正文区用不上它（正文自绘），侧栏 / 文件树可以用。
- `ext/` 还有 `BsDnd` / `BsDragSource` / `BsDropTarget` / `BsDataGrid` / `BsFormValidator`。
- 可直接复用的壳：`BsTree`（大纲、文件树）、`BsTabPane` / `BsSplitPane`、`BsMenuBar` / `BsToolbar` / `BsContextMenu`、`BsModal` / `BsPromptDialog`（查找替换、跳转）、`BsSearchBar`、`BsStatusBar`、`BsMiniMap`（缩略图）、整套主题 token。
- **Markdown 相关代码：零。** `BsHeading` / `BsParagraph` / `BsBlockquote` / `BsFigure` 只是展示用 Label / 容器。
- `common/Platform` SPI：`exit` / 窗口图标 / `chooseJarFile` / 定时器 / `getenv` / 暗色模式 / toJson。**没有文件对话框、文件监听、IME、剪贴板**（剪贴板走 `Gdx.app.getClipboard()`，三端都有）。

### 3.2 libGDX 文本能力边界

- `TextField` / `TextArea`：一个 style 一种字体一种颜色；有光标、选区、复制粘贴、软键盘回调；**没有撤销栈、没有 Tab 缩进、没有行内富文本**。
- `GlyphLayout.setText(font, text, color, targetWidth, halign, wrap)`：按宽度换行，**只在空白处断行**；中文连续文本没有空白 → 当成一个超长词强制截断；没有 UAX #14 的禁则（行首不能是 `，。）》`、行尾不能是 `（《`）。它是纯 CPU 计算，不碰 GL，可后台线程跑。
- `BitmapFontCache`：能分段换颜色，常驻顶点缓存；一行里混正文 / 粗体 / 等宽代码字体要按 run 分别累加（同一图集内的字形才能共用一个 cache）。
- 字体：cube-rubik 已经打通三条路——桌面 FreeType 增量字、Web Canvas 光栅、安卓系统字体（`GlyphRasterizer` SPI）。**中英混排 + 任意字号这个最烦的前置问题已经解决，是现成最大资产。**

### 3.3 三端输入法现状

| 平台 | 现状 | 对编辑器的影响 |
|---|---|---|
| 桌面 lwjgl3 | GLFW 字符回调可用，cube-rubik 里中文输入正常 | 要在 `TextField` 之外自己接收字符 / 预编辑事件 |
| Web（TeaVM） | canvas 无 IME，bs-ui 靠弹框 | **必须做隐藏 `<textarea>` 桥**（TeaVM JS 互通，cube-rubik 已有大量 `JSBody` 经验） |
| 安卓 | libGDX `AndroidInput` 靠隐藏 `EditText` 收提交后的文本，拿不到合成中事件（凭记忆，待实测） | 能用，但拼音合成过程不显示；可接受 |

---

## 4. 核心难点逐项分析

每项：为什么难 → 怎么解 → 难度 / 工时。

### 4.1 文本排版引擎　★★★★☆　3～4 周

- 要做的事：段落（一个 Inline run 列表）→ 行盒子：断行（CJK 任意字符可断 + 禁则表 + 英文按空格 / 连字符）、多字体 run 宽度累加、**字符 offset ↔ (行, x) 双向映射**（鼠标点击定位、光标绘制、选区高亮全靠它）、行高 / 段距 / 对齐。
- 做法：自写 `TextLine`（run 列表，每 run 一个 `GlyphLayout` 或按 advance 累加）+ `LineBreaker`（禁则表几十行就够）。中文等宽位图这个特性让我们能用二分 O(log n) 定位光标，比 Zed 简单得多。每段排版结果进 `LayoutCache`，段文本不变不重排。
- 性能走 §2.3 的脏区管线：当前块同步排（≤1ms），其余分帧 / 后台，滚动零排版。M0 就拿 1 万行文档压测。

### 4.2 富文本编辑模型　★★★★★　5～6 周（真正的核心）

- 文档模型：`Document = Block[]`；`Block` = Paragraph / Heading / CodeBlock / List / Quote / Table，文本类块含 `Inline[]`（Text / Bold / Italic / Code / Link / Strike），每个块记住自己的源码区间。Typora 的做法：光标进入的块显示源码，离开后渲染。
- 所有修改统一成 `Edit{blockId, start, end, replacement, styleDelta}`，撤销 = 反向 Edit 栈（连续输入 500ms 内合并），重解析只做当前块（块级 Markdown 子集解析器，自写约 800～1200 行 Java，不依赖 commonmark 库——要在 TeaVM / 安卓 17 上跑）。Edit 同时给 `DirtyTracker` 打标：块级 dirty + y 偏移失效范围。
- 光标 = `(blockIndex, offset)` + 选区 anchor；上下键跨块、Home / End、PageUp / Down、鼠标点击 → 命中块 → 行内 offset（用 `LayoutCache` 的行盒子反查）。
- IME 合成区间：预编辑文本作为临时 Inline（下划线样式）插入，不进撤销；提交时整体替换。
- 为什么最难：每个功能都和 4.1 双向耦合，Typora 的"丝滑"就是这一层的质量。

### 4.3 块级所见即所得 + 增量解析　★★★☆☆　2 周

- 当前块源码态 / 其它块渲染态；列表续行、自动编号、Tab / Shift+Tab 调缩进、空项回退。
- `DocCanvas` 按块类型选画法：段落 / 标题 → 字形 quad；代码块 → 等宽字形 + 行号 + 高亮颜色分 run；表格 → 先手画网格 + 单元格文字（`BsTable` 只用于壳里的小表格）。
- 不用 scene2d 堆 Actor，所以没有"每帧 draw 上千 Label"的问题；离屏块根本不画。

### 4.4 可见区裁剪与占位　★★☆☆☆　3～5 天

前缀和 + 二分找可见块区间；未排版的块按估算高度（行数 × 行高）画占位背景，排完替换。比 `BsVirtualList` 简单，因为没有 Actor 池，只有"画哪些块"的判断。

### 4.5 撤销 / 重做　★★☆☆☆　3～5 天

见 4.2；难点在合并策略和"保存点"。

### 4.6 键位 / 焦点 / 快捷键　★★☆☆☆　3～5 天

自写 `Keymap`：Ctrl+B / I / K、Ctrl+Z / Shift+Z、Ctrl+F、Ctrl+1～6、Ctrl+/、Tab、Esc。scene2d 焦点 + `keyboardFocus` 够用。

### 4.7 代码高亮　★★☆☆☆　1 周

tree-sitter 用不了；正则 tokenizer（关键字 / 字符串 / 注释 / 数字），常用 15～20 种语言子集。高亮结果作为 run 颜色进 `LayoutCache`。

### 4.8 表格编辑　★★★☆☆　1～2 周

Tab 在单元格间跳、Enter 加行、列宽按内容最大宽度、`:---:` 对齐。

### 4.9 Web 端 IME 桥　★★★★☆　1～2 周（含联调）

透明 `<textarea>` 跟随光标位置，转 `compositionstart / update / end` + `beforeinput` 为 Java 回调；替换掉 bs-ui 的 `WebIme` 弹框。建议第一周就做 PoC，这是整个项目最大的技术不确定项。

### 4.10 文件 / 工作区　★★☆☆☆　1 周

文件树 `BsTree`；打开 / 保存 / 自动保存走 `Gdx.files.local`；桌面文件对话框（LWJGL3 无原生，用 AWT `FileDialog`）；Web 走 File System Access API（JS 互通）；安卓 SAF 要 Intent 桥；文件监听桌面 `WatchService`、Web 无。

### 4.11 查找替换 / 大纲 / 字数 / 主题　共 1～2 周

`BsModal` 查找替换；大纲 = 解析时收集标题 → `BsTree`；主题 = `BsTheme` 明暗 + JSON 主题文件（Typora 的 CSS 主题不能直接用）。换主题走 §2.3 的"后台全量重排、完成后一次换入"。

### 4.12 导出　★★★☆☆（HTML 3 天，PDF 1～2 周且仅桌面）

HTML 自己拼字符串（纯 Java，三端都能跑）；PDF 桌面可走 PDFBox / `java.awt.print`（JVM 25 可用），Web / 安卓没有 → 降级为"导出 HTML → 浏览器打印"。

### 4.13 数学公式 / Mermaid　★★★★★，建议放弃或降级

没有 MathJax / 浏览器内核；可选：只支持 LaTeX 子集自绘、或公式块由外部工具预渲染成图片。Mermaid 同理。这两项在"对齐 Typora"档里再做，而且建议明说"不支持"。

---

## 5. 工时与路线

| 阶段 | 内容 | 工时 | 交付物 |
|---|---|---|---|
| **M0 原型** | `DocCanvas` + 单块排版 + 光标 + 中文输入（桌面）+ Web `<textarea>` 桥 PoC + 1 万行压测（脏区管线 / 分帧预算） | 1 周 | 验证 4.1 / 4.2 / 4.9 三块硬骨头能不能过 |
| **M1 分屏预览** | 左 `BsTextArea` 源码 + 右侧渲染视图（块级）+ 打开保存 | 2～3 周 | 能用的阅读器 + 源码编辑器 |
| **M2 MVP 所见即所得** | 4.2 编辑模型、4.3 块级切换、撤销、键位、大纲、查找、字数 | 3～4 周 | 桌面可日用的编辑器 |
| **M3 可日用** | 表格、图片、文件树 / 多标签、主题、Web / 安卓输入、HTML 导出、专注 / 打字机 | 6～8 周 | 三端能跑 |
| **M4 完整** | front matter / 脚注 / `[TOC]`、PDF 导出（桌面）、图片本地化、拼写检查；公式 / Mermaid 看情况 | 8～10 周 | 对齐 Typora 主要功能 |

合计：**分屏版 3 周、MVP 一个半月、可日用三个月、完整半年以上**（单人全职，不含美术和打磨）。业余时间按 1/3 速度乘 3。

为什么建议 M1 先做分屏：它把 4.1（渲染侧排版）先做出来并拿到真实反馈，4.2 编辑模型延后到 M2，风险前移到最小可验证的东西上。

---

## 6. 风险与备选

| 风险 | 对策 |
|---|---|
| 排版引擎性能 | §2.3 脏区管线：当前块同步、其余分帧预算 + 后台线程 + 可见优先；M0 就拿 1 万行文档压测 |
| 后台排版与 GL 线程同步 | 排版结果是不可变对象，回 GL 线程只做"换引用 + 上传纹理"；Web 无线程 → 只分帧 |
| Web IME 桥翻车 | M0 第一件事做 PoC；不行则 Web 端只做阅读器 + 源码模式 |
| 按需渲染三端差异 | 不依赖它做正确性；只是省电优化，不支持就空转画缓存 |
| 范围蔓延（Typora 十年迭代） | 死守 M2 范围；公式 / Mermaid 明确不做 |
| 三端文件系统各不同 | `Platform` SPI 扩 `openFileText / saveFileText / watch / ime`，各平台模块实现 |
| 自写解析器边角 case 多 | 块级子集 + 回归用例（commonmark spec 挑 100 条）；解析失败时降级为源码态 |

备选路线：

- **A（推荐起点）**：分屏预览版先行，所见即所得后置——难度砍一半，2～3 周见东西。
- **B**：Web 端用 `contenteditable`——违背"一套 Java 三端"路线，不建议。
- **C**：只做 MD 阅读器（Zed `crates/markdown` 的定位）——如果目标其实是"展示"而不是"编辑"，难度 ★★☆，3 周可出。

---

## 7. 建议的工程结构与需要新增的能力

- 工程照 cube-rubik 四模块：`core`（`--release 17`，编辑器内核，零平台依赖）/ `lwjgl3` / `teavm` / `android`。
- 包：`cn.pingyuanren.md.model`（Document / Block / Inline / Edit / UndoStack）、`parse`（块级 Markdown 子集解析器 + 回归）、`layout`（TextLine / LineBreaker / ParagraphLayout / LayoutCache）、`edit`（光标 / 选区 / 输入处理 / IME 合成 / DirtyTracker）、`render`（`DocCanvas` 自绘 / 可见裁剪 / 占位 / 重块纹理缓存）、`view`（侧栏 / 菜单 / 查找 / 主题，全用 bs-ui）、`io`（文件 / 监听 / 导出）。
- 需要在 bs-ui 侧补的：`Platform` 增文件对话框 / 文件读写 / 监听 / IME 回调；`Keymap`；Web `ImeBridge`（替换 `WebIme`）。这些做完对 majiang / cube-rubik 也有用。正文区不需要 bs-ui 出 RichText 组件——自绘更可控。

---

## 8. 回答"难不难"

- **壳不难**：bs-ui 0.4.1 的主题、树、面板、滚动、菜单、图标直接拼，一个周末能出编辑器外观。
- **渲染不是问题**：libGDX 和 GPUI 一样是 GPU 批绘制，有状态 UI + 脏区缓存天然适配编辑器；画几百行文字零压力，脏矩形计算慢一点也只是晚几帧更新。
- **内核难**：排版引擎 + 编辑模型 + IME 三件事没有现成轮子，是实打实的 2～3 个月硬功，且决定产品手感。
- **"完整 Typora"不建议追**：公式 / Mermaid / PDF / CSS 主题这四项在 libGDX 上性价比极低，砍掉后"可日用"档三个月是现实的。
- 建议起步顺序：**M0 PoC（排版 + 脏区管线 + IME 桥）→ 分屏预览版 → 所见即所得**。先用一周验证两块硬骨头，再决定投入。

---

## 来源

- [GPUI 官网（hybrid immediate + retained，GPU 加速）](https://gpui.rs)
- [GPUI 示例（View 的 render 构建元素树）](https://gpui.rs/examples)
- [gpui 文档（View = 可渲染的 Entity）](https://docs.rs/gpui)
- [Zed 博客：Leveraging Rust and the GPU to render UI at 120 FPS](https://zed.dev/blog/videogame)
- [GPUI Kit 编码指南（Entity 跨帧存活 / 元素树每帧新建）](https://gpui-kit.com/docs/coding-guides)
- [Zed 仓库 crates/gpui](https://github.com/zed-industries/zed/tree/main/crates/gpui)
- [Zed markdown 渲染（deepwiki：parse_markdown / Block / Inline / MarkdownView）](https://deepwiki.com/zed-industries/zed/4.7-markdown-and-rich-content-rendering)
- [Zed crates/markdown/src/parser.rs](https://github.com/zed-industries/zed/blob/main/crates/markdown/src/parser.rs)
- [Aster：基于 GPUI 的 Markdown 编辑器（Reddit）](https://www.reddit.com/r/rust/comments/1pxmorp/rust_gpuized_based_markdown_editor)
- [GPUI-CE 社区版](https://gpui-ce.github.io)
