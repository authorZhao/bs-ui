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

package cn.pingyuanren.teavm.ime;

import cn.pingyuanren.bs.ui.BsIme;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSProperty;
import org.teavm.jso.browser.Window;
import org.teavm.jso.dom.events.Event;
import org.teavm.jso.dom.events.EventListener;
import org.teavm.jso.dom.events.InputEvent;
import org.teavm.jso.dom.events.KeyboardEvent;
import org.teavm.jso.dom.html.HTMLCanvasElement;
import org.teavm.jso.dom.html.HTMLDocument;
import org.teavm.jso.dom.html.HTMLElement;
import org.teavm.jso.dom.html.HTMLTextAreaElement;

/**
 * 网页上的输入法桥（2026-12-17）：页面上放一个看不见的 {@code <textarea>} 顶替 canvas 当输入法的目标，
 * 组合中的文本和提交的文本从它这儿转给 libGDX——{@code BsTextField} / {@code BsTextArea} 就能像 SDL3 桌面那样输入中文。
 *
 * <p><b>为什么非得这样</b>：gdx-teavm 的 {@code WebInput} 只在 document 上听 keydown / keyup / keypress，打出来的字只从
 * keypress 来；没有组合事件，页面上也没有可编辑的元素，中文输入法根本不会在 canvas 上起组合。</p>
 *
 * <p><b>怎么工作</b>：</p>
 * <ul>
 *  <li>文字框拿到键盘焦点 → {@link #setActive} 把 textarea 聚焦（这一步在鼠标 / 触摸的 DOM 事件里同步做，手机上才弹得出软键盘）；
 *      丢了 → 取消聚焦，页面上照旧没有可编辑元素，游戏按键、快捷键不受影响。</li>
 *  <li>{@link #setCaretArea} 把 textarea 挪到光标在页面上的位置：候选窗贴着它弹。</li>
 *  <li>{@code compositionupdate} → {@code Listener.onComposition}（文字框把拼音原位显示出来）；
 *      {@code compositionend} → 先 {@code onComposition("")}，再 {@code onCommit(文本)}，然后<b>逐字</b> {@code keyTyped}
 *      ——同 SDL3 的 {@code TEXT_EDITING} / {@code TEXT_INPUT}。</li>
 *  <li>组合期间的按键在 window 的捕获阶段就 {@code stopPropagation}：gdx-teavm 挂在 document 上的监听收不到，
 *      拼音字母不会被当成快捷键、退格不会删到框里的字。</li>
 *  <li>不在组合期的按键照旧冒泡到 document，gdx-teavm 走它原来的 keypress → keyTyped；{@code beforeinput} 拦掉，
 *      普通字符不会真的进 textarea。</li>
 * </ul>
 *
 * <p>这个模块（{@code teavm}）没有坐标、不发到仓库，别的工程用的时候<b>把这个文件拷过去</b>（它只依赖 bs-ui-core、slf4j 的 API
 * 和 TeaVM 的 jso），在自己的网页启动器里登记一句：</p>
 * <pre>{@code
 * BsJsImeBridge.register();          // 页面上的 canvas 得叫 "canvas"；不叫这个就 register("你的 id")
 * }</pre>
 *
 * <p><b>没管的</b>（见 docs/web-ime.md）：手机软键盘上不带回车 / 退格的那些按键（只接了组合和提交）；预编辑文本里的光标位置
 * （网页 API 不单独给，都当"整段"）；候选窗离窗口底边太近的时候只保证 textarea 不伸出窗口。</p>
 *
 * @author authorZhao
 * @since 2026-12-17
 */
public final class BsJsImeBridge implements BsIme.Bridge {

    /** TeaVM 0.17 的 jso 里没有 CompositionEvent 这个类，自己声明一个（只用到 data）。 */
    interface JsCompositionEvent extends Event {
        @JSProperty
        String getData();
    }

    private static final Logger log = LoggerFactory.getLogger(BsJsImeBridge.class);
    private static final String[] KEY_EVENTS = {"keydown", "keypress", "keyup"};

    private final HTMLTextAreaElement area;
    private final HTMLCanvasElement canvas;
    private volatile BsIme.Bridge.Listener listener;
    private volatile boolean composing;
    /** 上回放的位置（屏幕像素）：没变就不去动页面。 */
    private float lastX = Float.NaN, lastY, lastW, lastH;

