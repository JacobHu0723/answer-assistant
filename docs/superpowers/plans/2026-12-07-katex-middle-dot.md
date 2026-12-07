# KaTeX 中点渲染修复实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让公式里的 `·`（U+00B7）渲染成 `⋅`，不再出现红色 `\cdotp` 源码。

**Architecture:** 在渲染页 JS 管线里做源码级归一化——数学区域内的 U+00B7 替换为 U+22C5（KaTeX 无对应宏，text/math 模式都正常）。纯函数放在 `math.js`（`window.AnswerMath`），`render.js` 在 display 与 inline 两条路径上各接一次。正文里的 `·` 不动。

**Tech Stack:** 离线 WebView 页面（markdown-it 14.1.0 + KaTeX 0.16.11 + auto-render）、Kotlin 仪器测试。

**Spec:** `docs/superpowers/specs/2026-12-07-katex-middle-dot-design.md`

## Global Constraints

- 渲染页保持离线：不引入 CDN、不新增运行时依赖；不改 `katex/` 资产。
- 注释英文；UI 文案中文；提交信息英文 Conventional Commits，首行 ≤72 字符，正文 `-` 列表。
- 测试位置：仪器测试放 `src/androidTest`。
- 真机验证是验收的一部分：没有截图与命令输出，不得声称「已修复」。
- 不改系统提示词、不改历史数据。

## Review Focus

- `$$…$$` display 路径：`renderDisplayMath` 直接调 `katex.renderToString`，不经过 inline 的归一化——漏接就仍会红。
- 代码段里的 `·`：`` `$a·b$` `` 必须原样保留（`extractDisplayMath` 已 stash，归一化必须发生在 stash 之后）。
- 正文里的 `·`：数学区域之外（如 `单位是 V·min/r`）必须保持不变。
- 价格误配：`价格 $5 和 *重点* 到 $10` 这一对不是公式，其 body 内的字符不得被替换。
- 已转义的 `\$`：`\$5` 不是定界符，不得触发配对。

---

### Task 1: 归一化公式内的 U+00B7

**Files:**
- Modify: `core/render/src/main/assets/render/math.js`
- Modify: `core/render/src/main/assets/render/render.js`
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt`

**Interfaces:**
- Consumes: `math.js` 现有 `INLINE_MATH` 正则、`TEXT_GROUP`、`NOT_MATH`、`looksLikeMath(body)`；`render.js` 现有 `extractDisplayMath(text)` 的 stash 顺序与 `renderDisplayMath(blocks)`。
- Produces:
  - `window.AnswerMath.normalizeMathBody(body: string): string` — 把 U+00B7 全部替换为 U+22C5。
  - `window.AnswerMath.normalizeInlineMath(text: string): string` — 对每个完整 `$…$` 对（跳过源文已转义的 `\$`、跳过 `looksLikeMath(body)` 为假的体）替换其体内的 U+00B7。

- [x] **Step 1: 扩展仪器测试的 Report，并写六条失败用例**

在 `RenderMathDeviceTest` 的 `scriptFor` 里加一项统计，并让 `Report` 解析它：

```kotlin
// scriptFor 里，在 em 之后追加：
append("red: document.querySelectorAll('mstyle[mathcolor=\"#cc0000\"]').length,")

// Report：
private data class Report(val katex: Int, val em: Int, val red: Int, val text: String)
// parse 里补 red = json.getInt("red")，并把构造调用改成四个参数
```

新增四条用例（`'·'` 是 U+00B7，`'⋅'` 是 U+22C5）：

```kotlin
@Test
fun middle_dot_inside_text_renders_without_error() {
    // Exact stored question of session 1f84ef26-13c5-4d81-86d9-8ac685dc7f34.
    val report = renderAndInspect("${'$'}C_e=0.127\\text{V·min/r}${'$'}")

    assertEquals("the formula must render", 1, report.katex)
    assertEquals("no KaTeX error node may appear", 0, report.red)
    assertFalse("no control-word source may leak", report.text.contains("\\cdotp"))
    assertTrue("the middle dot must be the math operator", report.text.contains('⋅'))
}

@Test
fun middle_dot_in_an_answer_body_renders_without_error() {
    // Exact answer-body formula of the same session.
    val report = renderAndInspect(
        "${'$'}\\alpha=\\dfrac{U_{nm}^*}{n_N}=\\dfrac{15}{1500}=0.01\\ \\text{V·min/r}${'$'}"
    )

    assertEquals(1, report.katex)
    assertEquals(0, report.red)
    assertFalse(report.text.contains("\\cdotp"))
}

@Test
fun middle_dot_in_display_math_renders_without_error() {
    val report = renderAndInspect("${'$'}${'$'}C_e=0.127\\text{V·min/r}${'$'}${'$'}")

    assertEquals(1, report.katex)
    assertEquals(0, report.red)
    assertFalse(report.text.contains("\\cdotp"))
}

