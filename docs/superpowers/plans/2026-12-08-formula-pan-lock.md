# 可横滑公式的轴向锁定实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 从可横滑公式上起手的手势不再触发纵向滚动，横滑跟手到底。

**Architecture:** 只改渲染页 CSS。`.katex-display.is-scrollable` 加 `touch-action: pan-x`，禁掉该区域的纵向平移、保留原生横向滚动。`render.js` 已经在可滚动的块上打这个 class，不需要改。

**Tech Stack:** 离线 WebView 页面（CSS + markdown-it + KaTeX）、JVM 单测、Kotlin 仪器测试。

**Spec:** `docs/superpowers/specs/2026-12-08-formula-pan-lock-design.md`

## Global Constraints

- 渲染页保持离线：不引入 CDN、不新增运行时依赖；不改 `katex/` 资产。
- 只在可横滑的块上生效；放得下的公式必须完全不受影响（`touch-action` 保持 `auto`）。
- 不改 `overflow-x`、不改字号、不改渐隐逻辑。
- 注释英文；UI 文案中文；提交信息英文 Conventional Commits，首行 ≤72 字符，正文 `-` 列表。
- 测试位置：仪器测试放 `src/androidTest`，JVM 测试放 `src/test`。
- **真机验收需要设备 `100.124.39.59:5555` 在线。** 设备不在线时 Task 1 可完成；Task 2 的 Step 3–4、Task 3 全部停下并记入台账，不得用「代码看起来对」代替。禁止 `adb disconnect`、`adb kill-server`。
- 真机验证是验收的一部分：没有截图与命令输出，不得声称「已修复」。
- 临时调试日志确认完立刻删掉，不要留在提交里。

## Review Focus

- **竖划起手在放得下的公式上**：必须照常滚动页面——未打 `is-scrollable`，`touch-action` 保持 `auto`。
- **竖划起手在公式以外**（正文、代码块、标题、列表）：必须照常滚动页面。
- **解答详情页**：纵向滚动由外层 Compose `verticalScroll` 承担，不在 WebView 内，CSS 有可能挡不住。必须真机确认；挡不住时不得就地打补丁，回到 brainstorming 另案设计。
- **可横滑公式上的长按选词**：`touch-action` 不得吞掉长按，选中与复制行为必须不变。
- **面板的纵向滚动整体仍在**：只有起手在可横滑公式上的手势被锁；从公式以外竖划仍要滚面板。

---

### Task 1: `.is-scrollable` 声明 `touch-action: pan-x`

**Files:**
- Modify: `core/render/src/main/assets/render/index.html:273-276`
- Test: `core/render/src/test/java/com/jacob/answerassistant/render/MathPanLockCssTest.kt`（新建）

**Interfaces:**
- Consumes: `render.js` 的 `updateMathScrollState()` 已经维护的 `is-scrollable` class（`render.js:222-233`）。
- Produces: 页面 CSS 行为；不新增 `window.AnswerRender` 成员，不改 `render.js`。

- [ ] **Step 1: 写失败测试**

新建 `MathPanLockCssTest.kt`。测试直接读随包发布的页面文件，把 CSS 里某个选择器的规则块切出来断言——这是唯一能在没有设备时钉住「页面确实声明了 pan-x」的办法；计算值与真实手势由 Task 2 的真机测试证明。

```kotlin
package com.jacob.answerassistant.render

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A gesture that starts on a wide formula must never pan the page vertically, so the formula's
 * horizontal drag keeps tracking the finger. The rule lives in the shipped page, not in Kotlin,
 * so this reads the page itself.
 */
class MathPanLockCssTest {

    @Test
    fun a_scrollable_formula_locks_the_vertical_axis() {
        val rule = ruleFor(".katex-display.is-scrollable")

        assertThat(rule).contains("touch-action: pan-x;")
    }

    @Test
    fun a_formula_that_fits_keeps_the_default_touch_action() {
        // The base rule must stay free of `touch-action`; a formula that does not scroll has no
        // horizontal drag to protect, and its vertical swipes must keep scrolling the page.
        assertThat(ruleFor(".katex-display")).doesNotContain("touch-action")
    }

    /** The declaration block of the rule whose selector is exactly [selector]. */
    private fun ruleFor(selector: String): String {
        val page = pageHtml()
        val start = page.indexOf("\n        $selector {")
        assertTrue("the page must declare a rule for $selector", start >= 0)
        val open = page.indexOf('{', start)
        val close = page.indexOf('}', open)
        return page.substring(open + 1, close)
    }

    private fun pageHtml(): String {
        // Depending on the runner, the working directory is the module or the repo root.
        val page = listOf(
            File("src/main/assets/render/index.html"),
            File("core/render/src/main/assets/render/index.html"),
        ).firstOrNull { it.isFile }
        assertTrue("the render page must be readable from the test's working directory",
            page != null)
        return page!!.readText()
    }
}
```

- [ ] **Step 2: 跑测试确认它失败**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*MathPanLockCssTest*"`

Expected: `a_scrollable_formula_locks_the_vertical_axis` 失败于 `contains("touch-action: pan-x;")`（规则块里没有这一行）；`a_formula_that_fits_keeps_the_default_touch_action` 通过。若失败信息是找不到文件或找不到选择器，先修测试的定位方式，不要改实现。

**若两条都报「the render page must be readable from the test's working directory」**：Gradle 的测试工作目录不是模块目录。改用 Robolectric 的 `RuntimeEnvironment.getApplication().assets.open("render/index.html")`（`testOptions.unitTests.isIncludeAndroidResources = true` 已开），并加 `@RunWith(RobolectricTestRunner::class)`——这一步只换读取方式，断言不动。