    /** 登记（页面上的 canvas 得叫 {@code "canvas"}）。 */
    public static BsJsImeBridge register() {
        return register("canvas");
    }

    /** 登记到 {@link BsIme}。{@code canvasId} 是 libGDX 那块 canvas 的 id：光标在页面上的位置要拿它的框来换算。 */
    public static BsJsImeBridge register(String canvasId) {
        BsJsImeBridge bridge = new BsJsImeBridge(canvasId);
        BsIme.register(bridge);
        return bridge;
    }

    private BsJsImeBridge(String canvasId) {
        HTMLDocument document = Window.current().getDocument();
        HTMLElement found = canvasId == null ? null : document.getElementById(canvasId);
        canvas = found != null && isCanvas(found) ? (HTMLCanvasElement) found : null;
        if (canvas == null) {
            log.warn("BsJsImeBridge: 页面上找不到 id={} 的 canvas，候选窗只能贴着窗口左上角", canvasId);
        }
        area = (HTMLTextAreaElement) (HTMLElement) document.createElement("textarea");
        init0(area);
        hook();
        log.info("BsJsImeBridge: 输入法桥挂上了（隐藏的 textarea，canvas={}{}）", canvasId,
                canvas == null ? "，没找到" : "，" + canvas.getWidth() + "×" + canvas.getHeight());
    }

    private void hook() {
        area.addEventListener("compositionstart", (EventListener<Event>) e -> composing = true);

        area.addEventListener("compositionupdate", (EventListener<JsCompositionEvent>) e -> {
            composing = true;
            String text = orEmpty(e.getData());
            if (log.isDebugEnabled()) log.debug("[ime] 组合中：{}", text);
            BsIme.Bridge.Listener l = listener;
            if (l != null) l.onComposition(text, 0, text.length());
        });

        area.addEventListener("compositionend", (EventListener<JsCompositionEvent>) e -> {
            composing = false;
            String text = orEmpty(e.getData());
            BsIme.Bridge.Listener l = listener;
            if (log.isDebugEnabled()) log.debug("[ime] 提交：{}（文字目标{}）", text, l == null ? "已经不在这个框上了，不插" : "在");
            clearLater(area);          // textarea 里提交下来的那段不要了。晚一拍清：Safari 上在事件里改值，下一回组合会出怪事
            if (l == null) return;     // 焦点已经不在这个框上了（点了别处）：这段别插到别的地方去
            l.onComposition("", 0, 0); // 组合收尾：文字框还原成组合以前的样子
            if (!text.isEmpty()) l.onCommit(text);
            type(text);                // 同 SDL3 的 TEXT_INPUT：逐字 keyTyped
        });

        // 焦点没了还在组合：当组合取消（有的浏览器这会儿不发 compositionend）
        area.addEventListener("blur", (EventListener<Event>) e -> {
            if (!composing) return;
            composing = false;
            if (log.isDebugEnabled()) log.debug("[ime] 焦点丢了，组合取消");
            BsIme.Bridge.Listener l = listener;
            if (l != null) l.onComposition("", 0, 0);
        });

        // 组合期间的按键（还有起组合的那一下 keydown：它早于 compositionstart，keyCode 是 229）别让 gdx-teavm 当成普通按键。
        // 它的监听在 document 上、冒泡阶段，在 window 的捕获阶段拦下就到不了。不 preventDefault：拦了默认动作输入法自己也不动了。
        Window window = Window.current();
        for (String type : KEY_EVENTS) {
            window.addEventListener(type, (EventListener<KeyboardEvent>) e -> {
                if (composing || e.getKeyCode() == 229 || e.isComposing() || "Process".equals(e.getKey())) {
                    e.stopPropagation();
                }
            }, true);
        }

        // 不在组合期的输入别真进 textarea。组合期的 beforeinput 不能碰：拦了输入法就断了
        area.addEventListener("beforeinput", (EventListener<InputEvent>) e -> {
            if (!composing) e.preventDefault();
        });

        // 窗口大小变了（画布跟着窗口走的工程，比如 java-decompile）：画布上的坐标没变，页面上量的位置也变了，缓存的作废
        window.addEventListener("resize", (EventListener<Event>) e -> lastX = Float.NaN);
    }

