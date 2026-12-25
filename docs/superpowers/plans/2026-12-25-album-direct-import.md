# 首页相册直连解答 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 首页「从相册导入」直接打开系统照片选择器，选图后立即解码并进入作答详情页，删除独立的相册导入页。

**Architecture:** 删除 `album` 路由与 `AlbumImportScreen`；`AlbumImportViewModel` 改为无预览的导入状态机（选图即解码、提交、发布 `createdSessionId`，失败映射为带操作枚举的 `AlbumImportError`）；`AppNavHost` 顶层持有 VM 与 `PickVisualMedia` launcher，状态驱动导航；首页复用 `ErrorRow` 显示相册错误与「重新选择 / 重试 / 去设置」操作。

**Tech Stack:** Kotlin、Jetpack Compose、Navigation Compose、Hilt、Activity Result `PickVisualMedia`、Robolectric Compose 测试。

**Spec:** `docs/superpowers/specs/2026-12-25-album-direct-import-design.md`

## Global Constraints

- 注释英文，UI 文案中文，提交信息英文 Conventional Commits。
- TDD：先写失败测试、亲眼看它失败，再写最小实现。
- 收尾跑全量 `./gradlew.bat test`，不能只跑自己那个测试类。
- 测试位置：JVM 单测放 `src/test`；Robolectric Compose 测试放 `src/testDebug`；仪器测试放 `src/androidTest`。
- 真机验证是验收的一部分：`./gradlew.bat :app:installDebug` 后截图核对。设备远程 adb `100.124.39.59:5555`，adb 二进制 `C:\AndroidSDK\platform-tools\adb.exe`。**禁止** `adb disconnect`、`adb kill-server`。
- 禁止提交 keystore、API Key、`local.properties`、`build/`、`.tmp-screens/`、设备截图与 UI dump。
- 删除文件一律移回收站（`.claude/rules/delete.md`：`Microsoft.VisualBasic.FileIO.FileSystem.DeleteFile(..., 'OnlyErrorDialogs', 'SendToRecycleBin')`）。
- 当前分支已有未提交改动：**不自动 `git commit`**，除非用户明确要求；不要动与本次无关的文件。
- 不改 `AlbumImageDecoder`、`SessionManager`、`design/ui-prototype.html`（原型没有相册页）。

## Review Focus

1. 导入处理中再次选图或连点 → 单飞：只解码一次、只起一路作答（Task 1 `picking_again_while_importing_is_ignored`、Task 2 `importing_labels_the_album_button_and_disables_both_actions`）。
2. 提交失败后「重试」用上次选的图重新提交，不重新打开选择器；解码失败/图片过大不给原地重试而是「重新选择」（Task 1 `retry_resubmits_the_last_image_after_a_submit_failure`、`retry_is_ignored_when_the_error_offers_reselect_instead`、Task 2 操作回调测试）。
3. 缺 API Key → 首页行内 `MissingConfig` + 「去设置」，不创建会话（Task 1 `missing_key_maps_to_configuration_error_and_does_not_publish_a_session`、Task 2 `configuration_error_offers_settings`）。
4. 导入完成时用户切到别的 tab → 仍能导航：`createdSessionId` 是状态而非一次性事件，直到 `onSessionNavigationHandled()` 才清（Task 1 `success_publishes_the_created_session_until_acknowledged`）。
5. 取消系统选择器（uri 为 null）→ 留在首页，无 loading/错误残留（`AppNavHost` 回调 `uri?.let(...)` 忽略 null；Task 3 真机取消选择器核对）。

---

### Task 1: `AlbumImportViewModel` 无预览状态机 + `AppNavHost` 直连 picker

**Files:**
- Modify: `app/src/main/java/com/jacob/answerassistant/ui/launch/AlbumImportViewModel.kt`
- Modify: `app/src/main/java/com/jacob/answerassistant/nav/AppNavHost.kt`
- Test: `app/src/test/java/com/jacob/answerassistant/ui/launch/AlbumImportViewModelTest.kt`（整体重写）

