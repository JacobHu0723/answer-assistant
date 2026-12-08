# 渲染遗留问题修复实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 收掉六条渲染遗留：超宽公式的可见性提示、跟随按钮淡出期可点、`\\*` 反斜杠计数、测试错误色选择器、断言信息、两条缺失用例。

**Architecture:** 渲染页保持离线。超宽公式不改 `overflow-x`、不改字号：渲染后在双 rAF 回调里给 `.katex-display` 打 `is-scrollable` / `is-scrolled-end`，CSS 用 `mask-image` 画右侧渐隐，滚动事件在 `#content` 捕获阶段重算。其余五项是单文件小改。

**Tech Stack:** 离线 WebView 页面（markdown-it 14.1.0 + KaTeX 0.16.11 + auto-render）、Kotlin 仪器测试、Robolectric Compose 测试。

**Spec:** `docs/superpowers/specs/2026-12-07-render-leftovers-design.md`

## Global Constraints

- 渲染页保持离线：不引入 CDN、不新增运行时依赖；不改 `katex/` 资产。
- 注释英文；UI 文案中文；提交信息英文 Conventional Commits，首行 ≤72 字符，正文 `-` 列表。
- 测试位置：仪器测试放 `src/androidTest`，Robolectric Compose 测试放 `src/testDebug`。
- 真机验证是验收的一部分：没有截图与命令输出，不得声称「已修复」。
- 不改系统提示词、不改历史数据。
- 临时调试日志确认完立刻删掉，不要留在提交里。

## Review Focus

- **恰好放得下的公式**：不得带 `is-scrollable`，不得出现渐隐——正常公式的右缘不能变淡。
- **滚回左侧**：从末尾滚回后渐隐要恢复，`is-scrolled-end` 要摘掉。
- **题目卡（`data-question="true"`）**：`PreviewWebView` 丢弃触摸，用户无法横滑；不得打可滚动标记，否则渐隐承诺了一个做不到的操作。
- **流式追加**：每 100ms 重渲染会重建公式块，渐隐状态必须跟着新块重算，不能残留。
- **`\\*` 之外的转义形态**：`\*`、`\\\*`（奇数个反斜杠）必须保持不动，`\\\\*`（偶数）必须补转义。
- **淡出动画的其它时刻**：按钮刚出现（progress 从 0 到 1）时仍应可点，只有 `visible=false` 的退场期禁用。

---

### Task 1: 可滚动 display math 的右侧渐隐

**Files:**
- Modify: `core/render/src/main/assets/render/index.html:262-266`
- Modify: `core/render/src/main/assets/render/render.js:214-241`（双 rAF 回调）与 `render.js:430-438`（滚动监听附近）
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/AnswerWebViewTest.kt`

**Interfaces:**
- Consumes: `render.js` 现有的 `content`、`scheduleContentHeightReport()` 双 rAF 回调、`document.documentElement` 的 `data-question` 属性。
- Produces: `.katex-display` 上的 `is-scrollable` 与 `is-scrolled-end` 两个 class；不新增 `window.AnswerRender` 公共函数。

- [ ] **Step 1: 写失败测试**

在 `AnswerWebViewTest` 里新增三条用例和三个脚本常量：

```kotlin
@Test
fun a_wide_display_formula_shows_that_it_can_scroll() {
    val (webView, bridge) = createBridge()
    bridge.setDocument(WIDE_FORMULA)
    awaitReady(bridge)

    val before = awaitJsContains(webView, MATH_SCROLL_STATE_SCRIPT, "\"scrollable\":true")
    assertTrue("a formula wider than the card must be marked scrollable, saw $before",
        before.contains("\"scrollable\":true"))
    assertFalse("the fade must show until the reader reaches the end, saw $before",
        before.contains("\"atEnd\":true"))
    assertFalse("the right edge must fade while scrollable, saw $before",
        before.contains("\"mask\":\"none\""))

    evalJs(webView, SCROLL_MATH_TO_END_SCRIPT)
    val atEnd = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
    assertTrue("the fade must disappear at the end, saw $atEnd",
        atEnd.contains("\"atEnd\":true"))
    assertTrue("the mask must be removed at the end, saw $atEnd",
        atEnd.contains("\"mask\":\"none\""))

    evalJs(webView, SCROLL_MATH_TO_START_SCRIPT)
    val back = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
    assertFalse("scrolling back must bring the fade back, saw $back",
        back.contains("\"atEnd\":true"))
    assertFalse("scrolling back must restore the mask, saw $back",
        back.contains("\"mask\":\"none\""))
}

