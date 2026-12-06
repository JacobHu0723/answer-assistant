# 答案浮窗「跟随」圆按钮 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把浮窗右下角的「跟随」文字胶囊换成原型 `.follow-pill` 的 40dp 不透明圆按钮：向下箭头、内容区底部居中、浮在文字上、描边 + 投影。

**Architecture:** 控件从 `AnswerWebView` 内联块抽成同包的 `internal fun FollowButton(...)`，由 `AnswerWebView` 继续持有 `following` 状态与 bridge 回调。显隐/位移/按压全部经 `graphicsLayer`。`:core:render` 新增 `:core:designsystem` 依赖以使用 `LocalAppColors`、`AnswerIcons`、`Tokens`、`rememberReducedMotion`。

**Tech Stack:** Jetpack Compose（BOM 管理）、Material3、Robolectric 4.14.1 + `compose-ui-test-junit4`（JVM 测试）。

**Spec:** `docs/superpowers/specs/2026-12-06-answer-panel-follow-button-design.md`

## Global Constraints

- 注释英文，UI 文案中文，提交信息英文（Conventional Commits，首行 ≤ 72 字符，祈使句，不加句号）。
- 动效只动 `graphicsLayer`，≤300ms，进出 `Tokens.EaseOut`，尊重系统「移除动画」。
- 禁止 emoji 当图标；图标用 `AnswerIcons`（原型线性图标）。
- TDD：先写失败测试，亲眼看它失败，再写最小实现。
- 收尾必须 `./gradlew.bat test` 全量绿。
- 真机验证是验收的一部分：`installDebug` 后截图 + 像素测量。
- 测试位置：Robolectric Compose 测试放 `src/testDebug`。
- 删除文件一律移到回收站；不得 `adb disconnect` / `adb kill-server`。
- 设备：`C:\AndroidSDK\platform-tools\adb.exe`，`100.124.39.59:5555`，23013RK75C 1440×3200 @560dpi。

## Review Focus

- **减少动画开启**（系统动画缩放 = 0）：按钮仍能出现/消失，且不做缩放；若进度状态被 `snap()` 卡住，按钮会永久不可见。
- **快速上滑再滑回底部**：按钮不能卡在可见态，也不能在应显示时消失。
- **深色主题**：`cardSolid` 深底 + `line` 描边在浮窗 `opaqueFill` 上仍可辨，`accent` 箭头可读。
- **超长答案**：按钮仍水平居中、距内容区底 16dp，不被 WebView 或父级裁切。
- **触摸边界**：40dp 圆之外的手势仍交给 WebView 滚动；点按钮只触发一次 `scrollToBottom`。

---

### Task 1: `FollowButton` 组件与 `:core:render` 测试设施

**Files:**
- Modify: `core/render/build.gradle.kts`
- Create: `core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt`
- Test: `core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt`

**Interfaces:**
- Consumes: `com.jacob.answerassistant.designsystem.theme.LocalAppColors`（`cardSolid`/`line`/`accent`/`shadow`）、`Tokens.EaseOut`、`rememberReducedMotion()`、`com.jacob.answerassistant.designsystem.icon.AnswerIcons.ChevronDown`。
- Produces: `internal const val FOLLOW_BUTTON_TAG = "answer_follow"`（保持现有值）；`@Composable internal fun FollowButton(visible: Boolean, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier)`。

- [ ] **Step 1: 加测试依赖与 designsystem 依赖**

在 `core/render/build.gradle.kts` 的 `dependencies` 里，`implementation(libs.activity.compose)` 之后加：

```kotlin
    implementation(project(":core:designsystem"))
```

在 `android { }` 内、`buildFeatures` 之后加：

```kotlin
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
```

在 `testImplementation(libs.truth)` 之后加：

```kotlin
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
```

（`debugImplementation(libs.compose.ui.test.manifest)` 已存在，`createComposeRule()` 靠它拿到 `ComponentActivity`。）