@Test
fun middle_dot_outside_math_and_inside_code_is_untouched() {
    val report = renderAndInspect("单位是 V·min/r，行内 `${'$'}a·b${'$'}`，公式 ${'$'}c·d${'$'}。")

    assertTrue("prose keeps its middle dot", report.text.contains("V·min/r"))
    assertTrue("the code span keeps its source", report.text.contains("\$a·b\$"))
    assertEquals("only the formula outside code renders", 1, report.katex)
    assertEquals(0, report.red)
}

@Test
fun escaped_dollar_amounts_are_not_normalized() {
    val report = renderAndInspect("价格 \\${'$'}5 和 \\${'$'}10。")

    assertEquals("prices are not formulas", 0, report.katex)
    assertEquals(0, report.red)
    assertTrue("both prices keep their dollar sign", report.text.contains("\$5") && report.text.contains("\$10"))
}
```

- [x] **Step 2: 记录 RED 证据（浏览器，设备离线，见 progress.md）**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest`

Expected: `tests=10 failures=5` —— 前三条（题目卡、答案正文、display）因 `red > 0` 且 `text.contains("\cdotp")` 失败。后两条是回归护栏，此时就应通过；若它们也红，说明测试写错了。若前三条通过，说明测试没测到目标行为，停下来检查。

- [x] **Step 3: 实现 `math.js` 的两个函数**

在 `math.js` 的 IIFE 内新增（`INLINE_MATH`、`looksLikeMath` 已有，直接复用）：

```js
var MIDDLE_DOT = /\u00b7/g;
var MATH_MIDDLE_DOT = '\u22c5';

/** KaTeX 0.16.11 registers U+00B7 as a macro that expands to `\cdotp`, which is undefined in
 * text mode; inside `\text{…}` it therefore paints the literal source in red. U+22C5 has no such
 * macro and renders as the same dot in both modes. */
function normalizeMathBody(body) {
    return String(body).replace(MIDDLE_DOT, MATH_MIDDLE_DOT);
}

/** Applies `normalizeMathBody` to every complete `$…$` pair the same way `escapeInlineMath`
 * walks them: a source-escaped `\$` is not a delimiter, and a body that is not a formula
 * (`价格 $5 … $10`) is left alone. */
function normalizeInlineMath(text) {
    return String(text).replace(INLINE_MATH, function (match, body, offset, whole) {
        var escapedDollar = offset > 0 && whole.charAt(offset - 1) === '\\';
        if (escapedDollar || !looksLikeMath(body)) {
            return match;
        }
        return '$' + normalizeMathBody(body) + '$';
    });
}
```

导出：

```js
global.AnswerMath = {
    escapeInlineMath: escapeInlineMath,
    looksLikeMath: looksLikeMath,
    normalizeMathBody: normalizeMathBody,
    normalizeInlineMath: normalizeInlineMath
};
```

- [x] **Step 4: 接线 `render.js`**

`renderDisplayMath`：在 `katex.renderToString` 之前归一化，并复用归一化后的体：

```js
blocks.forEach(function (body, index) {
    var html;
    try {
        html = window.katex.renderToString(
            window.AnswerMath ? window.AnswerMath.normalizeMathBody(body).trim() : body.trim(),
            { displayMode: true, throwOnError: false, strict: false });
    } catch (error) { html = null; }
    ...
```

`extractDisplayMath`：在 `escapeInlineMath` 之后、恢复 stash 之前（代码段仍处于 stash 状态）：

```js
if (window.AnswerMath) {
    stripped = window.AnswerMath.escapeInlineMath(stripped);
    stripped = window.AnswerMath.normalizeInlineMath(stripped);
}
```

- [x] **Step 5: 验证 GREEN（设备已回连，10/10 通过）**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest`

Expected: `tests=10 failures=0 errors=0`。

- [x] **Step 6: 全量单测**

Run: `./gradlew.bat test`

Expected: `BUILD SUCCESSFUL`，`failures 0`。

- [x] **Step 7: 真机截图核对（设备已回连，两处公式均无红字）**

Run: `./gradlew.bat :app:installDebug`，打开历史 → `3-10 根据 ASR、ACR 的作用回答（均 PI）` → 解答详情。题目卡的 `C_e=0.127V⋅min/r` 与答案正文的 `0.01 V⋅min/r` 均无红字、无 `\cdotp`；截图与结论记入 `.superpowers/sdd/2026-12-07-katex-middle-dot/progress.md`。

- [x] **Step 8: 提交**

```bash
git add core/render/src/main/assets/render/math.js \
        core/render/src/main/assets/render/render.js \
        core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "fix: render the middle dot inside KaTeX text without the cdotp macro"
```
