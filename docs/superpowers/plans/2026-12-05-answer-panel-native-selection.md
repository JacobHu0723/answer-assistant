# 答案浮窗原生文字选中 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让答案浮窗里的文字支持系统原生选中：长按选中、系统浮动菜单、可拖动的选区手柄。

**Architecture:** `AnswerPanelWindow` 从裸 `WindowManager.addView` 改为 `Dialog` 承载（Dialog 给 WebView 提供 DecorView，Chromium 的 floating ActionMode 才有宿主）。窗口默认不可聚焦；手指按到答案正文时，在子 View 收到 `ACTION_DOWN` 之前清掉 `FLAG_NOT_FOCUSABLE`（该时机由现有 `OverlayComposeView.dispatchTouchEvent` 已经保证）。IME 与选区两种聚焦原因合并进一个纯 Kotlin 状态机。渲染页在选区存在时暂缓重绘，避免 `innerHTML` 重建清掉选区。

**Tech Stack:** Kotlin、WindowManager + Dialog、Compose、WebView/Chromium ActionMode、JUnit4 + Truth + Robolectric + Compose UI Test、真机 instrumentation。

**Spec:** `docs/superpowers/specs/2026-12-05-answer-panel-native-selection-design.md`

## Global Constraints

- 只改答案面板的窗口承载、焦点与渲染协作。`OverlayController`、`ControlPillWindow`、`DragHintWindow`、截图隐藏/恢复语义、停靠动画不动。
- 任一时刻只有一路作答；关闭、停靠、隐藏截图、旋转重建都要释放焦点并清掉页面选区。
- 隐私红线：不隐藏录屏指示；不绕过 `FLAG_SECURE`；不做 root/Xposed 注入；Key 与截图内容不进日志。
- 动效只动 `graphicsLayer` / View 的 translation、scale、alpha，≤300ms；尊重系统「移除动画」。
- 代码注释英文，UI 文案中文，提交信息英文（Conventional Commits，首行 ≤72 字符）。
- 当前分支 `master`（项目既定工作流：git log 里的功能提交都在 master）。一个提交 = 一个连贯主题。
- 测试设备：`f9ed1c2`（有线，23013RK75C / Android 15 / 1440×3200 @560dpi）。**禁止** `adb disconnect`、`adb kill-server`。
- 真机测试需要 `SYSTEM_ALERT_WINDOW`；重装后可能被清掉，必须重新授权，否则测试静默 skip。
- `/data` 接近满：APK 先 `adb push` 到 `/data/local/tmp` 再 `pm install -r -t`，不要直接 install 本地路径。
- 提交前 `./gradlew.bat test` 全量绿；UI 改动必须 `installDebug` 后真机核对，布局用像素测量判断。
- 临时截图放 `.tmp-screens/`，不提交；调试日志确认后立刻删掉。

### 设备测试通用命令

```bash
ADB="C:/AndroidSDK/platform-tools/adb.exe"

# 库模块的 androidTest APK 自带被测代码，不需要装 :app
./gradlew.bat :core:overlay:assembleDebugAndroidTest
MSYS_NO_PATHCONV=1 "$ADB" -s f9ed1c2 push core/overlay/build/outputs/apk/androidTest/debug/overlay-debug-androidTest.apk /data/local/tmp/overlay-test.apk
MSYS_NO_PATHCONV=1 "$ADB" -s f9ed1c2 shell pm install -r -t /data/local/tmp/overlay-test.apk
MSYS_NO_PATHCONV=1 "$ADB" -s f9ed1c2 shell appops set com.jacob.answerassistant.overlay.test SYSTEM_ALERT_WINDOW allow
MSYS_NO_PATHCONV=1 "$ADB" -s f9ed1c2 shell am instrument -w \
  -e class 'com.jacob.answerassistant.overlay.OverlayWindowDeviceTest#<test>' \
  com.jacob.answerassistant.overlay.test/androidx.test.runner.AndroidJUnitRunner
```

render 模块把前四行的 `:core:overlay` / `overlay` 换成 `:core:render` / `render`，包名换成 `com.jacob.answerassistant.render.test`，不需要 appops。

## Review Focus

1. **流式追加时已有选区**：正文在用户手指下被 `innerHTML` 重建 → 选区消失、内容跳变。预期：选区存在期间不动 DOM，选区清空后再补上。→ Task 4。
2. **没有答案的空态 / 错误态**：正文区里只有按钮或占位文字，按下**不得**抢走下层 App 的焦点；预期焦点只在有可选中答案时出现。→ Task 2。
3. **选区存在时点头部按钮**（截图 / 关闭）：预期按钮照常触发，释放焦点不能吃掉这一下。→ Task 3。
4. **输入法展开时按正文**：预期输入框失焦、键盘收起，窗口保持可聚焦但不走 `ADJUST_RESIZE`。→ Task 2 / Task 3。
5. **停靠 / 截图隐藏 / 旋转重建时选区仍在**：预期释放焦点并清掉页面选区，恢复后不残留手柄。→ Task 2 / Task 3 / Task 4。

## File Structure

```
core/overlay/src/main/res/values/themes.xml                    新增：PanelDialog 主题
core/overlay/src/main/java/.../overlay/PanelDialog.kt           新增：只暴露 outside-touch / back
core/overlay/src/main/java/.../overlay/PanelFocusState.kt       新增：纯焦点状态机
core/overlay/src/main/java/.../overlay/PanelTouchZone.kt        新增：纯 y 坐标分区
core/overlay/src/main/java/.../overlay/PanelSelectableAnswer.kt 新增：正文里是否有可选中的答案
core/overlay/src/main/java/.../overlay/AnswerPanelWindow.kt     改：Dialog 承载、焦点、选区释放
core/overlay/src/main/java/.../overlay/ui/AnswerPanelContent.kt 改：两个 token + 选区回调
core/render/src/main/java/.../render/RenderBridge.kt            改：选区回调 + clearSelection
core/render/src/main/java/.../render/AnswerWebView.kt           改：透传选区回调 + clear token
core/render/src/main/assets/render/render.js                    改：选区上报、暂缓重绘、clearSelection
core/overlay/src/test/java/.../overlay/PanelFocusStateTest.kt   新增：JVM
core/overlay/src/test/java/.../overlay/PanelTouchZoneTest.kt    新增：JVM
core/overlay/src/test/java/.../overlay/PanelSelectableAnswerTest.kt 新增：JVM
core/overlay/src/testDebug/java/.../overlay/ui/AnswerPanelContentFocusTest.kt 新增：Robolectric
core/overlay/src/androidTest/java/.../overlay/OverlayWindowDeviceTest.kt       改：新增 10 个测试、改写 1 个
core/render/src/androidTest/java/.../render/AnswerWebViewTest.kt              改：新增 2 个测试
docs/superpowers/specs/2026-12-05-answer-panel-native-selection-design.md     改：同步实现细节
```

---

### Task 1: Dialog 承载，长按能选中

