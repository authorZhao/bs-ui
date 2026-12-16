# 网页（TeaVM）上的输入法：为什么原来不行、现在怎么做

**[English](./web-ime-en.md)** | 中文

网页上文字框里输中文（输入法的组合输入），bs-ui 0.4.17 起是好的：拼音打出来显示在文字框里、带下划线，候选窗贴着光标，上屏以后和手打的一样。
做法和 SDL3 桌面那套（gdx-backend 的 `Sdl3TextInputDelegate`）对齐。

## 结论

- **原来"输入法完全不行"的根因不在 bs-ui，在 gdx-teavm 的输入后端**：它只在 `document` 上听了 `keydown` / `keyup` / `keypress`，
  打出来的字只从 `keypress` 的 `charCode` 来；没有组合（composition）事件，页面上也没有任何一个可编辑的元素——
  canvas 不是输入法认的编辑目标，中文输入法根本不会在它上面起组合。英文能打是因为 `keypress` 还在；开着中文输入法按键，浏览器发的是
  keyCode 229 的 `keydown`、没有 `keypress`，libGDX 只收到一串 `keyDown(字母)`，一个字也没有。
- **原来"输入框是个弹窗"是 bs-ui 的兜底**（`WebIme`）：网页上点一下文字框就调 `Gdx.input.getTextInput` 弹模态框。现在只有没登记输入法桥的工程才走它。
- **上游也还是这样**（2026-12-17 看过 gdx-teavm `master` 的 `WebInput`，和 1.7.1 同一处），升版本解决不了。
- **现在的做法**是所有 canvas 应用（Monaco、Figma、Unity / Godot 的网页版……）通用的那一套：页面上放一个看不见的 `<textarea>` 顶替 canvas
  当输入法的目标，组合事件和提交的文本由它转给 libGDX。

## SDL3 那边是什么样（对齐的目标）

代码在 gdx-backend `sdl3/…/SDL3Input.java` 和 gdx-md `sdl3/…/DeskImeBridge.java`、`core/…/edit/ImeBridge.java`。

| SDL | 后端（`SDL3Input`） | 网页这边现在 |
|---|---|---|
| 窗口一建就 `SDL_StartTextInput` | — | 文字框拿到键盘焦点就把隐藏的 textarea 聚焦 |
| `SDL_EVENT_TEXT_INPUT` | 每个字符进一次 `keyTyped`，再 `onTextInput(整段)` | 一样：`onCommit(整段)`，再逐字 `keyTyped` |
| `SDL_EVENT_TEXT_EDITING` | 只给 `onTextEditing(组合文本, start, length)`，**不进** `keyTyped` | 一样：`onComposition(组合文本)`，不进 `keyTyped`，文字框自己画 |
| `SDL_SetTextInputArea` | `setTextInputRectangle(x, top, w, h)` | textarea 挪到光标在页面上的位置 |

## 现在怎么做

三个部分，别的地方没动：

1. **`core`：`BsIme`**——输入法桥的接口（只加没改）。平台登记一个（`BsIme.register(桥)`），`BsTextField` / `BsTextArea` 就用得上：
   - `Bridge.Listener.onComposition(text, start, length)`：组合中的文本变了；空串 = 组合结束。
   - `Bridge.Listener.onCommit(text)`：一段文本提交（上屏）。同一段文本后端还会逐字走 `keyTyped`，所以只是知会一声。
   - `setListener` / `setActive`（文字目标要不要收输入了）/ `setCaretArea`（光标在屏幕上的位置，让候选窗跟着）。
2. **`core`：`BsTextField` / `BsTextArea`**——原位组合。组合开始时记下两头和现场；每次组合文本变了，把它放进文字里、光标落在它末尾，
   **不走 `keyTyped`**：不进撤销栈、不发 `ChangeEvent`、不过 `TextFieldFilter` 和长度上限（搜到一半的拼音不会触发"边输边搜"和校验）。
   组合结束把文字和选区还原成组合开始时的样子，提交的文本照常逐字 `keyTyped` 打进来——撤销、校验、过滤、最大长度全是 libGDX 原来那一套。
   `BsTextField` 给组合中的那一段画下划线；`BsTextArea` 不画（折行以后每一行的字形位置要另算）。
   新加的查询：`isComposing()`、`composingText()`。**组合期间 `getText()` 里是带着预编辑文本的**，该等的监听方用 `isComposing()` 等。
   - **libGDX 原生的 `TextField`**（工程里自己 `new TextField(...)` 的那些）：建出来以后调一句 `BsIme.watch(框)`。
     原生框拿不到内部字段，组合中的文本是整段设进去的——撤销栈会被清、那一段没有下划线；要完整的那一套换成 `BsTextField`。
