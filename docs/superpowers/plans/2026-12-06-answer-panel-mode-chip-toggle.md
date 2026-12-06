# 答案浮窗模式标签可点按切换 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把答案浮窗顶部的 `.overlay-mode` 标签变成可点按的快速/思考模式开关，与设置页开关和副标题双向同步，且按在标签上不会拖动浮窗。

**Architecture:** 新增窄写接口 `SettingsWriter`（`SettingsStore` 实现）让浮窗能写回设置；`OverlayController` 做乐观翻转后落盘；`AnswerPanelContent` 用 `toggleable` 渲染标签并上报其在窗口内的 bounds，`AnswerPanelWindow` 的 `canStart` 把该矩形排除出拖动起点。

**Tech Stack:** Kotlin、Jetpack Compose、Hilt、DataStore Preferences、Robolectric 4.14.1、androidTest + 真机。

**Spec:** `docs/superpowers/specs/2026-12-06-answer-panel-mode-chip-toggle-design.md`

## Global Constraints

- 注释英文，UI 文案中文，提交信息英文；回复中文。
- 动效只动 `graphicsLayer`，≤300ms，进出 ease-out，尊重系统「移除动画」。
- 禁止 emoji 当图标；禁止灰色小字承载操作说明；失败态必须有可执行按钮。
- 同一时刻只有一路作答；点击模式标签不得取消、重启或改变在途请求。
- 截图前隐藏全部悬浮层；截图、历史、API Key 只存本机。
- 测试位置：Robolectric Compose 测试放 `src/testDebug`，仪器测试放 `src/androidTest`。
- 收尾必须跑全量 `./gradlew.bat test`；UI 改动必须 `installDebug` 后真机截图核对。
- 禁止 `adb disconnect`、`adb kill-server`；adb 用 `C:\AndroidSDK\platform-tools\adb.exe`，设备 `100.124.39.59:5555`。
- 原型 `design/ui-prototype.html` 已是目标形态，本次不改原型。

## Review Focus

- **流式作答中点击标签**：不得取消或重启在途请求，只影响下一次请求。测试：Task 4 `tapping_the_mode_chip_never_touches_the_running_stream`。
- **按在标签上拖动**：不得移动窗口、不得误触发点击。测试：Task 4 设备测试 `dragging_from_the_mode_chip_neither_moves_nor_clicks`。
- **快速连点**：两次点击回到原状态，写入两次，不出现标签与设置页相反。测试：Task 4 `two_quick_taps_land_back_on_the_original_mode`。
- **标签点击仍收起输入焦点**：与其它 header 按钮一致，避免软键盘挡住答案。测试：Task 4 设备测试 `tapping_the_mode_chip_blurs_the_composer`。
- **设置页副标题与实际状态一致**：拨开关后副标题立即换成对应文案。测试：Task 2 `the_quick_mode_subtitle_matches_the_switch`。

---

### Task 1: `SettingsWriter` 窄写接口

**Files:**
- Create: `core/data/src/main/java/com/jacob/answerassistant/data/settings/SettingsWriter.kt`
- Modify: `core/data/src/main/java/com/jacob/answerassistant/data/settings/SettingsStore.kt`
- Modify: `core/data/src/main/java/com/jacob/answerassistant/data/di/DataModule.kt:71`
- Test: `core/data/src/test/java/com/jacob/answerassistant/data/SettingsStoreTest.kt`

**Interfaces:**
- Consumes: 现有 `SettingsStore.setQuickMode(enabled: Boolean)`（`suspend`）。
- Produces: `interface SettingsWriter { suspend fun setQuickMode(enabled: Boolean) }`；`SettingsStore` 实现它；Hilt 提供 `SettingsWriter`。

- [ ] **Step 1: 写失败测试**

在 `SettingsStoreTest` 末尾加（同时补 `import com.jacob.answerassistant.data.settings.SettingsWriter`）：

```kotlin
@Test
fun the_store_is_a_settings_writer_for_quick_mode() = runTest {
    val writer: SettingsWriter = store

    writer.setQuickMode(true)

    assertThat(store.settings.first().quickMode).isTrue()
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :core:data:testDebugUnitTest --tests '*SettingsStoreTest*'`
Expected: 编译失败，`Unresolved reference: SettingsWriter`。

- [ ] **Step 3: 实现接口与绑定**

`SettingsWriter.kt`：