@Test
fun a_formula_that_fits_has_no_fade() {
    val (webView, bridge) = createBridge()
    bridge.setDocument("${'$'}${'$'}x^2 + y^2 = z^2${'$'}${'$'}")
    awaitReady(bridge)

    val state = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
    assertFalse("a formula that fits must not be marked scrollable, saw $state",
        state.contains("\"scrollable\":true"))
    assertTrue("a formula that fits must keep its right edge, saw $state",
        state.contains("\"mask\":\"none\""))
}

@Test
fun the_question_card_never_offers_a_horizontal_scroll() {
    // The question card's WebView drops touch, so a scroll hint there would promise a gesture
    // the reader cannot perform.
    val (webView, bridge) = createBridge()
    instrumentation.runOnMainSync { bridge.setQuestion(true) }
    bridge.setDocument(WIDE_FORMULA)
    awaitReady(bridge)

    val state = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
    assertFalse("the question card must not be marked scrollable, saw $state",
        state.contains("\"scrollable\":true"))
    assertTrue("the question card must show no fade, saw $state",
        state.contains("\"mask\":\"none\""))
}

@Test
fun a_streamed_render_keeps_the_scroll_mark() {
    // Every chunk re-renders and rebuilds the formula nodes; the mark must be recomputed.
    val (webView, bridge) = createBridge()
    bridge.setDocument(WIDE_FORMULA)
    awaitReady(bridge)

    instrumentation.runOnMainSync { bridge.appendChunk("\n\n补充说明。") }
    val state = awaitJsContains(webView, MATH_SCROLL_STATE_SCRIPT, "\"scrollable\":true")
    assertTrue("a re-rendered formula must be re-marked, saw $state",
        state.contains("\"scrollable\":true"))
}
```

```kotlin
const val WIDE_FORMULA =
    "${'$'}${'$'}U_{d0} = C_e n + I_{dL} R = 0.127 \\times 500 + 10 \\times 2 " +
        "= 63.5 + 20 = 83.5\\text{V}${'$'}${'$'}"
const val MATH_SCROLL_STATE_SCRIPT =
    "(function(){var b=document.querySelector('.katex-display');" +
        "if(!b){return '{\"missing\":true}';}" +
        "var s=getComputedStyle(b);" +
        "return JSON.stringify({scrollable:b.classList.contains('is-scrollable')," +
        "atEnd:b.classList.contains('is-scrolled-end')," +
        "mask:s.maskImage||s.webkitMaskImage||'none'});})()"
const val SCROLL_MATH_TO_END_SCRIPT =
    "(function(){var b=document.querySelector('.katex-display');" +
        "b.scrollLeft=b.scrollWidth;b.dispatchEvent(new Event('scroll'));return 'ok';})()"
const val SCROLL_MATH_TO_START_SCRIPT =
    "(function(){var b=document.querySelector('.katex-display');" +
        "b.scrollLeft=0;b.dispatchEvent(new Event('scroll'));return 'ok';})()"
```

补 import：`org.junit.Assert.assertFalse`。

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.AnswerWebViewTest`

Expected: `a_wide_display_formula_shows_that_it_can_scroll` 与 `a_streamed_render_keeps_the_scroll_mark` 失败（`awaitJsContains` 轮询 5s 超时，最后一次读到 `scrollable:false`）；`a_formula_that_fits_has_no_fade` 与 `the_question_card_never_offers_a_horizontal_scroll` 通过（它们断言的是「没有」，护栏）。其余用例通过。

- [ ] **Step 3: 实现 CSS**

在 `index.html` 的 `.katex-display` 规则之后追加：

```css
/*
 * A display formula wider than the card scrolls horizontally. Android's scrollbars are
 * overlay-only and invisible at rest, so the formula reads as cut off; the fade marks that
 * there is more to the right, and is dropped once the reader reaches the end.
 */
.katex-display.is-scrollable {
    -webkit-mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent);
    mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent);
}

.katex-display.is-scrollable.is-scrolled-end {
    -webkit-mask-image: none;
    mask-image: none;
}
```

- [ ] **Step 4: 实现 `render.js` 的状态标记**

在 `scheduleContentHeightReport` 之前新增：