- [ ] **Step 2: 写失败测试**

创建 `core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt`：

```kotlin
package com.jacob.answerassistant.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The prototype's `.follow-pill`: a 40dp opaque circle centred at the bottom of the answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
class FollowButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setFollowButton(visible: Boolean) {
        compose.setContent {
            AnswerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    FollowButton(
                        visible = visible,
                        contentDescription = FOLLOW_LABEL,
                        onClick = {},
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun the_button_appears_only_while_the_reader_is_scrolled_up() {
        var visible by mutableStateOf(false)
        compose.setContent {
            AnswerTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    FollowButton(
                        visible = visible,
                        contentDescription = FOLLOW_LABEL,
                        onClick = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).assertDoesNotExist()

        visible = true
        compose.waitForIdle()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).assertExists()

        visible = false
        compose.waitForIdle()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun the_button_is_a_forty_dp_circle_centred_sixteen_dp_above_the_bottom() {
        setFollowButton(visible = true)

        val button = compose.onNodeWithTag(FOLLOW_BUTTON_TAG)
        button.assertWidthIsEqualTo(40.dp)
        button.assertHeightIsEqualTo(40.dp)

        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val bounds = button.getUnclippedBoundsInRoot()
        val rootCenterX = ((root.left + root.right) / 2f).value
        val buttonCenterX = ((bounds.left + bounds.right) / 2f).value
        assertEquals(
            "the pill must sit on the content area's vertical centre line",
            rootCenterX,
            buttonCenterX,
            0.5f,
        )
        assertEquals(
            "the pill must keep a 16dp gap above the composer",
            16f,
            root.bottom.value - bounds.bottom.value,
            0.5f,
        )
    }

    @Test
    fun every_tap_asks_the_host_to_resume_following() {
        var taps = 0
        compose.setContent {
            AnswerTheme {
                FollowButton(
                    visible = true,
                    contentDescription = FOLLOW_LABEL,
                    onClick = { taps++ },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).performClick()
        compose.onNodeWithTag(FOLLOW_BUTTON_TAG).performClick()

        assertEquals("each tap must resume following once", 2, taps)
    }

    @Test
    fun the_button_names_the_action_for_a_screen_reader() {
        setFollowButton(visible = true)

        compose.onNodeWithTag(FOLLOW_BUTTON_TAG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(FOLLOW_LABEL)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    private companion object {
        const val FOLLOW_LABEL = "滚动到底部并跟随"
    }
}
```

- [ ] **Step 3: 跑测试，确认它失败**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FollowButtonTest*"`
Expected: 编译失败，`Unresolved reference: FollowButton` / `FOLLOW_BUTTON_TAG`。

- [ ] **Step 4: 实现 `FollowButton`**

创建 `core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt`：

```kotlin
package com.jacob.answerassistant.render

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/** Test tag for the explicit follow control. */
const val FOLLOW_BUTTON_TAG = "answer_follow"

/**
 * The prototype's `.follow-pill`: a 40dp opaque circle with a down chevron, centred at the bottom
 * of the answer and floating over the text. Shown only while the reader has scrolled away from
 * the newest line.
 *
 * [visible] drives opacity and a 6dp lift, both through `graphicsLayer` so showing the control
 * never triggers layout. The node stays composed until the exit animation finishes.
 */
@Composable
internal fun FollowButton(
    visible: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val reducedMotion = rememberReducedMotion()
    val liftPx = with(LocalDensity.current) { LIFT_DP.roundToPx() }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(FADE_MS, easing = Tokens.EaseOut),
        label = "followButtonProgress",
    )
    // Keep the node composed until the exit animation reaches 0, then drop it entirely.
    if (!visible && progress == 0f) return

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) PRESSED_SCALE else 1f,
        animationSpec = if (reducedMotion) snap() else tween(PRESS_MS),
        label = "followButtonPressScale",
    )

    Box(
        modifier = modifier
            .size(BUTTON_SIZE)
            .graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * liftPx
                scaleX = pressScale
                scaleY = pressScale
            }
            .shadow(
                elevation = SHADOW_ELEVATION,
                shape = CircleShape,
                clip = false,
                ambientColor = colors.shadow,
                spotColor = colors.shadow,
            )
            .clip(CircleShape)
            .background(colors.cardSolid)
            .border(width = 1.dp, color = colors.line, shape = CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(FOLLOW_BUTTON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = AnswerIcons.ChevronDown,
            contentDescription = contentDescription,
            tint = colors.accent,
            modifier = Modifier.size(ICON_SIZE),
        )
    }
}

private const val FADE_MS = 160
private const val PRESS_MS = 120
private const val PRESSED_SCALE = 0.92f
private val BUTTON_SIZE = 40.dp
private val ICON_SIZE = 18.dp
private val SHADOW_ELEVATION = 8.dp
private val LIFT_DP = 6.dp
```