```kotlin
package com.jacob.answerassistant.data.settings

/**
 * Write access to the app settings.
 *
 * The overlay needs to flip 快速模式 from the panel header. It depends on this narrow interface
 * instead of the concrete store so its fakes stay two lines long.
 */
interface SettingsWriter {

    /** Persists the 快速模式 setting. */
    suspend fun setQuickMode(enabled: Boolean)
}
```

`SettingsStore` 声明改为 `class SettingsStore(private val dataStore: DataStore<Preferences>) : SettingsSource, SettingsWriter`。

`DataModule` 在 `provideSettingsSource` 之后加：

```kotlin
@Provides
@Singleton
fun provideSettingsWriter(settingsStore: SettingsStore): SettingsWriter = settingsStore
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew.bat :core:data:testDebugUnitTest --tests '*SettingsStoreTest*'`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add core/data/src/main/java/com/jacob/answerassistant/data/settings/SettingsWriter.kt \
        core/data/src/main/java/com/jacob/answerassistant/data/settings/SettingsStore.kt \
        core/data/src/main/java/com/jacob/answerassistant/data/di/DataModule.kt \
        core/data/src/test/java/com/jacob/answerassistant/data/SettingsStoreTest.kt
git commit -m "feat: expose a narrow settings writer for quick mode"
```

---

### Task 2: 设置页副标题随开关变化

**Files:**
- Modify: `app/src/main/res/values/strings.xml:121`
- Modify: `app/src/main/java/com/jacob/answerassistant/ui/settings/SettingsAppearanceSection.kt:17-21`
- Test: `app/src/testDebug/java/com/jacob/answerassistant/ui/settings/SettingsQuickModeSubtitleTest.kt`（新建）

**Interfaces:**
- Consumes: `SettingsScreen(settings = AppSettings(quickMode = …))`。
- Produces: 无（纯 UI 文案）。

- [ ] **Step 1: 写失败测试**

```kotlin
package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The 快速模式 subtitle describes whichever mode the switch is in (prototype `#quickModeSub`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class SettingsQuickModeSubtitleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun the_quick_mode_subtitle_matches_the_switch() {
        var quick by mutableStateOf(true)
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(settings = AppSettings(quickMode = quick))
            }
        }
        composeRule.onNodeWithText("减少思考耗时，适合选择与填空")
            .performScrollTo()
            .assertIsDisplayed()

        quick = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText("展示完整思考过程，适合复杂题目")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("减少思考耗时，适合选择与填空").assertDoesNotExist()
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*SettingsQuickModeSubtitleTest*'`
Expected: FAIL，`AssertionError`：找不到「展示完整思考过程，适合复杂题目」。

- [ ] **Step 3: 加字符串并改副标题**

`strings.xml` 在 `settings_quick_mode_desc` 后加：

```xml
<string name="settings_quick_mode_desc_thinking">展示完整思考过程，适合复杂题目</string>
```

`QuickModeRow` 的 `subtitle` 改为：

```kotlin
subtitle = stringResource(
    if (enabled) R.string.settings_quick_mode_desc else R.string.settings_quick_mode_desc_thinking,
),
```

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew.bat :app:testDebugUnitTest --tests '*SettingsQuickModeSubtitleTest*'`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/res/values/strings.xml \
        app/src/main/java/com/jacob/answerassistant/ui/settings/SettingsAppearanceSection.kt \
        app/src/testDebug/java/com/jacob/answerassistant/ui/settings/SettingsQuickModeSubtitleTest.kt
git commit -m "feat: describe the active answer mode in the quick mode row"
```

---

### Task 3: 标签变成可切换按钮并上报 bounds