**Files:**
- Create: `core/overlay/src/main/res/values/themes.xml`
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt`
- Test: `core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt`

**Interfaces:**
- Produces: `@VisibleForTesting internal val AnswerPanelWindow.rootView: View?`；`R.style.Theme_AnswerAssistant_PanelDialog`。
- 本任务保留 `activateInputFocus()` / `deactivateInputFocus()` 的对外签名与行为，只把窗口写入换成 Dialog；焦点重构在 Task 2。

- [ ] **Step 1: 写会失败的真机测试**

先加一个纯访问器（测试脚手架，不改行为）：

```kotlin
@VisibleForTesting
internal val rootView: View?
    get() = root
```

在 `OverlayWindowDeviceTest` 里加测试与 helper：

```kotlin
@Test
fun a_long_press_in_the_answer_body_creates_a_native_text_selection() {
    val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
    panel = window
    onMain {
        window.show(PanelUiState(lastAnswer = "## 第 1 题\n\n答案：长按这段文字应当选中它。"))
    }
    awaitLaidOut(window)
    settle()

    val webView = awaitAnswerWebView(window)
    awaitJsContains(webView, "长按这段文字")
    val (x, y) = textPointOnScreen(webView)
    longPress(x, y)
    settle(1200)

    val selection = evalJs(webView, SELECTION_TEXT_SCRIPT)
    assertTrue("long press must leave text selected, was '$selection'", selection.isNotBlank())
}

private fun awaitAnswerWebView(window: AnswerPanelWindow): WebView {
    var webView: WebView? = null
    awaitTrue {
        webView = window.rootView?.let(::findWebView)
        webView != null
    }
    return webView ?: error("no WebView in the panel")
}

private fun findWebView(view: View): WebView? {
    if (view is WebView) return view
    if (view is ViewGroup) {
        for (index in 0 until view.childCount) {
            findWebView(view.getChildAt(index))?.let { return it }
        }
    }
    return null
}

/** CSS px → device px through devicePixelRatio, plus the WebView's screen origin. */
private fun textPointOnScreen(webView: WebView): Pair<Float, Float> {
    val array = JSONArray(evalJs(webView, TEXT_POINT_SCRIPT))
    val location = IntArray(2)
    instrumentation.runOnMainSync { webView.getLocationOnScreen(location) }
    val dpr = array.getDouble(2).toFloat()
    return (location[0] + array.getDouble(0).toFloat() * dpr) to
        (location[1] + array.getDouble(1).toFloat() * dpr)
}

private fun longPress(x: Float, y: Float) {
    val downTime = SystemClock.uptimeMillis()
    inject(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0))
    SystemClock.sleep(LONG_PRESS_HOLD_MS)
    inject(
        MotionEvent.obtain(
            downTime, downTime + LONG_PRESS_HOLD_MS, MotionEvent.ACTION_UP, x, y, 0,
        ),
    )
}

/** Polls the page from the test thread; never call this from inside [awaitTrue]. */
private fun awaitJsContains(webView: WebView, expected: String, timeoutMs: Long = 10_000) {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < deadline) {
        if (evalJs(webView, CONTENT_TEXT_SCRIPT).contains(expected)) return
        Thread.sleep(50)
    }
    throw AssertionError("page never contained '$expected'")
}

private fun evalJs(webView: WebView, script: String): String {
    val latch = CountDownLatch(1)
    var result: String? = null
    instrumentation.runOnMainSync {
        webView.evaluateJavascript(script) { value ->
            result = value
            latch.countDown()
        }
    }
    assertTrue("evaluateJavascript timed out for: $script", latch.await(5, TimeUnit.SECONDS))
    val value = result ?: return ""
    if (value == "null") return ""
    return runCatching {
        when (val decoded = JSONTokener(value).nextValue()) {
            is String -> decoded
            else -> decoded.toString()
        }
    }.getOrDefault(value)
}
```

companion 里补常量：

```kotlin
const val LONG_PRESS_HOLD_MS = 1_000L
const val CONTENT_TEXT_SCRIPT = "document.getElementById('content').innerText"
const val SELECTION_TEXT_SCRIPT = "String(window.getSelection())"
const val TEXT_POINT_SCRIPT =
    "(function(){var n=document.querySelector('#content p')||document.getElementById('content');" +
        "var r=n.getBoundingClientRect();return JSON.stringify([" +
        "r.left+Math.min(r.width/4,40),r.top+r.height/2,window.devicePixelRatio]);})()"
```

新 import：`android.view.View`、`android.view.ViewGroup`、`android.webkit.WebView`、`org.json.JSONArray`、`org.json.JSONTokener`、`java.util.concurrent.CountDownLatch`、`java.util.concurrent.TimeUnit`。

- [ ] **Step 2: 跑测试确认 RED**

构建、安装、跑这一条（命令见「设备测试通用命令」）。

Expected: FAIL，消息 `long press must leave text selected, was ''`。如果报的是 `no WebView in the panel`，先修 `awaitAnswerWebView`。

- [ ] **Step 3: 建 Dialog 主题**

`core/overlay/src/main/res/values/themes.xml`：

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!--
      Hosts the answer panel in a Dialog so the WebView gets the DecorView Chromium needs for
      its floating ActionMode. Non-floating and fully transparent: geometry, dim and animation
      belong to AnswerPanelWindow, not to the dialog theme.
    -->
    <style name="Theme.AnswerAssistant.PanelDialog" parent="android:Theme.DeviceDefault.NoActionBar">
        <item name="android:windowIsFloating">false</item>
        <item name="android:windowBackground">@android:color/transparent</item>
        <item name="android:backgroundDimEnabled">false</item>
        <item name="android:windowNoTitle">true</item>
        <item name="android:windowAnimationStyle">@null</item>
        <item name="android:windowContentOverlay">@null</item>
    </style>
</resources>
```

- [ ] **Step 4: 把 `show()` 的窗口换成 Dialog**

删掉 `private val windowManager`（第 87 行）。加字段 `private var dialog: Dialog? = null`。

`show()` 中从 `val layoutParams = WindowManager.LayoutParams(...)` 到 `windowManager.addView(...)` 的一段替换为下面的结构（`owner`、`dragInterceptor`、`windowView` 的构造保持原样，放在 Dialog 创建之前）：

