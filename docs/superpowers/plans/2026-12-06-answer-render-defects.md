# 答案渲染缺陷修复实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让行内 `$…$` 公式在浮窗、解答详情页的答案卡与题目卡里正常渲染，并让跟随按钮呈现原型那样的投影。

**Architecture:** 行内公式的修复放在渲染页的 JS 管线里——在 markdown-it 之前转义公式体内的 `*`/`_`，让 Markdown 看不到公式内部，KaTeX auto-render 保持原样。纯函数单独放在 `math.js`（`window.AnswerMath`），以便在设备外直接驱动。按钮阴影改为 `drawBehind` 手绘径向渐变，替代不可见的平台 elevation 阴影，阴影色按主题取。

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
- 未闭合的 `$` 或货币写法（`$5`）：行为必须与修复前一致，不得多出可见字符；两处价格被误配成一对时不得吞掉中间的 emphasis。
- 跨 chunk 的流式追加：转义作用在 JS 累积的完整 markdown 上，不能放在 Kotlin 侧按 chunk 处理。
- 深色主题下按钮投影：阴影色叠在 `#241A20` 上必须仍能分辨，且不能变成一圈灰边。

---

### Task 1: 保护行内公式不被 Markdown 解析

**Files:**
- Create: `core/render/src/main/assets/render/math.js`
- Modify: `core/render/src/main/assets/render/render.js`
- Modify: `core/render/src/main/assets/render/index.html`
- Test: `core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt`

**Interfaces:**
- Consumes: `extractDisplayMath(text)` 现有的 stash 顺序（代码段 → `$$…$$` → 恢复代码段）。
- Produces: `window.AnswerMath.escapeInlineMath(text: String): String`、
  `window.AnswerMath.looksLikeMath(body: String): Boolean`。

- [x] **Step 1: 写失败的仪器测试**

新建 `RenderMathDeviceTest`：在真机 WebView 里加载 `file:///android_asset/render/index.html`，
调用 `AnswerRender.setMarkdown(…, false)`，等渲染完成后读回 DOM。四条用例：
主样例（3 个公式全部进 KaTeX、0 个 `<em>`、无残留 `$`）、已转义 `\*` 不重复转义、
行内代码保留字面 `$`、`价格 $5 和 *重点* 到 $10` 不吞 emphasis。

实现细节（真机踩坑）：不能用 `ActivityScenario`，MIUI 会拒绝仪器进程启动 Activity；
改用 `InstrumentationRegistry.getInstrumentation().runOnMainSync { WebView(targetContext) }`。

- [x] **Step 2: 记录 RED 证据**

`if (false && window.AnswerMath)` 临时关闭转义，`connectedDebugAndroidTest` →
`tests=4 failures=1`（主样例失败，另三条通过）。恢复后全绿。

- [x] **Step 3: 实现 `math.js` 与接线**

`math.js` 暴露 `escapeInlineMath`：对每个完整 `$…$`，体内 `*`/`_` 前若没有反斜杠则补一个；
源文里已转义的 `\$` 不当定界符。只转义 `looksLikeMath(body)` 为真的对——定界符内侧无空白、
体内无中文/全角标点（`\text{…}` 内的中文除外）。

`render.js` 在 `DISPLAY_MATH` 替换之后、恢复 stash 之前插入
`if (window.AnswerMath) { stripped = window.AnswerMath.escapeInlineMath(stripped); }`。
`index.html` 在 `render.js` 之前加载 `math.js`。

- [x] **Step 4: 验证 GREEN**

`connectedDebugAndroidTest` → `tests=4 failures=0`；`./gradlew.bat test --rerun-tasks` 全量绿。

- [x] **Step 5: 提交**

```bash
git add core/render/src/main/assets/render/math.js \
        core/render/src/main/assets/render/render.js \
        core/render/src/main/assets/render/index.html \
        core/render/src/androidTest/java/com/jacob/answerassistant/render/RenderMathDeviceTest.kt
git commit -m "fix: keep inline math away from the markdown emphasis rule"
```

---

### Task 2: 按原型绘制跟随按钮投影

**Files:**
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt`
- Test: `core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt`

**Interfaces:**
- Consumes: `LocalAppColors.current`（`shadow = 0x1A784256` / `0x80000000`、`isDark`）、`Tokens.EaseOut`。
- Produces: `internal fun followShadowColor(colors: AppColors): Color`；`FOLLOW_BUTTON_TAG` 与
  `FollowButton` 签名不变。

- [x] **Step 1: 替换阴影实现**

把 `.shadow(…)` 换成 `.drawBehind { … }`：圆心在 `(w/2, h/2 + 8dp)`，半径
`20dp + 12dp`，`Brush.radialGradient` 色标 `0f / 0.62f / 0.82f / 1f`
（0.82 处 alpha ×0.45）。位置保持在 `.clip(CircleShape)` 之前。

- [x] **Step 2: 写失败的阴影可见性测试**

`FollowButtonTest` 加 `the_light_drop_shadow_reads_against_the_panel` /
`the_dark_drop_shadow_reads_against_the_panel`：`followShadowColor(colors)` 叠加到
`colors.cardSolid` 后，亮度相对面板下降 ≥10%。深色条 RED：`1.0488:1` → 改成亮度下降后
仍 RED（`0.025`）。

- [x] **Step 3: 阴影色按主题取**

`followShadowColor`：浅色 `colors.shadow.copy(alpha = 0.16f)`；深色
`colors.shadow.copy(alpha = 0.30f)`（原型深色 `--shadow` 是 50%，按 12dp 扩散调低）。

- [x] **Step 4: 验证 GREEN**

`./gradlew.bat :core:render:testDebugUnitTest --tests "*FollowButtonTest*"` → `tests=6 failures=0`。

- [x] **Step 5: 提交**

```bash
git add core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt \
        core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt
git commit -m "fix: draw the follow button's drop shadow instead of an elevation shadow"
```

---

### Task 3: 真机核对（需要设备）

- [x] `./gradlew.bat test` 全量绿。
- [x] `./gradlew.bat :core:render:connectedDebugAndroidTest` → `RenderMathDeviceTest` 4/4 绿。
- [x] `./gradlew.bat :app:installDebug`，打开浮窗与解答详情页：公式渲染为 KaTeX，无 `$`、无整段斜体。
- [x] 截图核对按钮投影：浮窗内按钮下缘有柔和阴影；切深色主题再看一次。
- [x] 截图与像素测量记入 `.superpowers/sdd/2026-12-06-answer-render-defects/progress.md`。
- [ ] 新发现（本计划外）：超宽 display math 在答案卡被 `overflow-x:auto` 裁在右缘，见 progress.md；需单独立项。