（`LIFT_DP` 是原型 `.follow-pill` 从 `translateY(6px)` 到 `translateY(0)` 的位移。）

- [ ] **Step 5: 跑测试，确认通过**

Run: `./gradlew.bat :core:render:testDebugUnitTest --tests "*FollowButtonTest*"`
Expected: `BUILD SUCCESSFUL`，4 个测试全过。

- [ ] **Step 6: 提交**

```bash
git add core/render/build.gradle.kts core/render/src/main/java/com/jacob/answerassistant/render/FollowButton.kt core/render/src/testDebug/java/com/jacob/answerassistant/render/FollowButtonTest.kt
git commit -m "feat: add the round follow button component"
```

正文列出：新增 40dp 不透明圆按钮（cardSolid 填充、line 描边、shadow 投影、accent 箭头）；显隐与按压走 graphicsLayer；`core:render` 引入 designsystem 与 Robolectric 测试设施。

---

### Task 2: 接入 `AnswerWebView`，替换旧胶囊

**Files:**
- Modify: `core/render/src/main/java/com/jacob/answerassistant/render/AnswerWebView.kt:192-237`
- Modify: `core/render/src/main/res/values/strings.xml`
- Modify: `docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md:234`

**Interfaces:**
- Consumes: Task 1 的 `FollowButton(visible, contentDescription, onClick, modifier)` 与 `FOLLOW_BUTTON_TAG`。
- Produces: 无新 API；`AnswerWebView` 的公开签名不变（`followOutput`、`followLabel` 保留）。

- [ ] **Step 1: 用 `FollowButton` 替换旧胶囊**

`AnswerWebView.kt` 里删除整个 `AnimatedVisibility { Surface { Row { ... } } }` 块（192–229 行），原位替换为：

```kotlin
        FollowButton(
            visible = followOutput && !following,
            contentDescription = resolvedFollowLabel,
            onClick = {
                holder.bridge?.scrollToBottom()
                // The page reports the real state after the programmatic scroll; setting it
                // here avoids a frame of the button still being visible.
                following = true
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        )
```

删除 `AnswerWebView.kt` 末尾的 `/** Test tag for the explicit follow control. */ const val FOLLOW_BUTTON_TAG = "answer_follow"`（已移到 `FollowButton.kt`），以及 `FADE_IN_MS` / `FADE_OUT_MS` 两个常量。

- [ ] **Step 2: 清理不再使用的 import**

删掉：`androidx.compose.animation.AnimatedVisibility`、`androidx.compose.animation.core.tween`、`androidx.compose.animation.fadeIn`、`androidx.compose.animation.fadeOut`、`androidx.compose.foundation.layout.Row`、`androidx.compose.foundation.layout.size`、`androidx.compose.foundation.shape.RoundedCornerShape`、`androidx.compose.material.icons.Icons`、`androidx.compose.material.icons.filled.KeyboardArrowDown`、`androidx.compose.material3.Icon`、`androidx.compose.material3.MaterialTheme`、`androidx.compose.material3.Surface`、`androidx.compose.material3.Text`。