```kotlin
val panelW = panelWidth
val panelH = panelHeight

val dialog = Dialog(context, R.style.Theme_AnswerAssistant_PanelDialog).apply {
    setCancelable(false)
    setCanceledOnTouchOutside(false)
    setContentView(windowView)
}
val dialogWindow = dialog.window
if (dialogWindow == null) {
    owner.destroy()
    return
}
dialogWindow.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
dialogWindow.setGravity(Gravity.TOP or Gravity.START)
dialogWindow.setFormat(PixelFormat.TRANSLUCENT)
dialogWindow.setBackgroundDrawableResource(android.R.color.transparent)
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    // No decor insets: the panel content must start exactly at the window frame origin.
    dialogWindow.setDecorFitsSystemWindows(false)
}
dialogWindow.attributes = dialogWindow.attributes.apply {
    width = panelW
    height = panelH
    x = context.dp(PANEL_HORIZONTAL_MARGIN_DP / 2f)
    y = lastPanelY
    // x/y stay screen-relative exactly like the previous addView window; only a drag may leave
    // the display, through FLAG_LAYOUT_NO_LIMITS (OverlayWindowFlags).
    flags = flags or
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
}

val added = runCatching { dialog.show() }.isSuccess
if (!added) {
    owner.destroy()
    return
}
root = windowView
// Window.attributes is the live object the window actually holds; the object assigned above is
// only copied into it. Every later write goes through applyLayout().
params = dialogWindow.attributes
this.dialog = dialog
lifecycleOwner = owner
attached = true
hidden = false
hiddenConfirmed = false
docked = false
windowView.translationX = 0f
windowView.alpha = 1f
onPanelVisibleChanged(true)
playEntrance(windowView)
```

- [ ] **Step 5: 用 `applyLayout()` 替换全部 `windowManager.updateViewLayout`**

加私有方法：

```kotlin
/** Pushes the panel's current frame and flags to the dialog window. */
private fun applyLayout(): Boolean {
    val window = dialog?.window ?: return false
    val layoutParams = params ?: return false
    return runCatching { window.setAttributes(layoutParams) }.isSuccess
}
```

把 8 处 `windowManager.updateViewLayout(view, layoutParams)` 改为 `applyLayout()`：`undock()`、`dockTo()` 两处、`animateTo()` 两处、`reanchor()`、`moveBy()`。`setHidden()` 两处改为 `return applyLayout()` / `val confirmed = applyLayout()`。

`remove()` 改为：

```kotlin
fun remove() {
    dismissing = false
    dismissalToken += 1
    dismissCallback = null
    cancelAnimations()
    deactivateInputFocus()
    hideIme()
    runCatching { dialog?.dismiss() }
    dialog = null
    lifecycleOwner?.destroy()
    root = null
    lifecycleOwner = null
    params = null
    attached = false
    hidden = false
    hiddenConfirmed = false
    inputFocusable = false
    docked = false
    dragHintShowing = false
}
```

`hideIme()` 第一行加守卫：`val token = view.windowToken ?: return`。

新 import：`android.app.Dialog`、`android.os.Build`。

- [ ] **Step 6: 跑新测试确认 GREEN，再跑整个类**

Expected: 新测试 PASS；`OverlayWindowDeviceTest` 全类 PASS（含拖出屏幕、停靠、隐藏恢复、输入焦点）。

若有失败，先确认 `params` 取的是 `dialogWindow.attributes`（live 对象），不要改测试。若 `panel_dragged_past_the_left_edge_really_hangs_off_screen` 报 `contentX >= 0`，说明 Dialog 窗口被系统 fit 回屏幕内：检查主题的 `windowIsFloating=false` 是否真的生效、`FLAG_LAYOUT_NO_LIMITS` 是否写进了 `window.attributes`（`dragBy` 里 `withNoLimits` 之后必须 `applyLayout()`）。

- [ ] **Step 7: 提交**

```bash
git add core/overlay/src/main/res/values/themes.xml \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt \
  core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt
git commit -m "feat: host the answer panel in a dialog so text selection works"
```

---

### Task 2: 焦点状态机 + 分区 + 按需聚焦

**Files:**
- Create: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelFocusState.kt`
- Create: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelTouchZone.kt`
- Create: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelSelectableAnswer.kt`
- Create: `core/overlay/src/test/java/com/jacob/answerassistant/overlay/PanelFocusStateTest.kt`
- Create: `core/overlay/src/test/java/com/jacob/answerassistant/overlay/PanelTouchZoneTest.kt`
- Create: `core/overlay/src/test/java/com/jacob/answerassistant/overlay/PanelSelectableAnswerTest.kt`
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt`
- Test: `core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt`

**Interfaces:**
- Produces: `internal class PanelFocusState`，含 `enum class Reason { NONE, IME, SELECTION }`、`reason`、`isFocusable`、`onBodyDown()`、`onInputDown()`、`onHeaderDown()`、`onOutsideTouch()`、`onInputFocus(Boolean)`、`onSelectionChanged(Boolean)`、`clear()`。
- Produces: `internal enum class PanelTouchZone { HEADER, BODY, INPUT }`、`internal fun panelTouchZone(y: Float, heightPx: Int, headerPx: Int, inputZonePx: Int): PanelTouchZone`。
- Produces: `internal fun panelHasSelectableAnswer(state: SessionState, lastAnswer: String?, localError: String?): Boolean`。
- Produces: `AnswerPanelWindow.watchesOutsideTouches`、`windowSoftInputMode`（`@VisibleForTesting`）。
- Consumes: Task 1 的 `rootView`、`applyLayout()`。

- [ ] **Step 1: 写失败的 JVM 测试**

`PanelFocusStateTest.kt`：

```kotlin
class PanelFocusStateTest {

    private val state = PanelFocusState()

    @Test
    fun body_press_requests_selection_focus() {
        state.onBodyDown()
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
        assertTrue(state.isFocusable)
    }

    @Test
    fun input_press_requests_ime_focus() {
        state.onInputDown()
        assertEquals(PanelFocusState.Reason.IME, state.reason)
    }

    @Test
    fun input_blur_releases_only_its_own_reason() {
        state.onBodyDown()
        state.onInputFocus(false)
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
    }

    @Test
    fun an_empty_selection_before_any_selection_keeps_focus() {
        // A DOWN on an existing selection collapses it and fires selectionchange(false) before
        // the new long press selects anything; that must not drop the focus we just took.
        state.onBodyDown()
        state.onSelectionChanged(false)
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
    }

    @Test
    fun a_cleared_selection_after_a_selection_releases_focus() {
        state.onBodyDown()
        state.onSelectionChanged(true)
        state.onSelectionChanged(false)
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
        assertFalse(state.isFocusable)
    }

    @Test
    fun a_selection_that_reappears_refocuses() {
        state.onBodyDown()
        state.onSelectionChanged(true)
        state.onSelectionChanged(false)
        state.onSelectionChanged(true)
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
    }

    @Test
    fun a_header_press_releases_every_reason() {
        state.onInputDown()
        state.onHeaderDown()
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
        state.onBodyDown()
        state.onHeaderDown()
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
    }

    @Test
    fun an_outside_touch_releases_every_reason() {
        state.onBodyDown()
        state.onOutsideTouch()
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
    }
}
```

`PanelTouchZoneTest.kt`：

```kotlin
class PanelTouchZoneTest {

    @Test
    fun the_zones_split_at_the_header_and_input_edges() {
        val height = 1000
        val header = 100
        val inputZone = 150
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(0f, height, header, inputZone))
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(100f, height, header, inputZone))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(101f, height, header, inputZone))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(849f, height, header, inputZone))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(850f, height, header, inputZone))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(999f, height, header, inputZone))
    }

    @Test
    fun the_input_zone_wins_when_the_window_is_shorter_than_both_zones() {
        // Same precedence as the pre-selection onDown check: the composer is the bottom strip.
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(60f, 120, 100, 50))
    }
}
```