**Interfaces:**
- Consumes: `AlbumImageDecoder.decode(uri, maxLongSide)`、`SessionManager.startCapture(bitmap, source)`、`SessionManager.currentSessionId`、`SessionManager.state`
- Produces:
  - `enum class AlbumImportAction { Repick, RetrySubmit, OpenSettings }`
  - `enum class AlbumImportError(@StringRes val messageRes: Int, @StringRes val actionLabelRes: Int, val action: AlbumImportAction)`，成员 `Decode`、`TooLarge`、`MissingConfig`、`SubmitFailed`
  - `AlbumImportViewModel.isImporting: StateFlow<Boolean>`、`error: StateFlow<AlbumImportError?>`、`createdSessionId: StateFlow<String?>`
  - `fun clearError()`、`fun onImagePicked(uri: Uri)`、`fun retry()`、`fun onSessionNavigationHandled()`
  - `AppRoutes.ALBUM` 删除；`AppNavHost` 顶层取 `AlbumImportViewModel` 并注册 `PickVisualMedia` launcher（`uri?.let(albumViewModel::onImagePicked)`）。

- [ ] **Step 1: 重写失败测试**

```kotlin
package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.image.AlbumImageDecoder
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavior of the album import ViewModel: picking an image decodes it once and starts an `album`
 * capture immediately; success publishes the created session id until acknowledged; decode,
 * config and submit failures map to an inline error with an executable action and never navigate.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlbumImportViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    class MainDispatcherRule(
        private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
    ) : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(dispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    /** Decoder fake: returns [bitmap], optionally gated to keep an import in flight. */
    private class FakeDecoder : AlbumImageDecoder {
        var bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        var failure: Throwable? = null
        var gate: CompletableDeferred<Unit>? = null
        var decodeCalls = 0
        var lastUri: Uri? = null
        var lastMaxLongSide: Int? = null

        override suspend fun decode(uri: Uri, maxLongSide: Int): Bitmap? {
            decodeCalls++
            lastUri = uri
            lastMaxLongSide = maxLongSide
            gate?.await()
            failure?.let { throw it }
            return bitmap
        }
    }

    private val sessionManager = mockk<SessionManager>(relaxed = true)
    private val decoder = FakeDecoder()
    private val currentSessionId = MutableStateFlow<String?>(null)
    private val state = MutableStateFlow<SessionState>(SessionState.Idle)
    private val uri: Uri = Uri.parse("content://media/picker/0/1")
    private val secondUri: Uri = Uri.parse("content://media/picker/0/2")

    @Before
    fun setUp() {
        every { sessionManager.currentSessionId } returns currentSessionId
        every { sessionManager.state } returns state
        // Default: the manager creates a session and publishes it, like the real one does.
        every { sessionManager.startCapture(any(), any()) } answers {
            currentSessionId.value = CREATED_SESSION_ID
        }
    }

    private fun newViewModel(
        ioDispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
    ): AlbumImportViewModel = AlbumImportViewModel(
        sessionManager = sessionManager,
        decoder = decoder,
        ioDispatcher = ioDispatcher,
    )

    @Test
    fun picking_an_image_decodes_once_and_starts_album_capture() = runTest {
        val vm = newViewModel()

        vm.onImagePicked(uri)
        runCurrent()

        assertThat(decoder.decodeCalls).isEqualTo(1)
        assertThat(decoder.lastUri).isEqualTo(uri)
        assertThat(decoder.lastMaxLongSide).isEqualTo(MAX_LONG_SIDE)
        verify(exactly = 1) { sessionManager.startCapture(any(), eq(SOURCE_ALBUM)) }
    }

    @Test
    fun success_publishes_the_created_session_until_acknowledged() = runTest {
        val vm = newViewModel()

        vm.onImagePicked(uri)
        runCurrent()

        assertThat(vm.createdSessionId.value).isEqualTo(CREATED_SESSION_ID)
        assertThat(vm.isImporting.value).isFalse()
        assertThat(vm.error.value).isNull()

        vm.onSessionNavigationHandled()

        assertThat(vm.createdSessionId.value).isNull()
    }

    @Test
    fun decode_failure_maps_to_decode_error_without_creating_session() = runTest {
        decoder.bitmap = null
        val vm = newViewModel()

        vm.onImagePicked(uri)
        runCurrent()

        assertThat(vm.error.value).isEqualTo(AlbumImportError.Decode)
        assertThat(vm.error.value?.action).isEqualTo(AlbumImportAction.Repick)
        assertThat(vm.isImporting.value).isFalse()
        assertThat(vm.createdSessionId.value).isNull()
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }
    }

    @Test
    fun out_of_memory_maps_to_too_large_error_without_creating_session() = runTest {
        decoder.failure = OutOfMemoryError("bitmap too large")
        val vm = newViewModel()

        vm.onImagePicked(uri)
        runCurrent()

        assertThat(vm.error.value).isEqualTo(AlbumImportError.TooLarge)
        assertThat(vm.error.value?.action).isEqualTo(AlbumImportAction.Repick)
        assertThat(vm.isImporting.value).isFalse()
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }
    }

    @Test
    fun missing_key_maps_to_configuration_error_and_does_not_publish_a_session() = runTest {
        every { sessionManager.startCapture(any(), any()) } answers {
            state.value = SessionState.Error(
                sessionId = "",
                message = "missing key",
                kind = AiErrorKind.AUTH,
            )
        }
        val vm = newViewModel()

        vm.onImagePicked(uri)
        runCurrent()

        assertThat(vm.error.value).isEqualTo(AlbumImportError.MissingConfig)
        assertThat(vm.error.value?.action).isEqualTo(AlbumImportAction.OpenSettings)
        assertThat(vm.isImporting.value).isFalse()
        assertThat(vm.createdSessionId.value).isNull()
    }

    @Test
    fun session_failure_maps_to_submit_error_and_does_not_publish_a_session() = runTest {
        every { sessionManager.startCapture(any(), any()) } answers {
            state.value = SessionState.Error(
                sessionId = "s1",
                message = "failed",
                kind = AiErrorKind.UNKNOWN,
            )
        }
        val vm = newViewModel()

        vm.onImagePicked(uri)
        runCurrent()

        assertThat(vm.error.value).isEqualTo(AlbumImportError.SubmitFailed)
        assertThat(vm.error.value?.action).isEqualTo(AlbumImportAction.RetrySubmit)
        assertThat(vm.isImporting.value).isFalse()
        assertThat(vm.createdSessionId.value).isNull()
    }

    @Test
    fun picking_again_while_importing_is_ignored() = runTest {
        decoder.gate = CompletableDeferred()
        val vm = newViewModel()

        vm.onImagePicked(uri)
        vm.onImagePicked(secondUri)

        assertThat(decoder.decodeCalls).isEqualTo(1)
        assertThat(vm.isImporting.value).isTrue()
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }

        decoder.gate?.complete(Unit)
        runCurrent()

        assertThat(decoder.lastUri).isEqualTo(uri)
        verify(exactly = 1) { sessionManager.startCapture(any(), eq(SOURCE_ALBUM)) }
        assertThat(vm.isImporting.value).isFalse()
    }

    @Test
    fun retry_resubmits_the_last_image_after_a_submit_failure() = runTest {
        var attempts = 0
        every { sessionManager.startCapture(any(), any()) } answers {
            attempts++
            if (attempts == 1) {
                state.value = SessionState.Error("s1", "failed", AiErrorKind.UNKNOWN)
            } else {
                currentSessionId.value = CREATED_SESSION_ID
            }
        }
        val vm = newViewModel()
        vm.onImagePicked(uri)
        runCurrent()
        assertThat(vm.error.value).isEqualTo(AlbumImportError.SubmitFailed)

        vm.retry()
        runCurrent()

        assertThat(decoder.decodeCalls).isEqualTo(2)
        assertThat(decoder.lastUri).isEqualTo(uri)
        assertThat(vm.error.value).isNull()
        assertThat(vm.createdSessionId.value).isEqualTo(CREATED_SESSION_ID)
    }

    @Test
    fun retry_is_ignored_when_the_error_offers_reselect_instead() = runTest {
        decoder.bitmap = null
        val vm = newViewModel()
        vm.onImagePicked(uri)
        runCurrent()
        assertThat(vm.error.value).isEqualTo(AlbumImportError.Decode)

        vm.retry()
        runCurrent()

        assertThat(decoder.decodeCalls).isEqualTo(1)
        assertThat(vm.error.value).isEqualTo(AlbumImportError.Decode)
    }

    @Test
    fun clear_error_dismisses_a_previous_failure() = runTest {
        decoder.bitmap = null
        val vm = newViewModel()
        vm.onImagePicked(uri)
        runCurrent()
        assertThat(vm.error.value).isEqualTo(AlbumImportError.Decode)

        vm.clearError()

        assertThat(vm.error.value).isNull()
    }

    @Test
    fun picking_a_new_image_clears_the_previous_error() = runTest {
        decoder.bitmap = null
        val vm = newViewModel()
        vm.onImagePicked(uri)
        runCurrent()
        assertThat(vm.error.value).isEqualTo(AlbumImportError.Decode)

        decoder.bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        vm.onImagePicked(secondUri)
        runCurrent()

        assertThat(vm.error.value).isNull()
        assertThat(vm.createdSessionId.value).isEqualTo(CREATED_SESSION_ID)
    }

    private companion object {
        const val CREATED_SESSION_ID = "session-1"
        const val SOURCE_ALBUM = "album"
        const val MAX_LONG_SIDE = 4096
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "*AlbumImportViewModelTest*"`
Expected: 编译失败（未解析 `AlbumImportError`、`isImporting`、`createdSessionId` 等）。