- [ ] **Step 3: 加规则**

在 `index.html` 的 `.katex-display.is-scrollable` 规则块里加一行，并补一句说明为什么只在这一块上锁：

```css
/*
 * A wide formula is dragged sideways; a diagonal swipe must not hand the gesture to the page's
 * vertical scroll, which would cancel the drag mid-stroke. Only the blocks that can actually
 * scroll sideways get the lock — a formula that fits keeps the default, so vertical swipes over
 * it still scroll the page.
 */
.katex-display.is-scrollable {
    touch-action: pan-x;
    -webkit-mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent);
    mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent);
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*MathPanLockCssTest*"`

Expected: 2 条全部通过。

- [ ] **Step 5: 提交**

```bash
git add core/render/src/main/assets/render/index.html \
        core/render/src/test/java/com/jacob/answerassistant/render/MathPanLockCssTest.kt
git commit -m "fix: lock the vertical axis on scrollable formulas"
```

---

### Task 2: 真机断言计算出的 `touch-action`

**Files:**
- Modify: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt:168-217`（两条已有用例）与 `:451-459`（状态脚本）

**Interfaces:**
- Consumes: Task 1 的 CSS 规则；现有的 `withPage` / `awaitScrollUpdate` / `scrollUpdates` 辅助方法。
- Produces: `MATH_SCROLL_STATE_SCRIPT` 多出一个 `touchAction` 字段，供后续断言使用。

- [ ] **Step 1: 扩展状态脚本**

在 `MATH_SCROLL_STATE_SCRIPT` 的 `JSON.stringify({...})` 里、`mask:` 之前加一项：

```kotlin
"touchAction:s.touchAction," +
```

- [ ] **Step 2: 写失败断言**

在 `a_wide_display_formula_shows_that_it_can_scroll` 里，`before` 的三条断言之后加：

```kotlin
assertTrue("a scrollable formula must lock the vertical axis, saw $before",
    before.contains("\"touchAction\":\"pan-x\""))
```

在 `a_formula_that_fits_has_no_fade` 里，`state` 的两条断言之后加：

```kotlin
assertTrue("a formula that fits must keep the default touch action, saw $state",
    state.contains("\"touchAction\":\"auto\""))
```

- [ ] **Step 3: 在真机上跑，确认第二条断言先红**

Run: `./gradlew.bat :core:render:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.jacob.answerassistant.render.RenderMathDeviceTest`

Expected: `pan-x` 那条断言失败（改动前计算值为 `auto`），`auto` 那条通过。若 `pan-x` 也通过，说明 Task 1 的规则已生效——此时临时注释掉 `index.html` 里的 `touch-action: pan-x;` 再跑一次看红，看完立刻恢复；这一步的红是本任务的可信度来源，不做等于没测。

- [ ] **Step 4: 恢复后跑，确认全绿**

Run: 同上

Expected: 18/18 通过（本轮只加断言，不新增用例）。

- [ ] **Step 5: 提交**

```bash
git add core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "test: pin the touch action of scrollable formulas"
```

---

### Task 3: 真机手势验收与全量测试

**Files:**
- 无代码改动（若验收不通过，按 Global Constraints 回到 brainstorming，不在本任务里改实现）。

**Interfaces:**
- Consumes: Task 1、Task 2 的产物。
- Produces: 台账里的验收证据。

- [ ] **Step 1: 装机**

Run: `./gradlew.bat :app:installDebug`

- [ ] **Step 2: 面板里斜划**

打开一条含超宽公式的答案，展开面板，手指落在公式上、约 30° 斜划。

Expected: 只有公式横滑，面板页面不动；松手后公式停在手指停的位置附近（原生惯性仍在）。截图记入台账。

- [ ] **Step 3: 面板里从公式以外竖划**

Expected: 面板页面正常纵向滚动，跟随按钮行为不变。

- [ ] **Step 4: 面板里在放得下的公式上竖划**

Expected: 面板页面正常纵向滚动（该公式没有 `is-scrollable`）。

- [ ] **Step 5: 详情页里斜划**

进入解答详情，手指落在超宽公式上约 30° 斜划。

Expected: 只有公式横滑，详情页不动。**若详情页仍被 Compose 抢走纵向滚动**：停下，记入台账，回到 brainstorming 另案设计——不得在 `AnswerWebView` 里就地加 `requestDisallowInterceptTouchEvent`（DOWN 时无法同步问 JS 命中哪一块，盲目禁止会连页面纵向滚动一起废掉）。

- [ ] **Step 6: 长按选词**

在超宽公式上长按并拖动选择。

Expected: 选中与复制行为与改动前一致，`touch-action` 不吞长按。

- [ ] **Step 7: 全量测试**

Run: `./gradlew.bat test`

Expected: 全绿。

- [ ] **Step 8: 台账**

把 Step 2–6 的截图路径、像素测量与命令输出写进 `.superpowers/sdd/2026-12-08-render-leftovers/progress.md`（同一工作区）。

---

## 收尾

- [ ] 全量 `./gradlew.bat test` 绿。
- [ ] 设计文档 `docs/superpowers/specs/2026-12-08-formula-pan-lock-design.md` 与本计划一同提交。
- [ ] 若 Task 3 Step 5 证明详情页挡不住，本轮只交付面板侧的修复，另开设计。