**Files:**
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContent.kt`（参数、`PanelHeader`、标签渲染）
- Test: `core/overlay/src/testDebug/java/com/jacob/answerassistant/overlay/ui/AnswerPanelModeChipTest.kt`（新建）

**Interfaces:**
- Consumes: 现有 `AnswerPanelContent(quickMode = …)`。
- Produces:
  - `AnswerPanelContent(..., onToggleQuickMode: () -> Unit = {}, onModeChipBoundsChanged: (androidx.compose.ui.geometry.Rect?) -> Unit = {})`
  - 标签 `testTag("panel_mode")`，`toggleable` 状态为 `!quickMode`，`role = Role.Button`。
  - bounds 为窗口内 content 像素；标签不在组合中时上报 `null`。

- [ ] **Step 1: 写失败测试**

新建 `AnswerPanelModeChipTest.kt`（SDK 35 独占 sandbox：overlay 的 testDebug 已有 34 与 33 两个 Compose 类，且 35 的 android-all 已在本地缓存，32 没有）：

```kotlin
package com.jacob.answerassistant.overlay.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The `.overlay-mode` chip is the 快速模式 switch (prototype `#overlayMode`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
class AnswerPanelModeChipTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setPanel(
        quickMode: Boolean,
        onToggle: () -> Unit = {},
        onBounds: (Rect?) -> Unit = {},
    ) {
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Idle,
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    quickMode = quickMode,
                    onToggleQuickMode = onToggle,
                    onModeChipBoundsChanged = onBounds,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun the_chip_is_a_button_that_reports_every_tap() {
        var taps = 0
        setPanel(quickMode = true, onToggle = { taps++ })

        compose.onNodeWithTag("panel_mode").performClick()
        compose.onNodeWithTag("panel_mode").performClick()

        assertEquals("each tap must ask for one toggle", 2, taps)
    }

    @Test
    fun the_chip_state_is_the_thinking_mode() {
        // aria-pressed is `!quickMode` in the prototype. One setContent per test, so the mode
        // flips through state instead of a second composition.
        var quick by mutableStateOf(true)
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Idle,
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    quickMode = quick,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("panel_mode").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off),
        )

        quick = false
        compose.waitForIdle()

        compose.onNodeWithTag("panel_mode").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On),
        )
        compose.onNodeWithText("思考模式").assertIsDisplayed()
    }

    @Test
    fun the_chip_reports_its_bounds_inside_the_header() {
        var bounds: Rect? = null
        setPanel(quickMode = true, onBounds = { bounds = it })

        val reported = bounds
        assertNotNull("the chip must report its bounds", reported)
        assertTrue("the chip must have a size", requireNotNull(reported).width > 0f)
        // The header drag band is 64dp; a chip outside it would let a press on it drag the panel.
        val density = ApplicationProvider
            .getApplicationContext<Context>()
            .resources.displayMetrics.density
        val headerPx = 64f * density
        assertTrue(
            "the chip top ${reported?.top} must sit inside the 64dp header",
            requireNotNull(reported).top < headerPx,
        )
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :core:overlay:testDebugUnitTest --tests '*AnswerPanelModeChipTest*'`
Expected: 编译失败，`No parameter with name 'onToggleQuickMode' found`。

- [ ] **Step 3: 实现标签**

`AnswerPanelContent` 参数（放在 `quickMode` 之后）：

```kotlin
quickMode: Boolean = true,
/** Asked to flip 快速模式; the controller owns the write-back and the optimistic state. */
onToggleQuickMode: () -> Unit = {},
/**
 * Reports the chip's rectangle in window content pixels, or null while it is not composed. The
 * window keeps a press on it out of the header drag band.
 */
onModeChipBoundsChanged: (Rect?) -> Unit = {},
```

`PanelHeader` 增加同名参数并在调用处传入。标签替换为：

```kotlin
val chipInteraction = remember { MutableInteractionSource() }
val chipPressed by chipInteraction.collectIsPressedAsState()
val chipScale by animateFloatAsState(
    targetValue = if (chipPressed) 0.94f else 1f,
    animationSpec = tween(durationMillis = PRESS_MS),
    label = "modeChipPressScale",
)
Box(
    modifier = Modifier
        .onGloballyPositioned { onModeChipBoundsChanged(it.boundsInWindow()) }
        .graphicsLayer {
            scaleX = chipScale
            scaleY = chipScale
        }
        .clip(RoundedCornerShape(9.dp))
        .background(colors.accentSoft)
        .toggleable(
            value = !quickMode,
            interactionSource = chipInteraction,
            indication = LocalIndication.current,
            role = Role.Button,
            onValueChange = { onToggleQuickMode() },
        )
        .padding(horizontal = 9.dp, vertical = 4.dp)
        .testTag("panel_mode"),
    contentAlignment = Alignment.Center,
) {
    Text(
        text = stringResource(
            if (quickMode) R.string.panel_mode_quick else R.string.panel_mode_thinking,
        ),
        color = colors.accent,
        fontSize = 12.5.sp,
        fontWeight = FontWeight(600),
        maxLines = 1,
    )
}
```

标签离开组合时清空 bounds：`PanelHeader` 内加

```kotlin
DisposableEffect(Unit) { onDispose { onModeChipBoundsChanged(null) } }
```

需要的 import：`androidx.compose.foundation.selection.toggleable`、`androidx.compose.ui.geometry.Rect`、`androidx.compose.ui.layout.boundsInWindow`、`androidx.compose.ui.layout.onGloballyPositioned`、`androidx.compose.ui.semantics.Role`、`androidx.compose.ui.text.font.FontWeight`、`androidx.compose.runtime.DisposableEffect`。

- [ ] **Step 4: 跑测试确认通过**

Run: `./gradlew.bat :core:overlay:testDebugUnitTest --tests '*AnswerPanelModeChipTest*'`
Expected: PASS（3 tests）。

- [ ] **Step 5: 提交**

```bash
git add core/overlay/src/main/java/com/jacob/answerassistant/overlay/ui/AnswerPanelContent.kt \
        core/overlay/src/testDebug/java/com/jacob/answerassistant/overlay/ui/AnswerPanelModeChipTest.kt
git commit -m "feat: make the panel mode chip a pressable toggle"
```

---

### Task 4: 控制器写回 + 窗口拖动排除

**Files:**
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/OverlayController.kt`（构造参数、`toggleQuickMode()`、`panelCallbacks()`、测试钩子）
- Modify: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt`（`Callbacks`、`modeChipBounds`、`canStart`、测试访问器）
- Test: `core/overlay/src/test/java/com/jacob/answerassistant/overlay/OverlaySettingsObserverTest.kt`
- Test: `core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt`

**Interfaces:**
- Consumes: `SettingsWriter.setQuickMode(Boolean)`（Task 1）；`AnswerPanelContent(onToggleQuickMode, onModeChipBoundsChanged)`（Task 3）。
- Produces:
  - `AnswerPanelWindow.Callbacks(onToggleQuickMode: () -> Unit = {})`
  - `AnswerPanelWindow.modeChipBoundsForTest: Rect?`
  - `OverlayController.toggleQuickModeForTest()`

- [ ] **Step 1: 写控制器失败测试**

`OverlaySettingsObserverTest`：`FakeSettingsSource` 旁加

```kotlin
private class RecordingWriter : SettingsWriter {
    val writes = mutableListOf<Boolean>()
    override suspend fun setQuickMode(enabled: Boolean) {
        writes += enabled
    }
}
```

`newController` 增加参数 `writer: RecordingWriter = RecordingWriter()` 并传给 `OverlayController(settingsWriter = writer)`。新增：

```kotlin
@Test
fun toggling_from_the_panel_flips_the_mode_and_writes_it() {
    val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = true))
    val writer = RecordingWriter()
    val scope = TestScope(StandardTestDispatcher())
    val controller = newController(settings, scope, writer)
    scope.advanceUntilIdle()
    shadowOf(Looper.getMainLooper()).idle()

    controller.toggleQuickModeForTest()
    scope.advanceUntilIdle()

    assertThat(controller.quickModeForTest).isFalse()
    assertThat(writer.writes).containsExactly(false)
}