- [ ] **Step 3: 实现 `AlbumImportViewModel`**

删除 `AlbumEvent` 与 `previewUri`；保留 `awaitSession()`、`Outcome`、`decodeOrReportError()`、`SUBMIT_TIMEOUT_MS`、`EVENTS_BUFFER`（不再需要就删掉）。新接口：

```kotlin
/** What the launch screen should do when the user taps an album error's action. */
enum class AlbumImportAction { Repick, RetrySubmit, OpenSettings }

/** Inline album-import failures; each carries the executable action the launch screen offers. */
enum class AlbumImportError(
    @StringRes val messageRes: Int,
    @StringRes val actionLabelRes: Int,
    val action: AlbumImportAction,
) {
    Decode(R.string.album_error_decode, R.string.album_action_repick, AlbumImportAction.Repick),
    TooLarge(R.string.album_error_oom, R.string.album_action_repick, AlbumImportAction.Repick),
    MissingConfig(
        R.string.album_error_config,
        R.string.album_action_open_settings,
        AlbumImportAction.OpenSettings,
    ),
    SubmitFailed(R.string.album_error_submit, R.string.launch_retry, AlbumImportAction.RetrySubmit),
}
```

ViewModel 成员与行为：

- `isImporting: StateFlow<Boolean>`（`_isImporting`）、`error: StateFlow<AlbumImportError?>`（`_error`）、`createdSessionId: StateFlow<String?>`（`_createdSessionId`）。
- `private var lastPickedUri: Uri? = null`。
- `clearError()`：`_error.value = null`。
- `onImagePicked(uri: Uri)`：`_isImporting.value` 为 true 时直接 return（单飞）；否则记录 `lastPickedUri`、清错误、置 `isImporting = true`，在 `viewModelScope.launch` 里：
  - `decodeOrReportError(uri) ?: return@launch`（null → `Decode`，`OutOfMemoryError` → `TooLarge`）
  - `sessionManager.startCapture(bitmap, SOURCE_ALBUM)`
  - `awaitSession()`：`Created` → `_createdSessionId.value = sessionId`；`Configuration` → `MissingConfig`；`Failed`/`null` → `SubmitFailed`
  - `finally` 置 `isImporting = false`。
