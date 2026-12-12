# 详情页超宽公式横滑仲裁 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 详情页里从超宽公式上起手的横向拖动归公式，外层 Compose 纵向滚动不再抢手势。

**Architecture:** 渲染页把每个可横滑 `.katex-display` 的矩形经 `AnswerAndroid` 桥推给 Kotlin；答案 WebView 的子类在 MOVE 里判断「横向为主 + 起点命中矩形」，成立就 `parent.requestDisallowInterceptTouchEvent(true)`，经 `AndroidViewHolder` → `PointerInteropFilter.disallowIntercept` 让 MOVE 在 Initial pass 被 interop consume，外层 `verticalScroll` 收不到。

**Tech Stack:** Kotlin、Jetpack Compose 1.7.6（BOM 2024.12.01）、Android WebView、离线 Markdown/KaTeX 页。

**Spec:** `docs/superpowers/specs/2026-12-10-detail-formula-pan-design.md`

## Global Constraints

- 注释英文，UI 文案中文，提交信息英文 Conventional Commits，首行 ≤72 字符、祈使句、不加句号。
- TDD：先写失败测试、亲眼看它失败，再写最小实现。
- 收尾跑全量 `./gradlew.bat test`；改了 `:core:*` 共享组件必须跑全量，不能只跑自己的类。
- 真机验证是验收的一部分：手势改动必须 `installDebug` 后核对，横滑跟手以手指验收。
- 测试设备 `f9ed1c2`（USB），adb：`C:\AndroidSDK\platform-tools\adb.exe`。**禁止** `adb disconnect`、`adb kill-server`。
- 禁止提交 keystore、API Key、`local.properties`、`build/`、`.tmp-screens/`、设备截图与 UI dump。
- 删除文件一律移回收站；删除、移动、重命名、覆盖前先说明并等待确认。
- 不改 `render/index.html` 的 CSS，不改面板与题目卡行为。
- 若 Task 1 的机制证明失败，停止执行、回设计文档重新评估，不硬修。

## Review Focus

1. 从公式上起手做近乎竖直的拖动必须仍能滚页面（用户选定）——Task 3 gate 测试断言竖直 MOVE 不请求放行；Task 4 手指验收。
2. 从正文起手的横向拖动不能变成死区（没有矩形命中就不放行）——Task 3 gate 测试的空矩形用例；Task 4 手指验收。
3. 流式期间新出现的超宽公式：矩形随每次 `render()` 更新——Task 4 流式过程中手指验收。
4. 极快的 30° 甩动可能让页面先滚一帧——Task 4 专门试一次快速甩动并记录结果。
5. 长按选中公式内文字仍可用（没有位移就不认领）——Task 4 手指验收。

---

### Task 1: 证明 interop disallow 能挡住 Compose 滚动

整个方案的地基。不成立就停。

**Files:**
- Create: `core/render/src/testDebug/java/com/jacob/answerassistant/render/FormulaPanInteropTest.kt`

**Interfaces:**
- Consumes: 无
- Produces: 无（纯验证用例；后续任务依赖它的结论）

- [ ] **Step 1: 写用例**