@Test
fun two_quick_taps_land_back_on_the_original_mode() {
    val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = false))
    val writer = RecordingWriter()
    val scope = TestScope(StandardTestDispatcher())
    val controller = newController(settings, scope, writer)
    scope.advanceUntilIdle()
    shadowOf(Looper.getMainLooper()).idle()

    controller.toggleQuickModeForTest()
    controller.toggleQuickModeForTest()
    scope.advanceUntilIdle()

    assertThat(controller.quickModeForTest).isFalse()
    assertThat(writer.writes).containsExactly(true, false).inOrder()
}

@Test
fun tapping_the_mode_chip_never_touches_the_running_stream() {
    val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = true))
    val sessionManager = mockk<SessionManager>(relaxed = true)
    val scope = TestScope(StandardTestDispatcher())
    val controller = newController(settings, scope, RecordingWriter(), sessionManager)
    scope.advanceUntilIdle()
    shadowOf(Looper.getMainLooper()).idle()

    controller.toggleQuickModeForTest()
    scope.advanceUntilIdle()

    verify(exactly = 0) { sessionManager.stop() }
    verify(exactly = 0) { sessionManager.sendFollowUp(any(), any()) }
}
```

（`newController` 也要接受 `sessionManager: SessionManager = mockk(relaxed = true)`；需要 `io.mockk.verify`、`io.mockk.any`。）

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :core:overlay:testDebugUnitTest --tests '*OverlaySettingsObserverTest*'`
Expected: 编译失败，`No parameter with name 'settingsWriter' found` / `Unresolved reference: toggleQuickModeForTest`。

- [ ] **Step 3: 实现控制器**

构造参数加 `private val settingsWriter: SettingsWriter`（import `com.jacob.answerassistant.data.settings.SettingsWriter`）。加：