- `retry()`：`_error.value != AlbumImportError.SubmitFailed` 时 return；否则 `lastPickedUri?.let(::onImagePicked)`。
- `onSessionNavigationHandled()`：`_createdSessionId.value = null`。

注意：`AlbumImportError` 引用了 `R.string.album_action_repick` 与
`R.string.album_action_open_settings`，所以本任务先在 `strings.xml` 加上这两条（`launch_importing`
留到 Task 2）：

```xml
<string name="album_action_repick">重新选择</string>
<string name="album_action_open_settings">去设置</string>
```

- [ ] **Step 4: 更新 `AppNavHost` 接线**

- `AppRoutes` 删除 `const val ALBUM = "album"`。
- 删除 `composable(AppRoutes.ALBUM)` 整块与不再使用的 import（`AlbumEvent`、`AlbumImportScreen`）。
- `AppNavHost` 函数体、`NavHost` 之前：

```kotlin
    val albumViewModel: AlbumImportViewModel = hiltViewModel()
    val createdSessionId by albumViewModel.createdSessionId.collectAsStateWithLifecycle()
    // R61: single-image picker, no crop. A cancelled pick leaves the launch screen unchanged.
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let(albumViewModel::onImagePicked) }
    val launchPicker = {
        albumViewModel.clearError()
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    // The import may finish after the user switched tabs: navigate from state, not a one-shot
    // event, so the answer still opens instead of being dropped.
    LaunchedEffect(createdSessionId) {
        val sessionId = createdSessionId ?: return@LaunchedEffect
        albumViewModel.onSessionNavigationHandled()
        navController.navigate(AppRoutes.session(sessionId))
    }
```