```kotlin
package com.jacob.answerassistant.render

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Proves the interop escape hatch the detail page relies on: a View hosted by [AndroidView] that
 * asks its parent to stop intercepting keeps an enclosing Compose scroll out of a horizontal
 * drag, while a vertical drag still scrolls it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1000dp-h2000dp")
class FormulaPanInteropTest {

    @get:Rule
    val compose = createComposeRule()

    private class DisallowingView(context: Context) : View(context) {
        var moves = 0
        private var downX = 0f
        private var downY = 0f
        private var claimed = false
        private val slop = ViewConfiguration.get(context).scaledTouchSlop

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    claimed = false
                }
                MotionEvent.ACTION_MOVE -> {
                    moves += 1
                    val dx = abs(ev.x - downX)
                    val dy = abs(ev.y - downY)
                    if (!claimed && dx > slop && dx > dy) {
                        claimed = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (claimed) {
                    claimed = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return true
        }
    }

    private fun setPage(scroll: ScrollState, onReady: (DisallowingView) -> Unit) {
        compose.setContent {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(modifier = Modifier.fillMaxWidth().height(600.dp)) {
                    AndroidView(
                        factory = { context -> DisallowingView(context).also(onReady) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(modifier = Modifier.fillMaxWidth().height(1200.dp))
            }
        }
    }

    @Test
    fun a_horizontal_drag_on_an_embedded_view_stops_the_compose_scroll() {
        lateinit var view: DisallowingView
        val scroll = ScrollState(0)
        setPage(scroll) { view = it }
        // 300 px across, 60 px down: the horizontal slop is crossed well before the vertical one.
        compose.onRoot().performTouchInput {
            swipe(Offset(300f, 200f), Offset(600f, 260f), durationMillis = 400)
        }
        compose.waitForIdle()
        assertTrue("the hosted view never received a MOVE", view.moves > 0)
        assertEquals("the page must not scroll", 0, scroll.value)
    }

    @Test
    fun a_vertical_drag_on_an_embedded_view_scrolls_the_compose_column() {
        lateinit var view: DisallowingView
        val scroll = ScrollState(0)
        setPage(scroll) { view = it }
        compose.onRoot().performTouchInput {
            swipe(Offset(300f, 200f), Offset(320f, 600f), durationMillis = 400)
        }
        compose.waitForIdle()
        assertTrue("the hosted view never received a MOVE", view.moves > 0)
        assertTrue("the page must scroll", scroll.value > 0)
    }
}
```

- [ ] **Step 2: 运行，确认机制成立**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FormulaPanInteropTest*"`
Expected: 2/2 PASS。

若第一条失败且错误是 `the page must not scroll`：interop disallow 无效或请求太晚，停在本任务，把输出写进台账，回设计文档评估方案 C。
若失败且错误是 `the hosted view never received a MOVE`：Robolectric 没有把 MotionEvent 经 interop 派发给内嵌 View。把同一文件整体移到 `core/render/src/androidTest/`，改用 `createAndroidComposeRule<ComponentActivity>()` 在设备上跑，台账记裁决。

- [ ] **Step 3: 提交**

```bash
git add core/render/src/testDebug/java/com/jacob/answerassistant/render/FormulaPanInteropTest.kt
git commit -m "test: prove interop disallow stops the compose scroll"
```

---

### Task 2: 上报可横滑公式的矩形

**Files:**
- Modify: `core/render/src/main/assets/render/render.js`（`updateMathScrollState` 与 `AnswerRender` 导出）
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/RenderBridge.kt`
- Test: `core/render/src/test/java/com/jacob/answerassistant/render/ScrollableRectsParseTest.kt`（新建）
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt`（追加两个用例）

**Interfaces:**
- Consumes: 无
- Produces:
  - JS：`window.AnswerRender.scrollableRects()` 返回 `[[left, top, right, bottom], …]`（CSS px 取整）
  - Kotlin：`RenderBridge(..., onScrollableRects: ((List<Rect>) -> Unit)? = null)`
  - Kotlin：`internal fun parseScrollableRects(json: String?): List<Rect>`

- [ ] **Step 1: 写解析测试（先失败）**

```kotlin
package com.jacob.answerassistant.render

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollableRectsParseTest {

    @Test
    fun parses_each_quadruple_into_a_rect() {
        assertEquals(
            listOf(Rect(10, 20, 300, 80), Rect(5, 90, 200, 150)),
            parseScrollableRects("[[10,20,300,80],[5,90,200,150]]"),
        )
    }

    @Test
    fun malformed_json_yields_no_rects() {
        assertTrue(parseScrollableRects("not json").isEmpty())
        assertTrue(parseScrollableRects(null).isEmpty())
        assertTrue(parseScrollableRects("").isEmpty())
    }

    @Test
    fun skips_entries_that_are_not_quadruples() {
        assertEquals(
            listOf(Rect(1, 2, 3, 4)),
            parseScrollableRects("[[1,2,3,4],[7,8],\"x\"]"),
        )
    }
}
```