`PanelSelectableAnswerTest.kt`：

```kotlin
class PanelSelectableAnswerTest {

    @Test
    fun an_idle_panel_with_a_retained_answer_is_selectable() {
        assertTrue(panelHasSelectableAnswer(SessionState.Idle, lastAnswer = "答案", localError = null))
    }

    @Test
    fun an_empty_panel_is_not_selectable() {
        assertFalse(panelHasSelectableAnswer(SessionState.Idle, lastAnswer = null, localError = null))
    }

    @Test
    fun a_capture_error_hides_the_answer() {
        assertFalse(
            panelHasSelectableAnswer(SessionState.Idle, lastAnswer = "答案", localError = "截图失败"),
        )
    }

    @Test
    fun a_streaming_answer_stays_selectable_even_with_a_local_error() {
        assertTrue(
            panelHasSelectableAnswer(
                SessionState.Streaming("s1", answer = "答案", reasoning = ""),
                lastAnswer = null,
                localError = "截图失败",
            ),
        )
    }

    @Test
    fun a_configuration_error_is_not_selectable() {
        assertFalse(
            panelHasSelectableAnswer(
                SessionState.Error(sessionId = "", message = "未配置 Key", kind = AiErrorKind.AUTH),
                lastAnswer = "答案",
                localError = null,
            ),
        )
    }

    @Test
    fun a_session_error_that_still_shows_the_answer_is_selectable() {
        assertTrue(
            panelHasSelectableAnswer(
                SessionState.Error(sessionId = "s1", message = "网络中断", kind = AiErrorKind.NETWORK),
                lastAnswer = "答案",
                localError = null,
            ),
        )
    }

    @Test
    fun a_blank_streaming_answer_falls_back_to_the_retained_answer() {
        assertTrue(
            panelHasSelectableAnswer(
                SessionState.Streaming("s1", answer = "", reasoning = "思考中"),
                lastAnswer = "上一轮的答案",
                localError = null,
            ),
        )
    }
}
```

- [ ] **Step 2: 跑测试确认 RED**

```bash
./gradlew.bat :core:overlay:testDebugUnitTest \
  --tests '*PanelFocusStateTest*' --tests '*PanelTouchZoneTest*' --tests '*PanelSelectableAnswerTest*'
```

Expected: 编译失败（`Unresolved reference: PanelFocusState` / `panelTouchZone`）。

- [ ] **Step 3: 实现三个纯 Kotlin 单元**

`PanelFocusState.kt`：

```kotlin
/** What the answer panel's temporary window focus is for. */
internal class PanelFocusState {

    enum class Reason { NONE, IME, SELECTION }

    var reason: Reason = Reason.NONE
        private set

    val isFocusable: Boolean
        get() = reason != Reason.NONE

    /** True once the current body gesture produced a non-empty selection. */
    private var selectionSeen = false

    fun onBodyDown() {
        selectionSeen = false
        reason = Reason.SELECTION
    }

    fun onInputDown() {
        selectionSeen = false
        reason = Reason.IME
    }

    fun onHeaderDown() = clear()

    fun onOutsideTouch() = clear()

    fun onInputFocus(focused: Boolean) {
        if (focused) {
            reason = Reason.IME
        } else if (reason == Reason.IME) {
            reason = Reason.NONE
        }
    }

    fun onSelectionChanged(hasSelection: Boolean) {
        if (hasSelection) {
            selectionSeen = true
            reason = Reason.SELECTION
            return
        }
        if (!selectionSeen) return
        selectionSeen = false
        if (reason == Reason.SELECTION) reason = Reason.NONE
    }

    fun clear() {
        selectionSeen = false
        reason = Reason.NONE
    }
}
```

`PanelTouchZone.kt`：

```kotlin
internal enum class PanelTouchZone { HEADER, BODY, INPUT }

/**
 * Which part of the panel a touch at [y] belongs to. Height and zones are content pixels, the
 * same coordinate space as the panel's touch stream.
 */
internal fun panelTouchZone(
    y: Float,
    heightPx: Int,
    headerPx: Int,
    inputZonePx: Int,
): PanelTouchZone = when {
    y >= heightPx - inputZonePx -> PanelTouchZone.INPUT
    y <= headerPx -> PanelTouchZone.HEADER
    else -> PanelTouchZone.BODY
}
```

`PanelSelectableAnswer.kt`：

```kotlin
/**
 * True when the panel body currently renders the answer WebView, i.e. there is text the user
 * can select. Mirrors the content's `when`: a capture error and a configuration error replace
 * the answer; a session error keeps it only when the answer survives.
 */
internal fun panelHasSelectableAnswer(
    state: SessionState,
    lastAnswer: String?,
    localError: String?,
): Boolean {
    val streaming = state is SessionState.Streaming
    val streamingAnswer = (state as? SessionState.Streaming)?.answer
    val answer = when {
        !streamingAnswer.isNullOrEmpty() -> streamingAnswer
        !lastAnswer.isNullOrEmpty() -> lastAnswer
        else -> ""
    }
    if (answer.isEmpty()) return false
    if (localError != null && !streaming) return false
    val stateError = state as? SessionState.Error
    return stateError == null || stateError.sessionId.isNotEmpty()
}
```

- [ ] **Step 4: 跑 JVM 测试确认 GREEN**

Expected: 三个类全绿。

- [ ] **Step 5: 写真机测试（新行为 + 改写旧断言）**

加两个 AOSP 常量访问器（测试脚手架）：

```kotlin
@VisibleForTesting
internal val watchesOutsideTouches: Boolean
    get() = params?.let {
        it.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
    } ?: false

@VisibleForTesting
internal val windowSoftInputMode: Int
    get() = params?.softInputMode ?: 0
```

新增测试：

```kotlin
@Test
fun pressing_the_answer_body_makes_the_panel_focusable() {
    val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
    panel = window
    onMain { window.show(PanelUiState(lastAnswer = "答案正文")) }
    awaitLaidOut(window)
    settle()
    assertFalse(window.isFocusableWindow)

    val bodyX = window.contentX + window.windowWidth / 2f
    val bodyY = window.contentY + window.windowHeight * 0.45f
    tap(bodyX, bodyY)
    settle(250)

    assertTrue("pressing the answer body must focus the window", window.isFocusableWindow)
    assertTrue(window.passesOutsideTouches)
    assertTrue("a focused panel must watch outside touches", window.watchesOutsideTouches)
    assertEquals(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED,
        window.windowSoftInputMode,
    )
}

@Test
fun pressing_the_error_body_does_not_make_the_panel_focusable() {
    // Only an answer that can be selected earns the temporary window focus; the error card's
    // buttons must not take it away from the app underneath.
    val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
    panel = window
    onMain { window.show(PanelUiState(localError = "截图失败")) }
    awaitLaidOut(window)
    settle()

    tap(window.contentX + window.windowWidth / 2f, window.contentY + window.windowHeight * 0.45f)
    settle(250)

    assertFalse(window.isFocusableWindow)
    assertFalse(window.passesOutsideTouches)
}
```