- `composable(AppRoutes.LAUNCH)` 里 `onImportAlbum = launchPicker`（本任务先只改这一处；`albumError`/`isImporting` 与错误操作在 Task 2 接）。

- [ ] **Step 5: 跑测试确认通过**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "*AlbumImportViewModelTest*"`
Expected: PASS（11 个用例全绿）。

- [ ] **Step 6: 编译确认**

Run: `./gradlew.bat :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL。

---

### Task 2: 首页导入中状态与相册错误行

**Files:**
- Modify: `app/src/main/java/com/jacob/answerassistant/ui/launch/LaunchImportScreen.kt`
- Modify: `app/src/main/java/com/jacob/answerassistant/ui/launch/LaunchImportViewModel.kt`（加 `clearError()`）
- Modify: `app/src/main/java/com/jacob/answerassistant/nav/AppNavHost.kt`（接新参数与错误操作）
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/testDebug/java/com/jacob/answerassistant/ui/launch/LaunchImportScreenAlbumTest.kt`（新建）
- Test: `app/src/test/java/com/jacob/answerassistant/ui/launch/LaunchImportViewModelTest.kt`（加一个用例）

**Interfaces:**
- Consumes: `AlbumImportError`、`AlbumImportAction`、`AlbumImportViewModel.isImporting/error/retry()/clearError()`
- Produces:
  - `LaunchImportScreen(isCapturing, error, albumError: AlbumImportError? = null, isImporting: Boolean = false, permissionStatus, onStartCapture, onRetry, onExit, onImportAlbum, onAlbumErrorAction: (AlbumImportAction) -> Unit = {}, onOpenPermissions, onRefreshPermissions, modifier)`
  - `const val LAUNCH_IMPORT_TAG = "launch_import"`
  - `LaunchImportViewModel.clearError()`
  - 字符串 `launch_importing`「正在导入…」

- [ ] **Step 1: 写失败测试**

新建 `app/src/testDebug/java/com/jacob/answerassistant/ui/launch/LaunchImportScreenAlbumTest.kt`：

```kotlin
package com.jacob.answerassistant.ui.launch

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Album-import states of the stateless launch screen: direct picker action, busy state, errors. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class LaunchImportScreenAlbumTest {

    @get:Rule
    val compose = createComposeRule()

    private fun string(@StringRes id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun album_button_opens_the_picker_flow() {
        var imports = 0
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(onImportAlbum = { imports++ })
            }
        }

        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).assertIsDisplayed().performClick()

        assertThat(imports).isEqualTo(1)
    }

    @Test
    fun importing_labels_the_album_button_and_disables_both_actions() {
        var imports = 0
        var starts = 0
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    isImporting = true,
                    onImportAlbum = { imports++ },
                    onStartCapture = { starts++ },
                )
            }
        }

        compose.onNodeWithText(string(R.string.launch_importing)).assertIsDisplayed()
        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(LAUNCH_RUN_TAG).assertIsNotEnabled()
    }

    @Test
    fun decode_error_offers_reselect() {
        var action: AlbumImportAction? = null
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    albumError = AlbumImportError.Decode,
                    onAlbumErrorAction = { action = it },
                )
            }
        }

        compose.onNodeWithText(string(R.string.album_error_decode)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.album_action_repick)).performClick()

        assertThat(action).isEqualTo(AlbumImportAction.Repick)
    }

    @Test
    fun configuration_error_offers_settings() {
        var action: AlbumImportAction? = null
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    albumError = AlbumImportError.MissingConfig,
                    onAlbumErrorAction = { action = it },
                )
            }
        }

        compose.onNodeWithText(string(R.string.album_error_config)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.album_action_open_settings)).performClick()

        assertThat(action).isEqualTo(AlbumImportAction.OpenSettings)
    }

    @Test
    fun submit_error_offers_retry() {
        var action: AlbumImportAction? = null
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    albumError = AlbumImportError.SubmitFailed,
                    onAlbumErrorAction = { action = it },
                )
            }
        }

        compose.onNodeWithText(string(R.string.album_error_submit)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.launch_retry)).performClick()

        assertThat(action).isEqualTo(AlbumImportAction.RetrySubmit)
    }
}
```

在 `LaunchImportViewModelTest.kt` 末尾（`FakePermissionStatusProvider` 之前）加：

```kotlin
    @Test
    fun clear_error_dismisses_the_inline_capture_error() = runTest {
        val vm = newViewModel()
        vm.onCapturePermissionGranted(Activity.RESULT_CANCELED, Intent())
        assertThat(vm.error.value).isEqualTo(LaunchError.CapturePermissionDenied)

        vm.clearError()

        assertThat(vm.error.value).isNull()
    }