- [ ] **Step 2: 运行，确认失败**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*ScrollableRectsParseTest*"`
Expected: 编译失败，`parseScrollableRects` 未定义。

- [ ] **Step 3: 实现 Kotlin 侧**

`RenderBridge.kt`：

- 构造函数加 `onScrollableRects: ((List<Rect>) -> Unit)? = null`；`addJavascriptInterface` 的注册条件把它算进去；`PageBridge` 构造参数同步加一个。
- `PageBridge` 加：

```kotlin
@JavascriptInterface
fun onScrollableRects(json: String) {
    val callback = onScrollableRects ?: return
    val rects = parseScrollableRects(json)
    mainHandler.post {
        if (!released) {
            callback(rects)
        }
    }
}
```

- 文件级 `internal fun parseScrollableRects(json: String?): List<Rect>`：`JSONArray` 解析，每项长度 ≥4 才取 `getInt(0..3)`，任何异常返回空列表。

- [ ] **Step 4: 运行解析测试通过**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*ScrollableRectsParseTest*"`
Expected: PASS（3/3）。

- [ ] **Step 5: 写页面侧的设备测试（先失败）**

在 `RenderMathDeviceTest.kt` 追加（`evalJs` 已解码 JSON 字符串，用 `contains` 断言，别比整串）：

```kotlin
@Test
fun a_wide_formula_reports_its_scroll_rect() {
    withPage { webView ->
        evalJs(webView, "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'")
        val report = evalJs(
            webView,
            "JSON.stringify((function(){var r=window.AnswerRender.scrollableRects();" +
                "return {count:r.length,first:r[0]||null};})())",
        )
        assertTrue("exactly one scrollable rect, saw $report", report.contains("\"count\":1"))
        assertTrue("the rect must be reported, saw $report", report.contains("\"first\":["))
    }
}

@Test
fun a_fitting_formula_and_the_question_card_report_no_scroll_rect() {
    withPage { webView ->
        evalJs(webView, "window.AnswerRender.setMarkdown(\"\\\$\\\$x=1\\\$\\\$\", false); 'ok'")
        val fitting = evalJs(
            webView,
            "JSON.stringify({count:window.AnswerRender.scrollableRects().length})",
        )
        assertTrue("a fitting formula must report none, saw $fitting", fitting.contains("\"count\":0"))

        evalJs(webView, "window.AnswerRender.setQuestion(true); 'ok'")
        evalJs(webView, "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'")
        val question = evalJs(
            webView,
            "JSON.stringify({count:window.AnswerRender.scrollableRects().length})",
        )
        assertTrue("the question card must report none, saw $question", question.contains("\"count\":0"))
    }
}
```

注意 Kotlin 字符串里的 `$$` 需要转义，见上面 Step 5 的代码块。

- [ ] **Step 6: 运行设备测试，确认失败**

```powershell
$arg = '-Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest'
./gradlew.bat :core:render:connectedDebugAndroidTest $arg
```
Expected: 两个新用例失败，`scrollableRects is not a function`（或 `undefined`）。

- [ ] **Step 7: 实现页面侧**

`render.js`：

- 模块变量 `var lastReportedRects = null;`。
- `collectScrollableRects()`：遍历 `content.querySelectorAll('.katex-display.is-scrollable')`，取 `getBoundingClientRect()`，四边 `Math.round`，返回 `[[l,t,r,b], …]`。
- `reportScrollableRects()`：`JSON.stringify(collectScrollableRects())` 与 `lastReportedRects` 相同则返回；否则更新并在 try/catch 里调用 `window.AnswerAndroid.onScrollableRects(json)`。
- `updateMathScrollState()` 末尾调用 `reportScrollableRects()`。
- `window.AnswerRender` 增加 `scrollableRects: collectScrollableRects`（直接读 DOM，供测试）。

