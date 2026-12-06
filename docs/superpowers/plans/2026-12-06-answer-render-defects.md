# 答案渲染缺陷修复实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让行内 `$…$` 公式在浮窗、解答详情页的答案卡与题目卡里正常渲染，并让跟随按钮呈现原型那样的投影。

**Architecture:** 行内公式的修复放在渲染页的 JS 管线里——在 markdown-it 之前转义公式体内的 `*`/`_`，让 Markdown 看不到公式内部，KaTeX auto-render 保持原样。按钮阴影改为 `drawBehind` 手绘径向渐变，替代不可见的平台 elevation 阴影。

**Tech Stack:** 离线 WebView 页面（markdown-it 14.1.0 + KaTeX + auto-render）、Kotlin + Jetpack Compose、Robolectric/Instrumented Test。

**Spec:** `docs/superpowers/specs/2026-12-06-answer-render-defects-design.md`

## Global Constraints

- 渲染页必须保持离线：不引入 CDN、不新增运行时依赖。
- 注释英文；UI 文案中文；提交信息英文 Conventional Commits，首行 ≤72 字符，正文 `-` 列表。
- 动效只动 `graphicsLayer`，≤300ms，进出 ease-out，尊重系统「移除动画」。
- 测试位置：Robolectric Compose 测试 `src/testDebug`，仪器测试 `src/androidTest`。
- 真机验证是验收的一部分，Task 3 完成前不得声称「已修复」。

## Review Focus

- 公式体内已有 `\*`（LaTeX 字面星号）：转义必须跳过，否则 `\\*` 会重新变成强调起点。
- 代码块与行内代码里的 `$`、`*`：必须先被 stash，不能被转义规则碰到。
- 未闭合的 `$` 或货币写法（`$5`）：行为必须与修复前一致，不得多出可见字符。
- 跨 chunk 的流式追加：转义作用在 JS 累积的完整 markdown 上，不能放在 Kotlin 侧按 chunk 处理。
- 深色主题下按钮投影：阴影色 16% alpha 叠在 `#261B22` 上必须仍能分辨，且不能变成一圈灰边。

---

### Task 1: 保护行内公式不被 Markdown 解析

**Files:**
- Modify: `core/render/src/main/assets/render/render.js`
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt`

**Interfaces:**
- Consumes: `extractDisplayMath(text)` 现有的 stash 顺序（代码段 → `$$…$$` → 恢复代码段）。
- Produces: `escapeInlineMath(text: String): String`（IIFE 内部函数，不导出）。

- [ ] **Step 1: 写失败的仪器测试**

新建 `RenderMathDeviceTest`：在真机 WebView 里加载 `file:///android_asset/render/index.html`，
调用 `AnswerRender.setMarkdown("输入偏差 $U_i^*-0$ 经 PI 积分使 $U_c$ 饱和。", false)`，
等渲染完成后读回 DOM，断言：

- `document.querySelectorAll('.katex').length === 2`（两个公式都渲染了）；
- `document.querySelectorAll('em').length === 0`（没有误判斜体）；
- `document.body.textContent` 不含 `$`。

- [ ] **Step 2: 记录 RED 证据**

离线用仓库自带的 `markdown-it.min.js` 渲染同一段样例，确认修复前
`pairs` 小于期望、`oddNodes > 0`、`em > 0`。仪器测试在 Task 3 真机阶段跑，此时不跑。

- [ ] **Step 3: 实现 `escapeInlineMath`**

在 `render.js` 中、`DISPLAY_MATH` 定义旁新增：

```js
var INLINE_MATH = /\$([^\n$]+?)\$/g;
```

并在 `extractDisplayMath` 里 `stripped = protectedText.replace(DISPLAY_MATH, …)` 之后、
恢复 stash 之前插入 `stripped = escapeInlineMath(stripped);`。
函数对匹配到的公式体逐个字符处理：`*` 与 `_` 前若没有反斜杠则补一个反斜杠，其余原样。

- [ ] **Step 4: 验证 GREEN**

同一离线样例断言 `pairs === 59`、`oddNodes === 0`、`em === 0`；
再补两条边界样例：`` `$a*b$` ``（行内代码内不转义）、`$a\*b$`（已转义不重复）。
运行 `./gradlew.bat :core:render:testDebugUnitTest`，应保持全绿。

- [ ] **Step 5: 提交**

```bash
git add core/render/src/main/assets/render/render.js \
        core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "fix: keep inline math away from the markdown emphasis rule"
```

---

### Task 2: 按原型绘制跟随按钮投影

**Files:**
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt`

**Interfaces:**
- Consumes: `LocalAppColors.current.shadow`（`0x1A784256` / `0x80000000`）、`Tokens.EaseOut`。
- Produces: 无新公开 API；`FOLLOW_BUTTON_TAG` 与函数签名不变。

- [ ] **Step 1: 替换阴影实现**

把 `.shadow(elevation = SHADOW_ELEVATION, shape = CircleShape, clip = false, ambientColor = …, spotColor = …)`
换成 `.drawBehind { … }`：圆心在 `(w/2, h/2 + 8dp)`，半径 `20dp + 10dp`，
`Brush.radialGradient` 从 `colors.shadow.copy(alpha = 0.16f)` 过渡到同色 alpha 0，
色标约 `0f / 0.62f / 1f`。位置保持在 `.clip(CircleShape)` 之前。

- [ ] **Step 2: 编译**

Run: `./gradlew.bat :core:render:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: 提交**

```bash
git add core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt
git commit -m "fix: draw the follow button's drop shadow instead of an elevation shadow"
```

---

### Task 3: 真机核对（需要设备）

- [ ] `./gradlew.bat test` 全量绿。
- [ ] `./gradlew.bat :core:render:connectedDebugAndroidTest`（或 `connectedDebugAndroidTest`）→ `RenderMathDeviceTest` 绿。
- [ ] `./gradlew.bat :app:installDebug`，打开浮窗与解答详情页：公式渲染为 KaTeX，无 `$`、无整段斜体。
- [ ] 截图核对按钮投影：浮窗内按钮下缘有柔和阴影；切深色主题再看一次。
- [ ] 截图与像素测量记入 `.superpowers/sdd/2026-12-06-answer-render-defects/progress.md`。