把 `blurring_input_restores_not_focusable_flags` 整体替换为：

```kotlin
@Test
fun tapping_the_body_after_the_input_switches_to_selection_focus() {
    val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
    panel = window
    onMain { window.show(PanelUiState(lastAnswer = "答案")) }
    awaitLaidOut(window)
    settle()

    val inputX = window.contentX + window.windowWidth / 2f
    val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
    tap(inputX, inputY)
    settle(1200)
    assertTrue(window.isFocusableWindow)
    assertEquals(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        window.windowSoftInputMode,
    )

    // The body press now keeps the window focusable, but for selection instead of the IME.
    tap(inputX, window.contentY + window.windowHeight * 0.45f)
    settle(250)
    assertTrue(window.isFocusableWindow)
    assertTrue(window.passesOutsideTouches)
    assertEquals(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED,
        window.windowSoftInputMode,
    )
}
```

- [ ] **Step 6: 跑测试确认 RED**

Expected: `pressing_the_answer_body_makes_the_panel_focusable` FAIL（`pressing the answer body must focus the window`）；改写的测试在第二段 FAIL。`pressing_the_error_body_does_not_make_the_panel_focusable` 在旧代码下本来就通过（旧的 onDown 任何非输入区都不聚焦），它守的是「加了聚焦后别把错误态也带进去」，实现后必须仍然通过。

- [ ] **Step 7: 把焦点逻辑接到窗口**

加字段 `private val focusState = PanelFocusState()`，删除 `private var inputFocusable`。

`show()` 的 `onDown` 整段换成：

```kotlin
onDown = { _, y ->
    // The prototype hides the drag hint the moment a drag starts.
    dismissDragHint()
    when (
        panelTouchZone(
            y = y,
            heightPx = rootHeight(),
            headerPx = context.dp(HEADER_DRAG_HEIGHT_DP),
            inputZonePx = context.dp(INPUT_TOUCH_ZONE_DP),
        )
    ) {
        PanelTouchZone.HEADER -> focusState.onHeaderDown()
        PanelTouchZone.BODY -> {
            val ui = panelState.value
            if (panelHasSelectableAnswer(ui.session, ui.lastAnswer, ui.localError)) {
                focusState.onBodyDown()
            } else {
                // Empty / error bodies have no text to select, so they must not steal focus.
                focusState.onHeaderDown()
            }
        }
        PanelTouchZone.INPUT -> focusState.onInputDown()
    }
    syncWindowFocus()
},
```

`onInputFocusChanged` 换成：

```kotlin
onInputFocusChanged = { focused ->
    focusState.onInputFocus(focused)
    syncWindowFocus()
},
```

用下面两段替换 `activateInputFocus()` / `deactivateInputFocus()`：

```kotlin
/**
 * Applies the window flags the focus state asks for. Focus is a single boolean for the window:
 * the IME and the text selection are two reasons for it, never two windows. ADJUST_RESIZE is
 * only on while the composer holds the focus, so the panel never stays shrunk when the
 * selection reason takes over.
 */
private fun syncWindowFocus() {
    val layoutParams = params ?: return
    val ime = focusState.reason == PanelFocusState.Reason.IME
    val focusable = focusState.isFocusable
    val flags = if (focusable) {
        (layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    } else {
        (layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) and
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL.inv() and
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
    }
    val softInput = if (ime) {
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    } else {
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
    }
    if (flags != layoutParams.flags || softInput != layoutParams.softInputMode) {
        layoutParams.flags = flags
        layoutParams.softInputMode = softInput
        applyLayout()
    }
    if (!ime) hideIme()
}

/** Drops every focus reason; used when the panel stops being the user's target. */
private fun releaseFocus() {
    focusState.clear()
    syncWindowFocus()
}
```

`dockTo()` 里的 `deactivateInputFocus()` 改成 `releaseFocus()`。`remove()` 里的 `deactivateInputFocus()` 与 `inputFocusable = false` 改成 `focusState.clear()`（窗口马上销毁，不必再派发）。

- [ ] **Step 8: 跑整类确认 GREEN**

Expected: 新测试与改写的测试 PASS；`docking_while_input_focused_restores_not_focusable_flags`、`tapping_input_row_makes_window_focusable_for_ime` 仍 PASS。

- [ ] **Step 9: 提交**

```bash
git add core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelFocusState.kt \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelTouchZone.kt \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt \
  core/overlay/src/test/java/com/jacob/answerassistant/overlay/PanelFocusStateTest.kt \
  core/overlay/src/test/java/com/jacob/answerassistant/overlay/PanelTouchZoneTest.kt \
  core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt
git commit -m "feat: focus the answer panel on demand for native selection"
```

---

### Task 3: 释放路径 + 输入框失焦

**Files:**
- Create: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelDialog.kt`
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt`
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContent.kt`
- Test: `core/overlay/src/testDebug/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContentFocusTest.kt`
- Test: `core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt`

**Interfaces:**
- Produces: `internal class PanelDialog : android.app.Dialog`，带 `onOutsideTouch: () -> Unit`、`onBack: () -> Unit`。
- Produces: `AnswerPanelContent(clearInputFocusToken: Int = 0)`；`AnswerPanelWindow.dialogDecorForTest: View?`、`pressBackForTest()`。
- Consumes: Task 2 的 `PanelFocusState`、`releaseFocus()`、`syncWindowFocus()`。

- [ ] **Step 1: 写失败的 Robolectric Compose 测试**

`AnswerPanelContentFocusTest.kt`：

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class AnswerPanelContentFocusTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bumping_the_clear_focus_token_blurs_the_composer() {
        var focused = false
        var token by mutableIntStateOf(0)
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Idle,
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    localError = "截图失败",
                    clearInputFocusToken = token,
                    onInputFocusChanged = { focused = it },
                )
            }
        }

        compose.onNodeWithTag("panel_input").performClick()
        compose.waitForIdle()
        assertTrue("the composer must take focus on click", focused)

        token = 1
        compose.waitForIdle()
        assertFalse("bumping the token must blur the composer", focused)
    }
}
```

如果 `performClick()` 在 Robolectric 下不给 `BasicTextField` 焦点，换成 `performTextInput("a")`，断言不变。

- [ ] **Step 2: 跑测试确认 RED**

```bash
./gradlew.bat :core:overlay:testDebugUnitTest --tests '*AnswerPanelContentFocusTest*'
```

Expected: 编译失败（`clearInputFocusToken` 不存在）。

- [ ] **Step 3: 实现输入框失焦**

`AnswerPanelContent` 加参数（默认 0，现有调用不受影响）：

```kotlin
/** Bumped when a press outside the composer must blur it. */
clearInputFocusToken: Int = 0,
```