- [ ] **Step 8: 运行设备测试通过**

Run: 同 Step 6 命令。
Expected: 该测试类 21/21 通过。

- [ ] **Step 9: 提交**

```bash
git add core/render/src/main/assets/render/render.js \
  core/render/src/main/java/com/jacob/answerassistant/render/RenderBridge.kt \
  core/render/src/test/java/com/jacob/answerassistant/render/ScrollableRectsParseTest.kt \
  core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "feat: report the scroll rects of wide formulas to the host"
```

---

### Task 3: 仲裁门与 `panArbitration` 开关

**Files:**
- Create: `core/render/src/main/java/com/jacob/answerassistant/render/FormulaPanGate.kt`
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/AnswerWebView.kt`
- Test: `core/render/src/test/java/com/jacob/answerassistant/render/FormulaPanGateTest.kt`（新建）

**Interfaces:**
- Consumes: `RenderBridge(..., onScrollableRects)`
- Produces:
  - `internal class FormulaPanGate(touchSlop: Int, rects: () -> List<Rect>, requestDisallow: (Boolean) -> Unit)`
  - `internal fun FormulaPanGate.onTouchEvent(ev: MotionEvent)`
  - `AnswerWebView(..., panArbitration: Boolean = false)`

- [ ] **Step 1: 写门的失败测试**

```kotlin
package com.jacob.answerassistant.render

import android.graphics.Rect
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The gesture gate behind the detail page's wide-formula lock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FormulaPanGateTest {

    private val calls = mutableListOf<Boolean>()
    private var rects: List<Rect> = listOf(Rect(0, 0, 400, 200))

    private fun gate(): FormulaPanGate =
        FormulaPanGate(touchSlop = 8, rects = { rects }, requestDisallow = { calls += it })

    private fun event(action: Int, x: Float, y: Float): MotionEvent =
        MotionEvent.obtain(0L, 0L, action, x, y, 0)

    @Test
    fun a_horizontal_drag_inside_a_rect_requests_disallow_and_releases_on_up() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 150f, 70f))
        gate.onTouchEvent(event(MotionEvent.ACTION_UP, 150f, 70f))
        assertEquals(listOf(true, false), calls)
    }

    @Test
    fun a_vertical_drag_never_requests_disallow() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 60f, 250f))
        gate.onTouchEvent(event(MotionEvent.ACTION_UP, 60f, 250f))
        assertEquals(emptyList<Boolean>(), calls)
    }

    @Test
    fun a_horizontal_drag_outside_every_rect_never_requests_disallow() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 500f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 250f, 520f))
        assertEquals(emptyList<Boolean>(), calls)
    }

    @Test
    fun a_drag_below_the_slop_never_requests_disallow() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 55f, 52f))
        assertEquals(emptyList<Boolean>(), calls)
    }

    @Test
    fun a_rect_change_mid_gesture_does_not_claim_a_vertical_drag() {
        val gate = gate()
        gate.onTouchEvent(event(MotionEvent.ACTION_DOWN, 50f, 50f))
        rects = listOf(Rect(0, 0, 400, 500))
        gate.onTouchEvent(event(MotionEvent.ACTION_MOVE, 60f, 250f))
        assertEquals(emptyList<Boolean>(), calls)
    }
}
```

- [ ] **Step 2: 运行，确认失败**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FormulaPanGateTest*"`
Expected: 编译失败，`FormulaPanGate` 未定义。

- [ ] **Step 3: 实现门**

`FormulaPanGate.kt`：字段 `downX/downY`、`claimed`；`onTouchEvent(ev)` 按设计文档第 3 节：

- DOWN：记录起点，`claimed = false`。
- MOVE：未认领且 `dx > touchSlop && dx > dy && rects().any { it.contains(downX.toInt(), downY.toInt()) }` → `claimed = true; requestDisallow(true)`。
- UP / CANCEL：`claimed` 时 `claimed = false; requestDisallow(false)`。

