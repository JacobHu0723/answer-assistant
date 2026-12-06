# 答案浮窗模式标签可点按切换 — 设计

- 状态：已批准，已实现
- 日期：2026-12-06
- 原型基准：`design/ui-prototype.html`（`.overlay-mode`、`#quickModeSwitch`、`toggleQuickMode()`）

## 1. 背景与现状

原型里浮窗左上角的 `.overlay-mode` 已经是 `<button>`：`onclick="toggleQuickMode()"`，
一次写三处 —— 设置开关（`#quickModeSwitch` 的 `.on` / `aria-checked`）、设置副标题
（`#quickModeSub`）、浮窗标签自身的文字与 `aria-pressed`。设置页的开关走同一个函数，
所以两个方向天然同步。

Kotlin 侧只做了一半：

- 设置 → 浮窗已通：`SettingsStore.settings` → `OverlayController` 的 settings observer →
  `PanelUiState.quickMode` → `AnswerPanelContent` 的标签文字。
- 浮窗 → 设置**没有路径**：标签是纯 `Text`，`AnswerPanelContent` 没有切换回调。
- 标签样式是 `colors.muted` 纯文字，原型是 accent 字色 + accent-soft 底 + 9dp 圆角。
- 「按在按钮上不拖窗」在 Kotlin 里**尚未成立**：`OverlayDragInterceptor` 对顶部 64dp 内
  的任何按下都开始追踪，移动超过 8dp 就变成拖动并向子 View 发 CANCEL。现有 header 按钮
  （截屏、退出）同样如此，只是没人报告过。
- 设置副标题只有一句 `settings_quick_mode_desc`（快速模式那句），没有思考模式那句。

## 2. 目标 / 非目标

目标：

1. 浮窗标签是按钮，点一下在「快速模式 / 思考模式」之间切换。
2. 双向同步：点浮窗标签 = 拨设置开关，设置页开关与副标题随之更新；拨设置开关浮窗标签随之更新。
3. 按在标签上不会拖动浮窗；按下有轻微缩小（0.94，120ms，只动 `graphicsLayer`）。
4. 标签视觉对齐原型：accent 字色、accent-soft 底、9dp 圆角、4dp/9dp 内边距。

非目标：

- 不改快速/思考对模型请求参数的含义（`OpenAiCompatibleClient` 不动）。
- 不给在途请求换参数：快速/思考在发起请求时读取，点击只影响下一次请求。
- 不改其它 header 按钮的拖拽行为（它们仍在 64dp 拖动区内，行为保持现状）。

## 3. 方案

### 3.1 写回设置的通道

| 方案 | 取舍 |
|---|---|
| A. `MainActivity` 通过 `setActions` 注入回调 | 否决。浮窗比 Activity 活得长，`onDestroy` 会 `setActions({}, {}, {})`，按钮会失效 |
| B. 给 `SettingsSource` 加 `setQuickMode` | 否决。它是给只读消费方的窄接口，`core:session`、`core:overlay`、app 的三个 fake 都要凭空多一个写桩 |
| C. 新增窄写接口 `SettingsWriter`，`SettingsStore` 实现，DI 绑定 | **采用**。写方只依赖一个方法；fake 只需两行 |

```kotlin
// core/data/src/main/java/com/jacob/answerassistant/data/settings/SettingsWriter.kt
interface SettingsWriter {
    suspend fun setQuickMode(enabled: Boolean)
}
```

`SettingsStore` 已有一个签名完全相同的 `setQuickMode`，直接 `: SettingsWriter`；
`DataModule` 里 `provideSettingsWriter(settingsStore: SettingsStore): SettingsWriter = settingsStore`
（与 `provideSettingsSource` 同一模式）。

### 3.2 点击 → 落盘

`OverlayController` 注入 `SettingsWriter`，新增：

```kotlin
private fun toggleQuickMode() {
    val next = !quickMode
    quickMode = next          // 乐观更新：标签立刻翻，不等 DataStore 往返
    renderPanel()
    scope.launch { settingsWriter.setQuickMode(next) }
}
```

设置流随后发回同一个值，observer 写回同值再 `renderPanel()`，不产生视觉跳动。
落盘失败（DataStore 写异常）时界面已翻、设置页未翻；下一次设置流发射会纠正回真实值，
这是可接受的取舍 —— 与设置页开关本身的行为一致。

### 3.3 不误触发拖动

`OverlayDragInterceptor` 在 `dispatchTouchEvent` 里**先于** Compose 子节点收到 DOWN，
它无法知道谁最终消费了这一下。两条路：

