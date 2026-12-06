# 答案浮窗「跟随」圆按钮 — 设计

日期：2026-12-06

## 意图

用户上滑离开流式输出末尾后，浮窗里要有一个明确的、可点按的「回到最新内容」入口。
现有控件是一枚带「跟随」文字的胶囊，贴在内容区右下角；用户要求改成**圆形向下箭头**，
**水平居中、位于内容区偏下**，**浮在文字之上**，**不透明纯色 + 描边 + 阴影**，有立体感。

原型已同步：`design/ui-prototype.html` 的 `.follow-pill`（`#followPill`）。

## 现状

- 控件在 `core/render/.../AnswerWebView.kt` 内，与 WebView 同处一个 `Box`：
  `AnimatedVisibility(visible = followOutput && !following)` + `Surface` 胶囊，
  `Alignment.BottomEnd`、12dp 内边距、`primaryContainer` 填充、`KeyboardArrowDown` 16dp + 文字。
- `following` 由 `render.js` 的 `stickToBottom` 经 `onFollowState` 回报；点击调
  `RenderBridge.scrollToBottom()`。
- 只有浮窗传 `followOutput = true`（`AnswerPanelContent.kt:272`）；详情页与题目卡不传。
- 无任何测试引用 `FOLLOW_BUTTON_TAG`。
- `:core:render` 不依赖 `:core:designsystem`，因此拿不到 `LocalAppColors`、`AnswerIcons`、
  `Tokens`、`rememberReducedMotion`。

## 备选方案

1. **留在 `:core:render`，新增 designsystem 依赖**（选用）。控件紧挨着它要驱动的 bridge，
   颜色/图标/动效 token 与浮窗其余部分同源。
2. 把控件上提到 `:core:overlay` 的 `AnswerPanelContent`。需要把 `following` 状态与
   `scrollToBottom` 从 `AnswerWebView` 里提升出来（新回调 + token 参数），为一个按钮改动
   公共 API，且让「谁知道 bridge」这层职责错位。不选。
3. 用 Material3 色板（`surface`/`outline`/`primary` 恰好映射到 cardSolid/line/accent）。
   省掉依赖，但拿不到 `colors.shadow` 的暖色投影、`AnswerIcons` 的原型线性图标，也拿不到
   `rememberReducedMotion`；按钮会与浮窗其余部分出自两套 token。不选。

## 规格

依据原型 `.follow-pill`：

| 项 | 值 |
|---|---|
| 尺寸 | 40dp × 40dp，`CircleShape` |
| 填充 | `LocalAppColors.current.cardSolid`（不透明） |
| 描边 | 1dp `colors.line` |
| 投影 | elevation 8dp，`ambientColor`/`spotColor` = `colors.shadow`，`clip = false` |
| 图标 | `AnswerIcons.ChevronDown`，18dp，`tint = colors.accent` |
| 位置 | `Alignment.BottomCenter`，`padding(bottom = 16.dp)`，浮在答案文字之上 |
| 显示条件 | `followOutput && !following`（不变） |
| 按压 | `graphicsLayer` 缩放到 0.92，120ms；`rememberReducedMotion()` 为真时不缩放 |
| 进出 | 160ms `Tokens.EaseOut`；透明度 0↔1 同时 `translationY` 6dp→0，**全部经 `graphicsLayer`** |
| 无障碍 | `Role.Button`，`contentDescription = "滚动到底部并跟随"` |
| 点击 | `holder.bridge?.scrollToBottom()` 后立刻 `following = true`（不变） |

进出用 `updateTransition(visible)` 驱动两个 `animateFloat`，而不是 `AnimatedVisibility` 的
`slideInVertically`：后者是 placement 动画，违反「动效只动 graphicsLayer」。控件在
`visible || transition.currentState` 期间保持组合，退出动画因此能播完。

## 文案

`core/render/src/main/res/values/strings.xml` 的 `render_follow` 由「跟随」改为
「滚动到底部并跟随」（原型 `aria-label`）。它现在是 `contentDescription`，不再有可见文字。
`followLabel` 参数保留为覆盖入口。

## 影响面

- `:core:render` 新增 `implementation(project(":core:designsystem"))`。
- `:core:render` 新增 Robolectric + Compose UI 测试依赖与 `testOptions`
  （照抄 `:core:overlay` 的配置），因为现有测试只在 `src/test`，且 `AnswerWebView` 的
  `AndroidView(WebView)` 在 JVM 上不跑 JS，不适合作为被测单元。
- 控件抽成 `core/render/.../FollowButton.kt` 的 `internal fun FollowButton(...)`，
  与 `AnswerWebView` 同包；`AnswerWebView` 只负责状态与回调。
- `design/ui-prototype.html` 已在本次改动中同步（用户提交的 `.follow-pill`）。
- `docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md` §8.2 的
  「显式「跟随」按钮」补一句形态描述。

## 不做

- 不改 `render.js` 的 64px 跟随阈值（原型用 24px，属行为微调，不在本次范围）。
- 不给页面加底部安全区留白：按钮只在上滑后出现，覆盖末尾文字是用户明确要的「浮在文字上」。
- 不动详情页 / 题目卡（它们不传 `followOutput`）。

## 验证

1. `FollowButtonTest`（`core/render/src/testDebug`，Robolectric + `createComposeRule`）：
   - `visible = false` 时不显示；`visible = true` 时显示。
   - 点击回调触发一次。
   - `contentDescription` 为「滚动到底部并跟随」且 `Role.Button`。
   - 40dp 见方，水平居中于根节点。
2. `./gradlew.bat test` 全绿。
3. `:app:installDebug` 真机：截屏后等答案流式输出 → 上滑 → 圆按钮出现在内容区偏下居中
   → 点击回到末尾并消失；截图量像素核对尺寸与位置。