```js
/**
 * Marks display formulas that scroll horizontally so the page can fade their right edge.
 * The question card cannot scroll (its WebView drops touch), so it never gets the mark.
 */
function updateMathScrollState() {
    var isQuestion = document.documentElement.getAttribute('data-question') === 'true';
    var blocks = content.querySelectorAll('.katex-display');
    for (var i = 0; i < blocks.length; i += 1) {
        var block = blocks[i];
        var scrollable = !isQuestion && block.scrollWidth > block.clientWidth + 1;
        var atEnd = block.scrollLeft + block.clientWidth >= block.scrollWidth - 1;
        block.classList.toggle('is-scrollable', scrollable);
        block.classList.toggle('is-scrolled-end', scrollable && atEnd);
    }
}
```

在双 rAF 回调里、`reportContentHeight()` 之前调用：

```js
window.requestAnimationFrame(function () {
    window.requestAnimationFrame(function () {
        heightReportScheduled = false;
        updateMathScrollState();
        reportContentHeight();
    });
});
```

在 `document.addEventListener('selectionchange', …)` 旁边加捕获监听（scroll 不冒泡）：

```js
// Scroll does not bubble; capture catches the horizontal scroll of a display formula.
content.addEventListener('scroll', updateMathScrollState, true);
```

- [ ] **Step 5: 跑测试确认通过**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.AnswerWebViewTest`

Expected: 全部通过，含新用例。

- [ ] **Step 6: 提交**

```bash
git add core/render/src/main/assets/render/index.html \
        core/render/src/main/assets/render/render.js \
        core/render/src/androidTest/java/com/jacob/answerassistant/render/AnswerWebViewTest.kt
git commit -m "feat: fade the right edge of a scrollable display formula"
```

---

### Task 2: `\\*` 的反斜杠计数

**Files:**
- Modify: `core/render/src/main/assets/render/math.js:55-67`
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt`

**Interfaces:**
- Consumes: `math.js` 现有的 `INLINE_MATH`、`looksLikeMath`、`maskEscapedDollars`。
- Produces: 无新导出；`escapeInlineMath` 行为改为「前导反斜杠为奇数才算已转义」。

- [ ] **Step 1: 写失败测试**

在 `RenderMathDeviceTest` 新增：

```kotlin
@Test
fun a_doubled_backslash_does_not_let_the_asterisk_swallow_the_dollar() {
    // `\\` is a literal backslash to Markdown, so the `*` after it is a live delimiter; only
    // an odd run of backslashes escapes the mark. Left alone, it opens emphasis that eats the
    // formula's closing `$` and the formula never reaches KaTeX.
    val report = renderAndInspect("值为 ${'$'}a\\\\*b${'$'} 到 c*。")

    assertEquals("the formula must still reach KaTeX", 1, report.katex)
    assertEquals("the asterisk after a doubled backslash must not open emphasis", 0, report.em)
    assertTrue("the trailing asterisk must stay literal text", report.text.contains("到 c*"))
}

@Test
fun an_odd_backslash_run_still_protects_the_asterisk() {
    // Three backslashes are one literal `\` plus an escaped `*`, so the mark stays untouched.
    val report = renderAndInspect("值为 ${'$'}a\\\\\\*b${'$'} 到 c*。")

    assertEquals("the formula must still reach KaTeX", 1, report.katex)
    assertEquals("an escaped asterisk must not open emphasis", 0, report.em)
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest`

Expected: 新用例失败于 `the formula must still reach KaTeX expected:<1> but was:<0>`，且 `em` 为 1。其余用例通过。

- [ ] **Step 3: 实现反斜杠计数**

在 `escapeInlineMath` 之前新增：

```js
/**
 * Whether the mark at [offset] is escaped by an odd run of backslashes. An even run means the
 * backslashes are themselves literal (`\\*` is a `\` followed by a live `*`), so the mark still
 * needs escaping.
 */
function isEscapedAt(text, offset) {
    var count = 0;
    var index = offset - 1;
    while (index >= 0 && text.charAt(index) === '\\') {
        count += 1;
        index -= 1;
    }
    return count % 2 === 1;
}
```

把 `escapeInlineMath` 里的回调替换为：

```js
return '$' + body.replace(/[*_]/g, function (mark, markOffset, markWhole) {
    return isEscapedAt(markWhole, markOffset) ? mark : '\\' + mark;
}) + '$';
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest`

Expected: 12 条全部通过（`escaped_asterisks_are_left_alone` 仍须绿）。

- [ ] **Step 5: 提交**

```bash
git add core/render/src/main/assets/render/math.js \
        core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "fix: count backslashes before an escaped math mark"
```

---

### Task 3: 测试可信度（错误色选择器、断言信息、两条用例）