```

- [ ] **Step 2: 跑测试确认失败**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "*LaunchImportScreenAlbumTest*" --tests "*LaunchImportViewModelTest*"`
Expected: 编译失败（`LAUNCH_IMPORT_TAG`、`isImporting`、`albumError`、`clearError` 等未解析）。

- [ ] **Step 3: 加字符串**

`app/src/main/res/values/strings.xml`：

```xml
<string name="launch_importing">正在导入…</string>
```

放在 `launch_import_album` 后面。`album_action_repick` / `album_action_open_settings` 已在 Task 1 加过，确认存在即可。

- [ ] **Step 4: 改 `LaunchImportScreen`**

- 新常量：`/** Test tag of the album import button. */ const val LAUNCH_IMPORT_TAG = "launch_import"`。
- 签名按 Interfaces 增加 `albumError`、`isImporting`、`onAlbumErrorAction`（都带默认值，保持现有调用与 androidTest 兼容）。
- `RunButton` 增加 `isImporting: Boolean` 参数：`isCapturing` 分支的「退出识屏」保持可用；非运行分支的「开始识屏」`enabled = !isImporting`。
- 相册按钮：

```kotlin
AppButton(
    text = stringResource(
        if (isImporting) R.string.launch_importing else R.string.launch_import_album,
    ),
    onClick = onImportAlbum,
    enabled = !isImporting,
    modifier = Modifier
        .fillMaxWidth()
        .testTag(LAUNCH_IMPORT_TAG),
    tone = ButtonTone.Secondary,
    icon = AnswerIcons.Image,
)
```

- `ErrorRow` 改成三参：`ErrorRow(@StringRes messageRes: Int, @StringRes actionLabelRes: Int, onAction: () -> Unit)`；文案与按钮分别用 `stringResource(messageRes)`、`stringResource(actionLabelRes)`，其余样式不变。
- 错误显示改为单槽（录屏错误优先，实际由调用方保证互斥）：

```kotlin
if (error != null) {
    ErrorRow(
        messageRes = error.messageRes,
        actionLabelRes = R.string.launch_retry,
        onAction = onRetry,
    )
} else if (albumError != null) {
    ErrorRow(
        messageRes = albumError.messageRes,
        actionLabelRes = albumError.actionLabelRes,
        onAction = { onAlbumErrorAction(albumError.action) },
    )
}
```

- [ ] **Step 5: 改 `LaunchImportViewModel` 与 `AppNavHost`**

`LaunchImportViewModel` 加：

```kotlin
    /** Clears the inline capture/permission error, e.g. when starting an album import instead. */
    fun clearError() {
        _error.value = null
    }
```

`AppNavHost` 顶层再收集 `isImporting` 与 `albumError`；`launchPicker` 同时清两边的错误：

```kotlin
    val isImporting by albumViewModel.isImporting.collectAsStateWithLifecycle()
    val albumError by albumViewModel.error.collectAsStateWithLifecycle()
    val launchPicker = {
        albumViewModel.clearError()
        launchViewModel.clearError()
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
```

`composable(AppRoutes.LAUNCH)` 传参：

```kotlin
            LaunchImportScreen(
                isCapturing = isCapturing,
                error = error,
                albumError = albumError,
                isImporting = isImporting,
                permissionStatus = permissionStatus,
                onStartCapture = {
                    albumViewModel.clearError()
                    launchViewModel.onCapturePressed()
                },
                onRetry = {
                    albumViewModel.clearError()
                    launchViewModel.onCapturePressed()
                },
                onImportAlbum = launchPicker,
                onAlbumErrorAction = { action ->
                    when (action) {
                        AlbumImportAction.Repick -> launchPicker()
                        AlbumImportAction.RetrySubmit -> albumViewModel.retry()
                        AlbumImportAction.OpenSettings -> {
                            albumViewModel.clearError()
                            navController.navigateToTab(AppRoutes.SETTINGS)
                        }
                    }
                },
                onOpenPermissions = { navController.navigateToTab(AppRoutes.SETTINGS) },
                onRefreshPermissions = launchViewModel::refreshPermissions,
                onExit = launchViewModel::onExitPressed,
            )
```