传给 `InputBar`；`InputBar` 加参数 `clearFocusToken: Int`，函数体开头：

```kotlin
val focusManager = LocalFocusManager.current
LaunchedEffect(clearFocusToken) {
    if (clearFocusToken > 0) focusManager.clearFocus()
}
```

新 import：`androidx.compose.runtime.LaunchedEffect`、`androidx.compose.ui.platform.LocalFocusManager`。

- [ ] **Step 4: 跑测试确认 GREEN**

Expected: PASS。

- [ ] **Step 5: 写失败的真机测试**

`AnswerPanelWindow` 加测试访问器：

```kotlin
@VisibleForTesting
internal val dialogDecorForTest: View?
    get() = dialog?.window?.decorView

@VisibleForTesting
internal fun pressBackForTest() {
    dialog?.onBackPressed()
}
```

`OverlayWindowDeviceTest` 加 helper 与 6 条测试：

```kotlin
private fun focusByLongPress(window: AnswerPanelWindow) {
    val webView = awaitAnswerWebView(window)
    awaitJsContains(webView, "长按这段文字")
    val (x, y) = textPointOnScreen(webView)
    longPress(x, y)
    settle(1200)
    assertTrue(window.isFocusableWindow)
}

private fun tapHeader(window: AnswerPanelWindow) {
    tap(window.contentX + window.windowWidth / 2f, (window.contentY + context.dp(20f)).toFloat())
    settle(400)
}

private fun dispatchOutsideTouch(window: AnswerPanelWindow) {
    val decor = window.dialogDecorForTest ?: error("panel has no dialog decor")
    onMain {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_OUTSIDE, 0f, -10f, 0)
        try {
            decor.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }
    settle(400)
}
```

```kotlin
private fun panelWithFocusedAnswer(): AnswerPanelWindow {
    val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
    panel = window
    onMain {
        window.show(PanelUiState(lastAnswer = "## 第 1 题\n\n答案：长按这段文字应当选中它。"))
    }
    awaitLaidOut(window)
    settle()
    focusByLongPress(window)
    return window
}

@Test
fun tapping_the_header_after_the_body_releases_window_focus() {
    val window = panelWithFocusedAnswer()
    tapHeader(window)
    assertFalse(window.isFocusableWindow)
    assertFalse(window.passesOutsideTouches)
    assertFalse(window.watchesOutsideTouches)
}

@Test
fun an_outside_touch_releases_selection_focus() {
    val window = panelWithFocusedAnswer()
    dispatchOutsideTouch(window)
    assertFalse(window.isFocusableWindow)
}

@Test
fun back_press_releases_selection_focus() {
    val window = panelWithFocusedAnswer()
    onMain { window.pressBackForTest() }
    settle(250)
    assertFalse("back must only release focus", window.isFocusableWindow)
    assertTrue("back must not close the panel", window.isAttached)
}

@Test
fun hiding_for_capture_releases_selection_focus() {
    val window = panelWithFocusedAnswer()
    onMain { window.setHidden(true) }
    assertTrue(window.isHiddenForCapture)
    assertFalse(window.isFocusableWindow)
}

@Test
fun reanchor_releases_selection_focus() {
    val window = panelWithFocusedAnswer()
    onMain { window.reanchor() }
    settle(250)
    assertFalse(window.isFocusableWindow)
}

@Test
fun tapping_capture_after_a_selection_still_fires_capture() {
    var captures = 0
    val window = AnswerPanelWindow(
        context,
        AnswerPanelWindow.Callbacks(onCapture = { captures++ }),
    )
    panel = window
    onMain {
        window.show(PanelUiState(lastAnswer = "## 第 1 题\n\n答案：长按这段文字应当选中它。"))
    }
    awaitLaidOut(window)
    settle()
    focusByLongPress(window)

    // Capture icon center: 71dp from the window's right edge, 40dp from its top.
    tap(
        (window.contentX + window.windowWidth - context.dp(71f)).toFloat(),
        (window.contentY + context.dp(40f)).toFloat(),
    )
    settle()

    assertEquals("releasing focus must not eat the header click", 1, captures)
    assertFalse(window.isFocusableWindow)
}
```

- [ ] **Step 6: 跑测试确认 RED**

Expected: `an_outside_touch...`、`back_press...`、`hiding_for_capture...`、`reanchor...` 失败；`tapping_the_header...` 与 `tapping_capture...` 可能已因 Task 2 的头部释放通过（它们守的是「释放不吃按钮点击」，实现后必须仍绿）。

- [ ] **Step 7: 加 `PanelDialog` 并接线**

`PanelDialog.kt`：

```kotlin
package com.jacob.answerassistant.overlay

import android.content.Context
import android.view.MotionEvent

/**
 * Dialog host for the answer panel. A Dialog gives the WebView a DecorView, which is what
 * Chromium needs to host its floating ActionMode inside an overlay window. This subclass only
 * exposes the two ways the system tells the panel to drop its temporary window focus.
 */
internal class PanelDialog(context: Context) :
    android.app.Dialog(context, R.style.Theme_AnswerAssistant_PanelDialog) {

    var onOutsideTouch: () -> Unit = {}

    var onBack: () -> Unit = {}

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) onOutsideTouch()
        return super.dispatchTouchEvent(ev)
    }

    override fun onBackPressed() {
        onBack()
    }
}
```

`show()` 里 `Dialog(context, R.style...).apply { ... }` 换成：

```kotlin
val dialog = PanelDialog(context).apply {
    setCancelable(false)
    setCanceledOnTouchOutside(false)
    setContentView(windowView)
    onOutsideTouch = ::releaseFocus
    onBack = ::releaseFocus
}
```

字段类型改为 `private var dialog: PanelDialog? = null`。

`onDown` 的 HEADER 分支与 BODY 的可选中分支各在改状态前 bump token：

```kotlin
PanelTouchZone.HEADER -> {
    clearInputFocus.intValue += 1
    focusState.onHeaderDown()
}
PanelTouchZone.BODY -> {
    val ui = panelState.value
    if (panelHasSelectableAnswer(ui.session, ui.lastAnswer, ui.localError)) {
        clearInputFocus.intValue += 1
        focusState.onBodyDown()
    } else {
        focusState.onHeaderDown()
    }
}
```

加字段 `private val clearInputFocus = mutableIntStateOf(0)`，并把内容参数补上：

```kotlin
clearInputFocusToken = clearInputFocus.intValue,
```

`setHidden(true)` 分支在写 `INVISIBLE` 之前调用 `releaseFocus()`；`reanchor()` 在 `if (screen.x <= 0 || screen.y <= 0) return` 之后调用 `releaseFocus()`。

- [ ] **Step 8: 跑真机整类 + JVM 测试确认 GREEN**

Expected: `OverlayWindowDeviceTest` 全类 PASS；`AnswerPanelContentFocusTest` PASS。

- [ ] **Step 9: 提交**