    @Override
    public void setListener(BsIme.Bridge.Listener listener) {
        this.listener = listener;
    }

    @Override
    public void setActive(boolean active) {
        if (active) area.focus();
        else blurIfFocused(area);
    }

    @Override
    public void setCaretArea(float x, float y, float width, float height) {
        if (x == lastX && y == lastY && width == lastW && height == lastH) return;
        lastX = x;
        lastY = y;
        lastW = width;
        lastH = height;
        place0(area, canvas, x, y, width, height);
    }

    /** 提交的文本逐字送进输入处理器：同 keypress 那条路（一次一个 char，增补区的字 libGDX 的文字框本来就收不了）。 */
    private static void type(String text) {
        InputProcessor processor = Gdx.input == null ? null : Gdx.input.getInputProcessor();
        if (processor == null || text.isEmpty()) return;
        try {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isSurrogate(c)) {
                    i++;
                    continue;
                }
                processor.keyTyped(c);
            }
        } catch (Throwable t) {
            log.error("[ime] 提交的文本送不进输入处理器：{}", text, t);
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    /** 建输入法目标：透明、不接鼠标、不进 Tab 序列，挂在 body 上。 */
    @JSBody(params = "area", script =
            "area.id = 'bs-ime-target';\n"
            + "area.setAttribute('autocomplete', 'off');\n"
            + "area.setAttribute('autocapitalize', 'off');\n"
            + "area.setAttribute('autocorrect', 'off');\n"
            + "area.setAttribute('spellcheck', 'false');\n"
            + "area.setAttribute('tabindex', '-1');\n"
            + "area.setAttribute('aria-hidden', 'true');\n"
            // 宽高留一个字那么大：Chrome 上零尺寸（或者 display:none）的可编辑元素不起输入法
            + "area.style.cssText = 'position:fixed;left:0;top:0;width:16px;height:20px;padding:0;margin:0;border:0;outline:0;"
            + "resize:none;overflow:hidden;white-space:pre;opacity:0;pointer-events:none;z-index:-1;"
            + "color:transparent;background:transparent;caret-color:transparent;';\n"
            + "document.body.appendChild(area);")
    private static native void init0(HTMLTextAreaElement area);

    /** 挪到光标在页面上的位置。x / y / w / h 是屏幕像素（canvas 画布的坐标，原点在左上）。 */
    @JSBody(params = {"area", "canvas", "x", "y", "w", "h"}, script =
            "var rect = canvas ? canvas.getBoundingClientRect() : {left: 0, top: 0, width: window.innerWidth, height: window.innerHeight};\n"
            + "var cw = (canvas && canvas.width) ? canvas.width : rect.width;\n"
            + "var ch = (canvas && canvas.height) ? canvas.height : rect.height;\n"
            + "var sx = rect.width / cw, sy = rect.height / ch;\n"
            + "var size = Math.max(12, Math.min(64, h * sy));\n"
            + "size = Math.round(size);\n"
            + "area.style.fontSize = size + 'px';\n"
            + "area.style.lineHeight = size + 'px';\n"
            + "area.style.height = size + 'px';\n"
            + "area.style.width = Math.max(8, Math.round(size * 0.5)) + 'px';\n"
            + "var px = rect.left + x * sx;\n"
            + "var py = rect.top + y * sy - 2;\n"
            + "px = Math.max(0, Math.min(px, window.innerWidth - 40));\n"
            + "if (py + size > window.innerHeight) py = Math.max(0, window.innerHeight - size);\n"
            + "area.style.left = px + 'px';\n"
            + "area.style.top = py + 'px';")
    private static native void place0(HTMLTextAreaElement area, HTMLCanvasElement canvas, float x, float y, float w, float h);

    @JSBody(params = "area", script = "if (document.activeElement === area) area.blur();")
    private static native void blurIfFocused(HTMLTextAreaElement area);

    @JSBody(params = "area", script = "setTimeout(function () { area.value = ''; }, 0);")
    private static native void clearLater(HTMLTextAreaElement area);

    @JSBody(params = "el", script =
            "return typeof HTMLCanvasElement !== 'undefined' && el instanceof HTMLCanvasElement;")
    private static native boolean isCanvas(HTMLElement el);
}
