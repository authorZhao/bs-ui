# IME input on the web (TeaVM): why it did not work, and how it works now

English | **[中文](./web-ime.md)**

Typing Chinese into a text field on the web (IME composition) works since bs-ui 0.4.17: the pinyin shows up in the field with an underline,
the candidate window sits next to the caret, and the committed text behaves exactly like typed text. It mirrors what SDL3 does on the desktop
(gdx-backend's `Sdl3TextInputDelegate`).

## Summary

- **The root cause was not in bs-ui but in gdx-teavm's input backend**: it only listens for `keydown` / `keyup` / `keypress` on `document`,
  and characters come solely from the `keypress` `charCode`. There are no composition events, and nothing on the page is editable —
  a canvas is not an editing target, so an IME never starts a composition on it. Latin text works because `keypress` still fires; with a Chinese IME on,
  the browser sends a `keydown` with keyCode 229 and no `keypress`, so libGDX only gets a stream of `keyDown(letter)` and not a single character.
- **The "text field is a popup" behaviour was bs-ui's fallback** (`WebIme`): on WebGL a click on a text field called `Gdx.input.getTextInput`.
  It is still there, but only for projects that do not register an IME bridge.
- **Upstream is the same** (checked gdx-teavm `master` on 2026-12-17, same spot as 1.7.1). Upgrading does not help.
- **The fix** is the one every canvas application uses (Monaco, Figma, Unity / Godot on the web…): an invisible `<textarea>` stands in for the canvas
  as the IME's target, and hands composition events and committed text to libGDX.

## What SDL3 does (the target)

Code: gdx-backend `sdl3/…/SDL3Input.java`, gdx-md `sdl3/…/DeskImeBridge.java` and `core/…/edit/ImeBridge.java`.

| SDL | Backend (`SDL3Input`) | Web, now |
|---|---|---|
| `SDL_StartTextInput` when the window is created | — | the hidden textarea is focused whenever a text field has keyboard focus |
| `SDL_EVENT_TEXT_INPUT` | one `keyTyped` per character, then `onTextInput(whole text)` | same: `onCommit(whole text)`, then `keyTyped` per character |
| `SDL_EVENT_TEXT_EDITING` | only `onTextEditing(text, start, length)`, **not** `keyTyped` | same: `onComposition(text)`, not `keyTyped`; the field draws it itself |
| `SDL_SetTextInputArea` | `setTextInputRectangle(x, top, w, h)` | the textarea is moved to where the caret is on the page |

## How it works

Three parts; nothing else changed:

1. **`core`: `BsIme`** — the bridge interface (additions only). A platform registers one (`BsIme.register(bridge)`) and `BsTextField` / `BsTextArea` use it:
   - `Bridge.Listener.onComposition(text, start, length)`: the preedit text changed; an empty string means the composition ended.
   - `Bridge.Listener.onCommit(text)`: a piece of text was committed. The backend also delivers it one `keyTyped` per character, so this is only a notification.
   - `setListener` / `setActive` (whether there is a text target) / `setCaretArea` (where the caret is on screen, so the candidate window can follow).
2. **`core`: `BsTextField` / `BsTextArea`** — in-place composition. When the composition starts the field remembers both ends and its state;
   whenever the preedit changes it is placed into the text with the caret at its end, **without going through `keyTyped`**: no undo entry,
   no `ChangeEvent`, no `TextFieldFilter` or max-length check (half-typed pinyin does not trigger search-as-you-type or validation).
   When the composition ends the text and selection are restored to what they were, and the committed text arrives as ordinary `keyTyped` calls —
   undo, validation, filtering and max length are exactly libGDX's own.
   `BsTextField` underlines the preedit; `BsTextArea` does not (glyph positions per wrapped line would have to be computed separately).
   New queries: `isComposing()`, `composingText()`. **While composing, `getText()` contains the preedit text** — listeners that should wait use `isComposing()`.
   - **A plain libGDX `TextField`** (ones the project created with `new TextField(...)`): call `BsIme.watch(field)` once after creating it.
     The internals of a plain field are not reachable, so the preedit is set as a whole — the undo stack is cleared and there is no underline;
     for the complete behaviour switch to `BsTextField`.
3. **`teavm`: `BsJsImeBridge`** — the hidden textarea and its events. The module has no coordinates and is not published, so another project copies
   this one file (it only depends on bs-ui-core, the slf4j API and TeaVM's jso) and registers it in its web launcher:

   ```java
   BsJsImeBridge.register();          // the canvas on the page has to be called "canvas"; otherwise register("your id")
   ```

   bs-ui's own three demo launchers register it through `WebLaunch`.

### What the bridge does

| Browser event | What the bridge does |
|---|---|
| A text field gains / loses keyboard focus | `textarea.focus()` / `blur()`. focus happens synchronously inside the mouse / touch DOM event (gdx-teavm dispatches `touchDown` synchronously; that is what makes a soft keyboard come up on mobile). With no text field focused there is no editable element on the page — game keys and shortcuts behave as before |
| Every frame | Moves the textarea to where the caret is on the page (canvas rect + backing-store ratio); does not touch the page when nothing changed. Not moved during a composition: the candidate window should not jump letter by letter |
| `compositionstart` / `compositionupdate` | `onComposition(data)` |
| `compositionend` | `onComposition("")` first, then `onCommit(data)` if it is not empty, then **`keyTyped` per character** (characters outside the basic plane are skipped — libGDX's text fields cannot take them anyway); the text the browser put into the textarea is cleared one tick later |
| `keydown` / `keyup` / `keypress` during a composition, and any key event with `keyCode == 229`, `key == "Process"` or `isComposing` | `stopPropagation()` in the **capture phase on `window`**: the listeners gdx-teavm put on `document` never see them, so pinyin letters are not taken for shortcuts and backspace does not delete from the field. No `preventDefault()` — cancelling the default action stops the IME itself |
| Keys outside a composition | Bubble to `document` as before → gdx-teavm → `keyDown` / `keyTyped`; `beforeinput` is cancelled so plain characters never really enter the textarea |

The textarea is transparent, ignores the mouse, stays out of the tab order and is about one character in size — **do not make it 0×0 or `display: none`**:
in Chrome a zero-size editable element does not get IME input.
When focus moves to another text field (including a plain libGDX `TextField`) the bridge stays: the field taking over swaps in its own listener.
A project that does **not** register a bridge (an old launcher) still gets the `getTextInput` popup — the old behaviour is not lost.

## Compared with SDL3

| | SDL3 (desktop) | Web |
|---|---|---|
| Committed text | `keyTyped` per character + `onTextInput` | same |
| Preedit | event to the app, the app draws it | bs-ui text fields: in place + underline (not in the multi-line one); the event to the app is the same as SDL3's |
| Candidate window position | `SDL_SetTextInputArea` | hidden textarea moved to the caret (Microsoft Pinyin measured: right under the caret's line); other IMEs and browsers not tried |
| Keys during a composition | `keyDown` is delivered, the app tells them apart | suppressed — cleaner |
| Caret inside the preedit (`start` / `length`) | in the event | not available from the web API; always treated as "the whole preedit" |
| Mobile soft keyboards | n/a | only composition and commit are wired; keys such as backspace / enter that come without key events are not |

## Verified / not verified

**Verified** (2026-12-17, on bs-ui's own release package):

- Headless Chrome + CDP (through the browser's own IME pipeline, not hand-made events): typing Latin → composition (pinyin with an underline appears
  in the field) → backspace during the composition (suppressed, the field keeps its text) → commit (turned into Chinese) → cancel (text unchanged)
  → select all, compose, commit (the selection is replaced) → composing in the middle of the text → moving to the password field (the bridge follows) →
  undo (only the committed character goes away; the pinyin never entered the undo stack). The multi-line `BsTextArea`: composing after a line break,
  caret position right at every step.
- **Real IME**: a visible Chrome window with Microsoft Pinyin on Windows. The pinyin shows in the field as `ni'hao` with an underline and
  **the candidate window opens right under that line**; space commits, a number key picks a candidate, backspace during the composition, Esc cancels,
  Enter commits the raw pinyin, and letters typed in the IME's English mode all behave.

**Not verified**: Firefox, Safari; third-party IMEs such as Sogou / QQ (where the candidate window goes is up to each IME); mobile soft keyboards;
what happens to the candidate window when the caret is close to the bottom of the window.

## Possible follow-ups

- Wire desktop SDL3 to `BsIme` as well (a tiny adapter): bs-ui's text fields would then get preedit and a caret-following candidate window on SDL3 too.
- Mobile soft keyboards: turn backspace / enter / commits without a composition from `beforeinput` into `keyTyped` (guarding against duplicates
  with the desktop `keypress` path).
- Caret inside the preedit: read the textarea's `selectionStart`.
- The underline in `BsTextArea`.