```bash
git add core/overlay/src/main/java/com/jacob/answerassistant/overlay/PanelDialog.kt \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContent.kt \
  core/overlay/src/testDebug/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContentFocusTest.kt \
  core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt
git commit -m "feat: release panel focus on outside touch, back and hide"
```

---

### Task 4: 选区上报、暂缓重绘、释放时清选区

**Files:**
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/RenderBridge.kt`
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/AnswerWebView.kt`
- Modify: `core/render/src/main/assets/render/render.js`
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContent.kt`
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt`
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/AnswerWebViewTest.kt`
- Test: `core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt`

**Interfaces:**
- Produces: `RenderBridge(..., onSelectionChanged: ((Boolean) -> Unit)? = null)`、`RenderBridge.clearSelection()`。
- Produces: `AnswerWebView(..., onSelectionChanged: ((Boolean) -> Unit)? = null, clearSelectionToken: Int = 0)`。
- Produces: `AnswerPanelContent(..., onSelectionChanged: (Boolean) -> Unit = {}, clearSelectionToken: Int = 0)`。
- Consumes: Task 2 的 `PanelFocusState.onSelectionChanged`；Task 3 的 `syncWindowFocus()`。

- [ ] **Step 1: 写失败的 render 真机测试**

`AnswerWebViewTest.createBridge` 改成可注入回调（默认 null，现有调用不变）：

```kotlin
private fun createBridge(
    onSelectionChanged: ((Boolean) -> Unit)? = null,
): Pair<WebView, RenderBridge> {
    var webView: WebView? = null
    var bridge: RenderBridge? = null
    instrumentation.runOnMainSync {
        val view = WebView(compose.activity)
        compose.activity.setContentView(view)
        webView = view
        bridge = RenderBridge(view, onSelectionChanged = onSelectionChanged)
    }
    return webView!! to bridge!!
}
```

新增两个测试：

```kotlin
@Test
fun selection_changes_are_reported_to_the_host() {
    val reported = LinkedBlockingQueue<Boolean>()
    val (webView, bridge) = createBridge(onSelectionChanged = { reported.add(it) })
    bridge.setDocument("## 第 1 题\n\n答案：选中这段文字。")
    awaitReady(bridge)

    evalJs(webView, SELECT_ALL_SCRIPT)
    assertEquals("a new selection must report true", true, reported.poll(5, TimeUnit.SECONDS))

    evalJs(webView, CLEAR_SELECTION_SCRIPT)
    assertEquals("a cleared selection must report false", false, reported.poll(5, TimeUnit.SECONDS))
}

@Test
fun appends_are_held_while_text_is_selected_then_flushed_on_clear() {
    val (webView, bridge) = createBridge()
    bridge.setDocument("## 第 1 题\n\n答案：先选中这段文字。", follow = true)
    awaitReady(bridge)
    awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "先选中")

    evalJs(webView, SELECT_ALL_SCRIPT)
    val before = evalJs(webView, CONTENT_TEXT_SCRIPT)

    instrumentation.runOnMainSync { bridge.appendChunk("\n\n追加的段落") }
    SystemClock.sleep(400)

    assertEquals(
        "a selected answer must not be re-rendered under the user's hands",
        before,
        evalJs(webView, CONTENT_TEXT_SCRIPT),
    )
    assertTrue(evalJs(webView, "String(window.getSelection())").isNotBlank())

    evalJs(webView, CLEAR_SELECTION_SCRIPT)
    val flushed = awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "追加的段落")
    assertTrue("the held chunk must render after clearing, was: $flushed", flushed.contains("追加的段落"))
}
```

companion 里补：

```kotlin
const val SELECT_ALL_SCRIPT =
    "(function(){var r=document.createRange();r.selectNodeContents(document.querySelector('#content p'));" +
        "var s=window.getSelection();s.removeAllRanges();s.addRange(r);return 'ok';})()"
const val CLEAR_SELECTION_SCRIPT = "window.getSelection().removeAllRanges(); 'ok'"
```

新 import：`java.util.concurrent.LinkedBlockingQueue`。

- [ ] **Step 2: 跑测试确认 RED**

Expected: 编译失败（`onSelectionChanged` 参数不存在）。

- [ ] **Step 3: 实现桥接与页面逻辑**

`RenderBridge`：构造参数末尾加 `onSelectionChanged: ((Boolean) -> Unit)? = null`；注册接口的条件加 `|| onSelectionChanged != null`；`PageBridge` 加同名参数与方法（照 `onFollowState` 的写法，post 到主线程并检查 `released`）；加：

```kotlin
/** Asks the page to drop its text selection and flush chunks held back while selecting. */
fun clearSelection() = runOnMain {
    emit("window.AnswerRender.clearSelection()")
}
```

`AnswerWebView`：参数末尾加 `onSelectionChanged` 与 `clearSelectionToken`；用 `rememberUpdatedState` 包回调；factory 里传：

```kotlin
onSelectionChanged = if (onSelectionChanged != null) {
    { has -> currentOnSelectionChanged?.invoke(has) }
} else {
    null
},
```

`RenderHolder` 加 `var clearSelectionToken = 0`；`update` 里：

```kotlin
if (clearSelectionToken != holder.clearSelectionToken) {
    holder.clearSelectionToken = clearSelectionToken
    bridge.clearSelection()
}
```

`render.js` 加：

```js
// The page starts with an empty selection, so false is the correct initial state: a stray
// empty-selection event at load must not be reported as a release.
var lastSelectionState = false;
var pendingWhileSelected = '';

function hasTextSelection() {
    var selection = window.getSelection();
    return !!selection && selection.rangeCount > 0 && String(selection).length > 0;
}

function flushPendingWhileSelected() {
    if (!pendingWhileSelected) {
        return;
    }
    pendingWhileSelected = '';
    var follow = stickToBottom || isNearBottom();
    render();
    if (follow) {
        scrollToBottom();
    }
}

function reportSelectionState() {
    var hasSelection = hasTextSelection();
    if (hasSelection === lastSelectionState) {
        return;
    }
    lastSelectionState = hasSelection;
    if (!hasSelection) {
        flushPendingWhileSelected();
    }
    try {
        if (window.AnswerAndroid &&
            typeof window.AnswerAndroid.onSelectionChanged === 'function') {
            window.AnswerAndroid.onSelectionChanged(hasSelection);
        }
    } catch (error) {
        // Reporting is best-effort; never break rendering.
    }
}

document.addEventListener('selectionchange', reportSelectionState);