- [ ] **Step 6: 跑测试确认通过**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "*LaunchImportScreenAlbumTest*" --tests "*LaunchImportViewModelTest*"`
Expected: PASS（新用例全绿）。

---

### Task 3: 删除相册页、清理字符串与文档、全量测试与真机验收

**Files:**
- Delete（移回收站）: `app/src/main/java/com/jacob/answerassistant/ui/launch/AlbumImportScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`（删页面专用字符串）
- Modify: `docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md`（§7.4、§12.1）
- Ledger: `.superpowers/sdd/2026-12-25-album-direct-import/ledger.md`（新建，不提交）

**Interfaces:**
- Consumes: Task 1、Task 2 的接线
- Produces: 无新接口

- [ ] **Step 1: 删除 `AlbumImportScreen.kt`（移回收站）**

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName Microsoft.VisualBasic
[Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile(
  'E:\Project\Answer_Assistent\app\src\main\java\com\jacob\answerassistant\ui\launch\AlbumImportScreen.kt',
  'OnlyErrorDialogs', 'SendToRecycleBin')
```

- [ ] **Step 2: 删除页面专用字符串**

`strings.xml` 删除：`album_title`、`album_pick`、`album_change`、`album_submit`、`album_empty_hint`、`album_preview_description`。保留 `album_error_*`、`album_action_*`。

- [ ] **Step 3: 残留检查**

Run: `rg -n "AppRoutes\.ALBUM|AlbumImportScreen|album_title|album_pick|album_change|album_submit|album_empty_hint|album_preview_description|ALBUM_PICK_TAG|ALBUM_PREVIEW_TAG|ALBUM_SUBMIT_TAG" app/src`
Expected: 无匹配。

- [ ] **Step 4: 更新设计文档**

`docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md`：

§7.4 改为：

```markdown
### 7.4 相册导入

1. 启动与导入页点「从相册导入」→ 直接打开系统图片选择器（v1 单选）。
2. 选图后立即解码并创建来源为 `album` 的历史会话，直接进入结果页（与历史详情同一 Composable）；无独立预览页。
3. 取消选图留在首页；解码/提交失败在首页行内提示，并提供可执行操作（重新选择 / 重试 / 去设置）。
4. 结果页支持继续追问、复制、删除。
```

§12.1 第一条的「次级「从相册导入」」后补「（直接打开系统照片选择器，无中间页）」。

- [ ] **Step 5: 全量测试**

Run: `./gradlew.bat test`
Expected: BUILD SUCCESSFUL，0 failures。

- [ ] **Step 6: 真机验收**

```powershell
C:\AndroidSDK\platform-tools\adb.exe devices
# 若未列出 100.124.39.59:5555，先 adb connect 100.124.39.59:5555（禁止 disconnect / kill-server）
./gradlew.bat :app:installDebug
C:\AndroidSDK\platform-tools\adb.exe -s 100.124.39.59:5555 shell am start -n com.jacob.answerassistant/.MainActivity
```

截图存 `.superpowers/sdd/2026-12-25-album-direct-import/shots/`（不提交），逐条核对：

1. 首页点「从相册导入」→ 直接出现系统照片选择器，无中间页（截图）。
2. 选一张题图 → 直接进入详情页并开始作答/流式（截图）；按返回键回到首页。
3. 再点「从相册导入」→ 系统返回取消 → 留在首页，无错误条、无「正在导入…」残留（截图）。
4. 若设备当前未配置 Key：导入后首页行内出现「未配置 API Key，请先在设置中添加」+「去设置」，点它切到设置 tab（截图）。若已配置 Key，不改动用户配置，缺 Key 错误态以 Task 1/2 测试为准并在台账记录裁决。
5. 首页截图核对按钮文案与布局未回归。

任一条不符：回设计文档评估，不在本任务里硬修。

- [ ] **Step 7: 记台账并汇报**

写 `.superpowers/sdd/2026-12-25-album-direct-import/ledger.md`：每个任务的完成情况、测试命令与结果、真机核对结论、裁决。向用户汇报改动与验证结果；**不要自动提交**，等用户指示是否 commit。