```kotlin
/**
 * The prototype's `toggleQuickMode()`: the panel chip and the settings switch are one control.
 * The local flag flips first so the chip answers the tap immediately; the settings stream then
 * echoes the same value back. Only the next request reads it, so a running stream is untouched.
 */
private fun toggleQuickMode() {
    val next = !quickMode
    quickMode = next
    renderPanel()
    scope.launch { settingsWriter.setQuickMode(next) }
}

@VisibleForTesting
internal fun toggleQuickModeForTest() = toggleQuickMode()
```

`panelCallbacks()` 加 `onToggleQuickMode = { toggleQuickMode() },`。

- [ ] **Step 4: 跑控制器测试确认通过**

Run: `./gradlew.bat :core:overlay:testDebugUnitTest --tests '*OverlaySettingsObserverTest*'`
Expected: PASS（5 tests）。

- [ ] **Step 5: 写设备失败测试（拖动）**

`AnswerPanelWindow.Callbacks` 加 `val onToggleQuickMode: () -> Unit = {}`。`show()` 的内容调用加
`onToggleQuickMode = callbacks.onToggleQuickMode,` 与 `onModeChipBoundsChanged = { modeChipBounds = it },`。
同时加字段与测试访问器（本步只上报，**不**改 `canStart`）：

```kotlin
/** The mode chip rectangle in content pixels, reported by the composition (null = absent). */
@Volatile
private var modeChipBounds: Rect? = null
```

```kotlin
/** The mode chip rectangle in content pixels, as the composition last reported it. */
@VisibleForTesting
internal val modeChipBoundsForTest: Rect?
    get() = modeChipBounds
```

import `androidx.compose.ui.geometry.Rect`。

`OverlayWindowDeviceTest` 加：

```kotlin
@Test
fun tapping_the_mode_chip_toggles_without_moving_the_panel() {
    var toggles = 0
    val window = AnswerPanelWindow(
        context,
        AnswerPanelWindow.Callbacks(onToggleQuickMode = { toggles++ }),
    )
    panel = window
    onMain { window.show(PanelUiState(quickMode = true)) }
    awaitLaidOut(window)
    settle()

    val chip = requireNotNull(window.modeChipBoundsForTest) { "the chip must be measured" }
    val x = window.contentX + chip.center.x
    val y = window.contentY + chip.center.y
    val startX = window.windowX
    tap(x, y)
    settle()

    assertEquals("one tap must toggle once", 1, toggles)
    assertEquals("a tap on the chip must not move the panel", startX, window.windowX)
}

@Test
fun dragging_from_the_mode_chip_neither_moves_nor_clicks() {
    var toggles = 0
    val window = AnswerPanelWindow(
        context,
        AnswerPanelWindow.Callbacks(onToggleQuickMode = { toggles++ }),
    )
    panel = window
    onMain { window.show(PanelUiState(quickMode = true)) }
    awaitLaidOut(window)
    settle()

    val chip = requireNotNull(window.modeChipBoundsForTest) { "the chip must be measured" }
    val x = window.contentX + chip.center.x
    val y = window.contentY + chip.center.y
    val startX = window.windowX
    swipe(x, y, x + context.dp(160f), y)
    settle()

    assertEquals("a press starting on the chip is a tap, never a drag", startX, window.windowX)
    assertEquals("a moved press must not click the chip", 0, toggles)
}

@Test
fun tapping_the_mode_chip_blurs_the_composer() {
    val window = AnswerPanelWindow(context, AnswerPanelWindow.Callbacks())
    panel = window
    onMain { window.show(PanelUiState()) }
    awaitLaidOut(window)
    settle()

    val inputX = window.contentX + window.windowWidth / 2f
    val inputY = (window.contentY + window.windowHeight - context.dp(40f)).toFloat()
    tap(inputX, inputY)
    settle(1200)
    assertTrue(window.isComposerFocused)

    val chip = requireNotNull(window.modeChipBoundsForTest) { "the chip must be measured" }
    tap(window.contentX + chip.center.x, window.contentY + chip.center.y)
    settle()

    assertFalse("the chip is a header button; it must release the composer", window.isComposerFocused)
}
```

- [ ] **Step 6: 跑设备测试确认拖动用例失败**