/** Drops the page selection and shows anything held back while it existed. */
function clearSelection() {
    var selection = window.getSelection();
    if (selection) {
        selection.removeAllRanges();
    }
    flushPendingWhileSelected();
}
```

`appendChunk` 改为：

```js
function appendChunk(chunk) {
    stats.appendCalls += 1;
    if (!chunk) {
        return;
    }
    markdown += chunk;
    if (hasTextSelection()) {
        // Re-rendering rebuilds #content and would destroy the selection the user is holding.
        pendingWhileSelected += chunk;
        return;
    }
    var follow = stickToBottom || isNearBottom();
    render();
    if (follow) {
        scrollToBottom();
    }
}
```

`setMarkdown` 开头清 `pendingWhileSelected = '';`；把 `clearSelection: clearSelection` 加进 `window.AnswerRender` 导出的对象。

- [ ] **Step 4: 跑 render 两个测试确认 GREEN**

Expected: 两条 PASS；`AnswerWebViewTest` 其余测试仍 PASS。

- [ ] **Step 5: 写失败的面板级真机测试**

`AnswerPanelContent` 加参数并透传给 WebView：

```kotlin
/** Reported true while the page holds a non-empty text selection. */
onSelectionChanged: (Boolean) -> Unit = {},
/** Bumped when the host releases focus and the page must drop its selection. */
clearSelectionToken: Int = 0,
```

```kotlin
answer.isNotEmpty() -> AnswerWebView(
    // ...
    onSelectionChanged = onSelectionChanged,
    clearSelectionToken = clearSelectionToken,
)
```

`AnswerPanelWindow` 加 `private val clearSelection = mutableIntStateOf(0)` 与 `private var lastFocusReason = PanelFocusState.Reason.NONE`；`syncWindowFocus()` 在 `val layoutParams = params ?: return` 之后插：

```kotlin
if (lastFocusReason == PanelFocusState.Reason.SELECTION &&
    focusState.reason != PanelFocusState.Reason.SELECTION
) {
    // Releasing the selection's window focus must also drop the page selection, or the
    // renderer keeps holding back streamed text forever.
    clearSelection.intValue += 1
}
lastFocusReason = focusState.reason
```

内容里加：

```kotlin
onSelectionChanged = { has ->
    focusState.onSelectionChanged(has)
    syncWindowFocus()
},
clearSelectionToken = clearSelection.intValue,
```

`OverlayWindowDeviceTest` 新增：

```kotlin
@Test
fun tapping_the_header_releases_selection_focus_and_clears_the_page_selection() {
    val window = panelWithFocusedAnswer()
    val webView = awaitAnswerWebView(window)
    assertTrue(evalJs(webView, SELECTION_TEXT_SCRIPT).isNotBlank())

    tapHeader(window)

    assertFalse(window.isFocusableWindow)
    assertTrue(
        "releasing focus must clear the page selection, was '${evalJs(webView, SELECTION_TEXT_SCRIPT)}'",
        evalJs(webView, SELECTION_TEXT_SCRIPT).isBlank(),
    )
}
```

- [ ] **Step 6: 跑面板测试确认 RED**

Expected: FAIL（释放焦点后面板选区仍在）。

- [ ] **Step 7: 跑整类确认 GREEN**

Expected: `OverlayWindowDeviceTest` 全类 PASS。

- [ ] **Step 8: 提交**

```bash
git add core/render/src/main/java/com/jacob/answerassistant/render/RenderBridge.kt \
  core/render/src/main/java/com/jacob/answerassistant/render/AnswerWebView.kt \
  core/render/src/main/assets/render/render.js \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContent.kt \
  core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt \
  core/render/src/androidTest/java/com/jacob/answerassistant/render/AnswerWebViewTest.kt \
  core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt
git commit -m "feat: keep and report the answer selection while streaming"
```

---

### Task 5: 规格同步 + 全量 + 真机截图

**Files:**
- Modify: `docs/superpowers/specs/2026-12-05-answer-panel-native-selection-design.md`

- [ ] **Step 1: 把实现细节写回 spec**

- 「方案 / 1. 面板窗口」补：`Theme.AnswerAssistant.PanelDialog`（非浮动、全透明、无 dim）；`FLAG_LAYOUT_IN_SCREEN` + `setDecorFitsSystemWindows(false)` 保证 x/y 仍是屏幕坐标；`setCancelable(false)`；`FLAG_WATCH_OUTSIDE_TOUCH` 只在聚焦期间加。
- 「方案 / 2. 按需聚焦」把释放条件改成最终清单：面板外点击、选区清空、头部按下、`setHidden(true)`、停靠、`reanchor()`、关闭、返回键；并写清为什么不能只靠 `selectionchange` 的空选区事件（DOWN 会先触发一次空选区，状态机在「本次手势还没见过选区」时不释放）。
- 「方案 / 3. 渲染层」的 `user-select` 一条改成已核实：`#content` 可选中，仅 `.code-copy` 是 `user-select: none`，不改 CSS。
- 「方案 / 4. 与拖拽的关系」补：选区存在期间 `appendChunk` 暂缓重绘（`pendingWhileSelected`），释放焦点时宿主调用 `clearSelection()` 冲刷。
- 「已知取舍」补：返回键第一次只释放焦点（不关面板）；空态/错误态正文不抢焦点由 `panelHasSelectableAnswer` 守住，与第 2 节「错误态按钮不触发」一致。
- 「验证要求」补像素判据：面板顶边在 1440×3200 @560dpi 截图上应为 420px（120dp），左右边缘 42px（12dp）。
- 状态行改为「已批准，已实现（2026-12-05）」。

- [ ] **Step 2: 跑全量 JVM 测试**

```bash
./gradlew.bat test
```

Expected: `BUILD SUCCESSFUL`，全部测试通过。若失败，先修再提交。

- [ ] **Step 3: 装机并做真机验收**

```bash
./gradlew.bat :app:installDebug
MSYS_NO_PATHCONV=1 "C:/AndroidSDK/platform-tools/adb.exe" -s f9ed1c2 shell appops set com.jacob.answerassistant SYSTEM_ALERT_WINDOW allow
MSYS_NO_PATHCONV=1 "C:/AndroidSDK/platform-tools/adb.exe" -s f9ed1c2 shell am start -n com.jacob.answerassistant/.MainActivity
```

逐条核对，截图放 `.tmp-screens/`：

1. 长按答案正文 → 两个手柄 + 系统菜单（复制 / 全选 / 分享）出现。
2. 拖手柄扩大选区 → 点「复制」→ 粘到输入框，内容正确。
3. 选区存在时点面板外 → 选区消失、焦点释放；下层 App 收到这一次点击。
4. 选区存在时点截图按钮 → 截出的图里没有任何本应用元素；面板恢复后无残留手柄。
5. 输入框打字时点正文 → 键盘收起；再点输入框键盘回来。
6. 返回键第一次只释放焦点（面板还在、下层 App 不动），第二次下层 App 正常返回。
7. 头部拖动、左右停靠、边缘箭头恢复、拖出屏幕外均不回归。
8. 像素测量：截图上面板顶边 420px、左边缘 42px（±2px）；若被 decor inset 顶下去，检查 `setDecorFitsSystemWindows(false)` 与 `FLAG_LAYOUT_IN_SCREEN` 是否生效。

- [ ] **Step 4: 提交文档**

```bash
git add docs/superpowers/specs/2026-12-05-answer-panel-native-selection-design.md \
  docs/superpowers/plans/2026-12-05-answer-panel-native-selection.md
git commit -m "docs: sync the native selection design with the implementation"
```