| 方案 | 取舍 |
|---|---|
| A. 在拦截器里做 View 层按钮命中测试 | 否决。Compose 按钮没有 View 实例，只能按坐标猜 |
| B. 组合上报标签的实际 bounds，`canStart` 排除该矩形 | **采用**。与现有 `onComposerTopChanged` 同一模式，坐标同源（窗口内 content 像素） |

`AnswerPanelContent` 新增 `onModeChipBoundsChanged: (Rect?) -> Unit`，在标签的
`onGloballyPositioned` 里上报 `boundsInWindow()`；标签不在组合中时上报 null。
`AnswerPanelWindow` 保存该矩形，`canStart` 改为：

```kotlin
canStart = { x, y ->
    y <= context.dp(HEADER_DRAG_HEIGHT_DP) && modeChipBounds?.contains(Offset(x, y)) != true
}
```

`canStart` 为 false 时拦截器不追踪，`OverlayComposeView` 也不会认领 DOWN，
事件正常落到 Compose，标签拿到完整点击。拖动仍可从 header 其余区域开始。

### 3.4 标签本身

`PanelHeader` 的标签从 `Text` 换成可切换的 Box，样式照抄原型：

- 字色 `colors.accent`，底色 `colors.accentSoft`，`RoundedCornerShape(9.dp)`，
  内边距 `horizontal = 9.dp, vertical = 4.dp`，字号 12.5sp、字重 600。
- `Modifier.toggleable(value = !quickMode, role = Role.Button, onValueChange = { onToggleQuickMode() })`
  —— 与原型的 `aria-pressed = !quickMode` 对应。
- 按压态：`animateFloatAsState(if (pressed) 0.94f else 1f, tween(PRESS_MS))`，
  只作用于 `graphicsLayer`。`PRESS_MS = 120` 复用文件内既有常量。
- 保留 `testTag("panel_mode")`；文字仍是 `panel_mode_quick` / `panel_mode_thinking`。

### 3.5 设置页副标题

新增字符串：

```xml
<string name="settings_quick_mode_desc_thinking">展示完整思考过程，适合复杂题目</string>
```

`QuickModeRow` 的 `subtitle` 改为 `if (enabled) settings_quick_mode_desc else settings_quick_mode_desc_thinking`。
行标题保持「快速模式」不变（原型的 `row-title` 也不随状态变）。

### 3.6 原型

`design/ui-prototype.html` 已经是目标形态，本次**不改**。

## 4. 文件清单

| 文件 | 改动 |
|---|---|
| `core/data/.../settings/SettingsWriter.kt` | 新增接口 |
| `core/data/.../settings/SettingsStore.kt` | `: SettingsWriter` |
| `core/data/.../di/DataModule.kt` | 绑定 `SettingsWriter` |
| `core/overlay/.../OverlayController.kt` | 注入 writer，`toggleQuickMode()`，回调接线 |
| `core/overlay/.../AnswerPanelWindow.kt` | `Callbacks.onToggleQuickMode`、`modeChipBounds`、`canStart` 排除、测试访问器 |
| `core/overlay/.../ui/AnswerPanelContent.kt` | `onToggleQuickMode`、`onModeChipBoundsChanged`、标签按钮化 |
| `app/.../res/values/strings.xml` | `settings_quick_mode_desc_thinking` |
| `app/.../ui/settings/SettingsAppearanceSection.kt` | 副标题随开关变化 |
| `docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md` | §10.3 补一行 |

## 5. 验证要求

- JVM 单测（`./gradlew.bat test`）：
  - 点击标签回调恰好触发一次；
  - `OverlayController` 点击后本地 `quickMode` 翻转且 writer 收到相反值；
  - 设置流发来新值时标签状态跟随（已有测试覆盖设置 → 浮窗）。
- Robolectric：
  - 标签的 toggleable 状态与 `quickMode` 一致；
  - 设置页副标题在两种状态下分别是两句文案。
- 真机（`installDebug` + `OverlayWindowDeviceTest`）：
  - 点标签：回调触发、窗口位置不变、窗口未进入拖动；
  - 从标签上滑动：窗口位置不变、不触发点击；
  - 从 header 空白处滑动：窗口仍可拖动（回归）。
- 截图核对：标签有 accent-soft 底、圆角、按下时缩小；设置页拨开关后浮窗标签文字变化。

## 6. 回退

删除 `SettingsWriter` 与其注入、移除 `Callbacks.onToggleQuickMode` 与
`onModeChipBoundsChanged`、标签恢复为纯 `Text`、副标题恢复单句。
无数据迁移、无持久化格式变化。