**Files:**
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt`

**Interfaces:**
- Consumes: Task 2 之后的 `RenderMathDeviceTest`。
- Produces: 无生产代码改动。

- [ ] **Step 1: 换掉硬编码错误色并补断言信息**

`renderAndInspect` 的脚本里：

```kotlin
// KaTeX paints a parse error as `.katex-error`, and an undefined command in text mode as
// `mstyle[mathcolor]`; either one means a fragment was coloured as an error.
append("red: document.querySelectorAll('.katex-error, mstyle[mathcolor]').length,")
```

`middle_dot_in_an_answer_body_renders_without_error` 与
`middle_dot_in_display_math_renders_without_error` 里裸的 `assertEquals` 补信息：

```kotlin
assertEquals("the formula must render", 1, report.katex)
assertEquals("no KaTeX error node may appear", 0, report.red)
```

- [ ] **Step 2: 加两条用例**

```kotlin
@Test
fun display_math_keeps_its_asterisk() {
    // Display math is stashed before the Markdown pass, so its `*` never opens emphasis.
    val report = renderAndInspect("${'$'}${'$'}a*b${'$'}${'$'}")

    assertEquals("the display formula must render", 1, report.katex)
    assertEquals("no emphasis may appear", 0, report.em)
    assertFalse("no raw delimiter may survive", report.text.contains("$$"))
}

@Test
fun an_unclosed_inline_dollar_keeps_the_emphasis() {
    // A lone `$` is not a delimiter: the text stays literal and the emphasis still works.
    val report = renderAndInspect("成本 ${'$'}5 和 *重点*")

    assertEquals("an unclosed dollar is not a formula", 0, report.katex)
    assertEquals("the emphasis must survive", 1, report.em)
    assertTrue("the price must stay literal", report.text.contains("\$5"))
}
```

- [ ] **Step 3: 跑测试确认通过**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest`

Expected: 14 条全部通过。若 `red` 选择器换法改变了既有结论（某条中点用例突然 `red>0`），说明 `mstyle[mathcolor]` 命中了非错误节点，停下来查。

- [ ] **Step 4: 提交**

```bash
git add core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "test: cover display asterisks and an unclosed dollar"
```

---

### Task 4: 跟随按钮淡出期禁用点击

**Files:**
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt:106-111`
- Test: `core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt`

**Interfaces:**
- Consumes: `FollowButton(visible, contentDescription, onClick, modifier)` 现有签名。
- Produces: 无签名变化；`visible=false` 时点击语义为 `Disabled`。

- [ ] **Step 1: 写失败测试**

```kotlin
@Test
fun the_fading_button_does_not_take_taps() {
    var visible by mutableStateOf(true)
    var taps = 0
    compose.setContent {
        AnswerTheme {
            FollowButton(
                visible = visible,
                contentDescription = FOLLOW_LABEL,
                onClick = { taps++ },
            )
        }
    }
    compose.waitForIdle()

    compose.mainClock.autoAdvance = false
    visible = false
    compose.mainClock.advanceTimeByFrame()

    compose.onNodeWithTag(FOLLOW_BUTTON_TAG)
        .assertExists()
        .assertIsNotEnabled()
    compose.mainClock.autoAdvance = true
    assertEquals("a tap during the exit must not resume following", 0, taps)
}
```

补 import：`androidx.compose.ui.test.assertIsNotEnabled`。

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FollowButtonTest*"`

Expected: `the_fading_button_does_not_take_taps` 失败（节点仍为 enabled）。其余通过。

- [ ] **Step 3: 实现**

`FollowButton.kt` 的 `.clickable(...)` 加 `enabled`：

```kotlin
.clickable(
    enabled = visible,
    interactionSource = interactionSource,
    indication = null,
    role = Role.Button,
    onClick = onClick,
)
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FollowButtonTest*"`

Expected: 7 条全部通过。

- [ ] **Step 5: 提交**

```bash
git add core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt \
        core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt
git commit -m "fix: stop the fading follow button from taking taps"
```

---

## 收尾

- [ ] 全量 `./gradlew.bat test`
- [ ] `./gradlew.bat :app:installDebug`，真机核对：
  - 解答详情里 `U_{d0} = …` 的公式右缘有渐隐；手指横滑到末尾后渐隐消失；截图与像素测量记入台账。
  - 正常宽度的公式没有渐隐。
  - 面板里滚动离开底部 → 跟随按钮出现；滚回底部 → 按钮消失且点击行为不变。