保留 `androidx.compose.foundation.layout.padding`、`androidx.compose.ui.unit.dp`、`androidx.compose.ui.res.stringResource`（`resolvedFollowLabel` 仍在用）。

- [ ] **Step 3: 更新无障碍文案**

`core/render/src/main/res/values/strings.xml`：

```xml
<string name="render_follow">滚动到底部并跟随</string>
```

- [ ] **Step 4: 同步规格文档**

`docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md` §8.2 最后一行改为：

```markdown
- 流式期间：内容自动跟随滚动到底部，用户手动上滑后停止跟随；内容区底部居中显示 40dp 圆形「跟随」按钮（不透明纯色 + 描边 + 投影，浮于文字之上），点击回到末尾并恢复跟随。
```

- [ ] **Step 5: 编译并跑全量测试**

Run: `./gradlew.bat :core:render:test :core:render:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`，Task 1 的 4 个测试与原有 render 测试全过。

Run: `./gradlew.bat test`
Expected: `BUILD SUCCESSFUL`，全模块 0 failures（基线为 968 个 JVM 测试，本次 +4）。

- [ ] **Step 6: 提交**

```bash
git add core/render/src/main/java/com/jacob/answerassistant/render/AnswerWebView.kt core/render/src/main/res/values/strings.xml docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md docs/superpowers/specs/2026-12-06-answer-panel-follow-button-design.md docs/superpowers/plans/2026-12-06-answer-panel-follow-button.md design/ui-prototype.html
git commit -m "feat: float the follow control as a round arrow over the answer"
```

正文列出：旧文字胶囊换成 40dp 圆按钮、位置改为内容区底部居中、无障碍文案改为动作描述、原型与规格同步。

---

### Task 3: 真机验收

**Files:** 无代码改动；截图放 `.tmp-screens/`（已 gitignore，不提交）。

- [ ] **Step 1: 装机**

```bash
./gradlew.bat :app:installDebug
```

Expected: `BUILD SUCCESSFUL`，设备上出现 `Installed on 1 device`。

- [ ] **Step 2: 打开浮窗并等答案流式输出**

```bash
MSYS2_ARG_CONV_EXCL='*' C:/AndroidSDK/platform-tools/adb.exe -s 100.124.39.59:5555 shell am start -n com.jacob.answerassistant/.MainActivity
```

按最新截图重新定位「识屏」按钮坐标（不要沿用旧坐标），点击后等答案出现。

- [ ] **Step 3: 上滑让按钮出现并截图**

在答案内容区上滑 → 截图 → 量像素：按钮直径应为 40dp × 560/160 = 140px；水平中心应等于内容区中心（误差 ≤ 2px）；底边距输入行顶边约 16dp + 面板内边距。

Expected: 圆按钮为不透明浅色底、可见描边、有投影，箭头为强调色，压在答案文字之上。

- [ ] **Step 4: 点按按钮**

点击按钮中心 → 截图。Expected: 内容回到末尾，按钮消失；答案没有被重复滚动或卡住。

- [ ] **Step 5: 深色模式复核**

切系统深色主题 → 重复 Step 3。Expected: 深色底 + 描边仍可辨，箭头可读。

- [ ] **Step 6: 「移除动画」复核**

```bash
MSYS2_ARG_CONV_EXCL='*' C:/AndroidSDK/platform-tools/adb.exe -s 100.124.39.59:5555 shell settings put global animator_duration_scale 0
```

重复 Step 3、Step 4，然后务必恢复：

```bash
MSYS2_ARG_CONV_EXCL='*' C:/AndroidSDK/platform-tools/adb.exe -s 100.124.39.59:5555 shell settings put global animator_duration_scale 1
```

Expected: 按钮立即出现/消失、不缩放；不会卡在不可见。

- [ ] **Step 7: 记录结果**

把截图文件名与像素测量值写进最终汇报；不提交截图。