- [ ] **Step 4: 运行门测试通过**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FormulaPanGateTest*"`
Expected: PASS（5/5）。

- [ ] **Step 5: 接入 `AnswerWebView`**

- 加参数 `panArbitration: Boolean = false`，KDoc 说明只给详情页。
- 内部状态 `val rectsPx = remember { mutableStateOf(emptyList<Rect>()) }`（px 只有这一份，
  CSS px × `LocalDensity.current.density` 在回调里一次换算完）。
- 私有类：

```kotlin
private class FormulaPanWebView(
    context: Context,
    touchSlop: Int,
    rects: () -> List<Rect>,
) : WebView(context) {
    private val gate = FormulaPanGate(
        touchSlop = touchSlop,
        rects = rects,
        requestDisallow = { parent?.requestDisallowInterceptTouchEvent(it) },
    )

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gate.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }
}
```

- `factory`：`interactive && panArbitration` 时创建 `FormulaPanWebView(context, ViewConfiguration.get(context).scaledTouchSlop) { rectsPx.value }`；否则维持现有分支。
- `RenderBridge` 构造：`onScrollableRects = if (panArbitration) { list -> rectsPx.value = list.map { Rect((it.left * density).toInt(), (it.top * density).toInt(), (it.right * density).toInt(), (it.bottom * density).toInt()) } } else null`，其中 `val density = LocalDensity.current.density` 在组合期读一次。

- [ ] **Step 6: 编译并跑本模块测试**

Run: `./gradlew.bat :core:render:testDebugUnitTest`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 7: 提交**

```bash
git add core/render/src/main/java/com/jacob/answerassistant/render/FormulaPanGate.kt \
  core/render/src/main/java/com/jacob/answerassistant/render/AnswerWebView.kt \
  core/render/src/test/java/com/jacob/answerassistant/render/FormulaPanGateTest.kt
git commit -m "feat: let a horizontal drag on a wide formula own the gesture"
```

---

### Task 4: 详情页接线与真机验收

**Files:**
- Modify: `app/src/main/java/com/jacob/answerassistant/ui/history/SessionDetailScreen.kt`（`AnswerSection` 的 `AnswerWebView`）

**Interfaces:**
- Consumes: `AnswerWebView(..., panArbitration = true)`
- Produces: 无

- [ ] **Step 1: 接线**

`AnswerSection` 里答案卡的 `AnswerWebView` 加 `panArbitration = true,`。题目卡（`OriginalImageCard`）不动。

接线是单行布尔开关，没有可断言的测试缝；其验证是 Step 3 的真机手势。台账记 `Ruling: 单行接线无单测缝，验收以真机手势为准`。

- [ ] **Step 2: 全量测试**

Run: `./gradlew.bat test`
Expected: BUILD SUCCESSFUL，0 failures。

- [ ] **Step 3: 真机验收**

```powershell
./gradlew.bat :app:installDebug
C:\AndroidSDK\platform-tools\adb.exe -s f9ed1c2 shell am start -n com.jacob.answerassistant/.MainActivity
```

打开 13:51 的克拉默法则答案，逐条核对并截图（放 `.superpowers/sdd/<plan>/shots/`，不提交）：

1. 从超宽公式上起手 30° 斜划 → 公式横滑、页面不动。
2. 同样的斜划从正文起手 → 页面滚。
3. 从超宽公式上起手竖直划 → 页面滚。
4. 快速 30° 甩动 → 最多起始一帧位移，之后页面不动。
5. 长按公式内文字 → 选中、拖手柄可用。
6. 流式进行中（重新生成一条答案）在新出现的超宽公式上斜划 → 行为同 1。
7. 浮窗面板回归：30° 斜划在公式上 → 面板不动；正文竖划 → 滚动。

任一条不符：回设计文档评估，不在本任务里硬修。

- [ ] **Step 4: 提交**

```bash
git add app/src/main/java/com/jacob/answerassistant/ui/history/SessionDetailScreen.kt
git commit -m "feat: enable formula pan arbitration on the detail page"
```