3. **`teavm`：`BsJsImeBridge`**——隐藏的 textarea 和事件。这个模块没有坐标、不发到仓库，别的工程把这个文件拷过去
   （只依赖 bs-ui-core、slf4j 的 API 和 TeaVM 的 jso），在自己的网页启动器里登记一句：

   ```java
   BsJsImeBridge.register();          // 页面上的 canvas 得叫 "canvas"；不叫这个就 register("你的 id")
   ```

   bs-ui 自己的三个演示启动器都经 `WebLaunch` 登记了。

### 桥怎么工作

| 浏览器事件 | 桥做什么 |
|---|---|
| 文字框拿到 / 丢了键盘焦点 | `textarea.focus()` / `blur()`。focus 在鼠标 / 触摸的 DOM 事件里同步做（gdx-teavm 是在事件里同步派发 `touchDown` 的，手机上这样才弹得出软键盘）。没文字框聚焦时页面上没有可编辑元素，游戏按键、快捷键和原来一样 |
| 每帧 | 把 textarea 挪到光标在页面上的位置（canvas 的框 + 画布比例换算）；位置没变不动页面。组合中不挪：候选窗别跟着拼音一个字一个字地跳 |
| `compositionstart` / `compositionupdate` | `onComposition(data)` |
| `compositionend` | 先 `onComposition("")`，`data` 不是空的再 `onCommit(data)`，然后**逐字** `keyTyped`（增补区的字 libGDX 的文字框本来就收不了，跳过）；textarea 里提交下来的那段晚一拍清空 |
| 组合期间的 `keydown` / `keyup` / `keypress`，还有 `keyCode == 229` / `key == "Process"` / `isComposing` 的 | 在 `window` 的**捕获阶段** `stopPropagation()`：gdx-teavm 挂在 `document` 上的监听收不到，拼音字母不会被当成快捷键、退格不会删到框里的字。不 `preventDefault`：拦了默认动作输入法自己也不动了 |
| 不在组合期的按键 | 原样冒泡到 `document` → gdx-teavm 照旧 → `keyDown` / `keyTyped`；`beforeinput` 拦掉，普通字符不会真的进 textarea |

textarea 是透明、不接鼠标、不进 Tab 序列的，宽高留一个字那么大——**别做成 0×0 或 `display: none`**：Chrome 上零尺寸的可编辑元素不起输入法。
焦点丢到别的文字框上（连 libGDX 原生的 `TextField` 也算）时桥留着不收：接手的那个会把自己的监听换上来。
**没登记桥**的工程（拷了旧启动器的）`BsTextField` 照旧弹 `getTextInput` 那个窗，老行为不丢。

## 和 SDL3 比，还差什么

| | SDL3（桌面） | 网页这边 |
|---|---|---|
| 提交文本 | 逐字 `keyTyped` + `onTextInput` | 一样 |
| 组合中的预编辑 | 事件给应用、应用自己画 | bs-ui 文字框：原位 + 下划线（多行的没下划线）；给应用的事件同 SDL3 |
| 候选窗位置 | `SDL_SetTextInputArea` | 隐藏 textarea 挪到光标处（微软拼音实测贴着光标那一行）；别的输入法、浏览器没试 |
| 组合期间的按键 | 照发 `keyDown`，应用自己认 | 拦掉，更干净 |
| 预编辑里的光标（`start` / `length`） | 事件带 | 网页 API 不单独给，都当"整段" |
| 手机软键盘 | 不涉及 | 只接了组合和提交；不带回车 / 退格的那些按键没接 |

## 验了什么、没验什么

**验了**（2026-12-17，bs-ui 自己的发布包）：

- 无头 Chrome + CDP（走浏览器自己的输入法管线，不是手写事件）：打英文 → 组合（框里出现带下划线的拼音）→ 组合中按退格（被拦，框里的字不少）
  → 提交（换成汉字）→ 组合后取消（文字不动）→ 全选以后组合再提交（选中的被换掉）→ 在字中间组合 → 换到密码框（桥跟着换过去）→
  撤销（只退提交的那个字，拼音不在撤销栈里）。多行的 `BsTextArea`：换行以后接着组合，光标位置每一步都对。
- **真输入法**：看得见的 Chrome 窗口 + Windows 微软拼音。拼音打出来框里是带下划线的 `ni'hao`，**候选窗贴着那一行弹**；
  空格上屏、按数字选词、组合中退格、Esc 取消、回车把拼音原样上屏、切到英文模式打字母，全都对。

**没验**：Firefox、Safari；搜狗 / QQ 这些第三方输入法（候选窗位置是各输入法自己定的）；手机软键盘；靠近窗口底边时候选窗会不会被挤出屏幕。

## 以后可以做的

- 桌面 SDL3 也接到 `BsIme` 上（一个十来行的适配器）：bs-ui 的文字框在 SDL3 上也就有了预编辑和跟着光标的候选窗。
- 手机软键盘：`beforeinput` 里把退格 / 回车 / 不带组合的提交转成 `keyTyped`（要防着和桌面上的 `keypress` 重复）。
- 预编辑里的光标位置：读 textarea 的 `selectionStart`。
- `BsTextArea` 的下划线。