```powershell
./gradlew.bat :core:overlay:assembleDebugAndroidTest
& C:\AndroidSDK\platform-tools\adb.exe -s 100.124.39.59:5555 push core\overlay\build\outputs\apk\androidTest\debug\overlay-debug-androidTest.apk /data/local/tmp/overlay-test.apk
& C:\AndroidSDK\platform-tools\adb.exe -s 100.124.39.59:5555 shell pm install -r -t /data/local/tmp/overlay-test.apk
& C:\AndroidSDK\platform-tools\adb.exe -s 100.124.39.59:5555 shell appops set com.jacob.answerassistant.overlay.test SYSTEM_ALERT_WINDOW allow
& C:\AndroidSDK\platform-tools\adb.exe -s 100.124.39.59:5555 shell am instrument -w -e class 'com.jacob.answerassistant.overlay.OverlayWindowDeviceTest#dragging_from_the_mode_chip_neither_moves_nor_clicks' com.jacob.answerassistant.overlay.test/androidx.test.runner.AndroidJUnitRunner
```

Expected: FAIL，`a press starting on the chip is a tap, never a drag` 断言失败（窗口被拖走）。

- [ ] **Step 7: 实现拖动排除**

字段与 `onModeChipBoundsChanged` 接线已在 Step 5 落地，本步只改 `canStart`：

```kotlin
canStart = { x, y ->
    y <= context.dp(HEADER_DRAG_HEIGHT_DP) &&
        modeChipBounds?.contains(Offset(x, y)) != true
},
```

（`Offset` 已 import；`Rect` 在 Step 5 已 import。）

- [ ] **Step 8: 跑三条设备测试确认通过**

重复 Step 6 的命令，`-e class` 换成 `com.jacob.answerassistant.overlay.OverlayWindowDeviceTest#tapping_the_mode_chip_toggles_without_moving_the_panel,com.jacob.answerassistant.overlay.OverlayWindowDeviceTest#dragging_from_the_mode_chip_neither_moves_nor_clicks,com.jacob.answerassistant.overlay.OverlayWindowDeviceTest#tapping_the_mode_chip_blurs_the_composer`
Expected: `OK (3 tests)`。

- [ ] **Step 9: 跑整个设备测试类确认无回归**

Run: 同上，`-e class com.jacob.answerassistant.overlay.OverlayWindowDeviceTest`
Expected: `OK`，且总数比改动前多 3。

- [ ] **Step 10: 提交**

```bash
git add core/overlay/src/main/java/com/jacob/answerassistant/overlay/OverlayController.kt \
        core/overlay/src/main/java/com/jacob/answerassistant/overlay/AnswerPanelWindow.kt \
        core/overlay/src/test/java/com/jacob/answerassistant/overlay/OverlaySettingsObserverTest.kt \
        core/overlay/src/androidTest/java/com/jacob/answerassistant/overlay/OverlayWindowDeviceTest.kt
git commit -m "feat: toggle quick mode from the panel and keep the chip out of drags"
```

---

### Task 5: 规格同步、全量测试、真机核对

**Files:**
- Modify: `docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md:272-278`（§10.3）
- Modify: `docs/superpowers/specs/2026-12-06-answer-panel-mode-chip-toggle-design.md`（状态改「已批准，已实现」）

**Interfaces:**
- Consumes: 前四个任务的全部产物。
- Produces: 无。

- [ ] **Step 1: 规格补一行**

§10.3 末尾（「思考耗时超过 8s」条目之后）加：

```markdown
- 浮窗顶部的模式标签是快速/思考模式的开关：点击即切换并写回设置；设置页开关与副标题反向联动。点击只影响下一次请求，不改变在途流。
```

- [ ] **Step 2: 跑全量 JVM 测试**

Run: `./gradlew.bat test`
Expected: `BUILD SUCCESSFUL`，0 failures。把结果记进最终汇报。

- [ ] **Step 3: 装机并真机核对**

```powershell
./gradlew.bat :app:installDebug
& C:\AndroidSDK\platform-tools\adb.exe -s 100.124.39.59:5555 shell am start -n com.jacob.answerassistant/.MainActivity
```

在真机上：开识屏 → 浮窗顶部标签应带 accent-soft 底和圆角；点它，文字在「快速模式 / 思考模式」间切换；进设置页，开关与副标题与浮窗一致；回浮窗再点一次，设置页同步。按在标签上横向拖动，浮窗不动。截图（隐藏其它悬浮层后）核对颜色与圆角，并用像素测量标签左边缘与高度。

- [ ] **Step 4: 提交文档**

```bash
git add docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md \
        docs/superpowers/specs/2026-12-06-answer-panel-mode-chip-toggle-design.md
git commit -m "docs: record the panel mode chip as the quick mode switch"
```
