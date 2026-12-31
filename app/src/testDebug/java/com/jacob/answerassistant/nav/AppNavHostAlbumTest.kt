package com.jacob.answerassistant.nav

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.image.AlbumImageDecoder
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import com.jacob.answerassistant.ui.launch.AlbumImportError
import com.jacob.answerassistant.ui.launch.AlbumImportViewModel
import com.jacob.answerassistant.ui.launch.LAUNCH_IMPORT_TAG
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
 * App-scoped album import wiring on the launch destination: the picker opens at most once per
 * tap burst, and the single inline error slot is arbitrated between capture and album errors.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class AppNavHostAlbumTest {

    @get:Rule
    val compose = createComposeRule()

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

    /** Records picker launches without leaving the test process. */
    private class RecordingRegistry : ActivityResultRegistry() {
        var launches = 0
        var lastInput: Any? = null
        var code = 0

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            launches++
            lastInput = input
            code = requestCode
        }
    }

    private class FakePermissionChecker : PermissionChecker {
        override fun canDrawOverlays(): Boolean = true

        override fun hasNotificationPermission(): Boolean = true

        override fun overlaySettingsIntent(): Intent = Intent("test.OVERLAY_SETTINGS")
    }

    private class FakeServiceStarter : CaptureServiceStarter {
        override fun start(resultCode: Int, data: Intent): Boolean = true

        override fun stop() = Unit
    }

    private class FakePermissionStatusProvider : PermissionStatusProvider {
        override fun status(): PermissionStatus = PermissionStatus(
            overlayGranted = true,
            notificationsEnabled = true,
            batteryOptimizationIgnored = true,
        )

        override fun openSettings(target: PermissionTarget) = Unit
    }

    private val registry = RecordingRegistry()
    private val registryOwner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry = registry
    }

    private val overlayPermissionLost = MutableStateFlow(false)
    private val currentSessionId = MutableStateFlow<String?>(null)
    private val sessionState = MutableStateFlow<SessionState>(SessionState.Idle)
    private val overlay = mockk<OverlayController>(relaxed = true)
    private val sessionManager = mockk<SessionManager>(relaxed = true)

    /** Every decode fails, so an import settles on the inline decode error without navigating. */
    private val failingDecoder = object : AlbumImageDecoder {
        override suspend fun decode(uri: Uri, maxLongSide: Int): Bitmap? = null
    }

    private lateinit var launchViewModel: LaunchImportViewModel
    private lateinit var albumViewModel: AlbumImportViewModel

    @Before
    fun setUp() {
        every { overlay.overlayPermissionLost } returns overlayPermissionLost
        every { sessionManager.currentSessionId } returns currentSessionId
        every { sessionManager.state } returns sessionState
        launchViewModel = LaunchImportViewModel(
            permissionChecker = FakePermissionChecker(),
            serviceStarter = FakeServiceStarter(),
            overlayController = overlay,
            permissionStatusProvider = FakePermissionStatusProvider(),
            captureSessionHolder = CaptureSessionHolder(),
        )
        albumViewModel = AlbumImportViewModel(
            sessionManager = sessionManager,
            decoder = failingDecoder,
            ioDispatcher = UnconfinedTestDispatcher(),
        )
    }

    private fun string(@StringRes id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun setAppNavHost() {
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                AnswerTheme {
                    AppNavHost(
                        navController = rememberNavController(),
                        launchViewModel = launchViewModel,
                        albumViewModel = albumViewModel,
                        darkTheme = false,
                    )
                }
            }
        }
    }

    private fun pickAnImageThatFailsToDecode() {
        albumViewModel.onImagePicked(Uri.parse("content://media/picker/0/1"))
    }

    @Test
    fun camera_permission_is_requested_only_after_tap_and_denial_leaves_album_available() {
        setAppNavHost()
        compose.waitForIdle()
        assertThat(registry.launches).isEqualTo(0)
        compose.onNodeWithText(string(R.string.camera_title)).performClick()
        compose.waitForIdle()
        assertThat(registry.launches).isEqualTo(0)
        val cancel = compose.onNodeWithText("取消").assertIsDisplayed()
        val allow = compose.onNodeWithText("允许访问").assertIsDisplayed()
        assertThat(cancel.fetchSemanticsNode().boundsInRoot.width)
            .isWithin(1f).of(allow.fetchSemanticsNode().boundsInRoot.width)
        allow.performClick()
        compose.waitForIdle()
        assertThat(registry.launches).isEqualTo(1)
        assertThat(registry.lastInput).isEqualTo(android.Manifest.permission.CAMERA)
        compose.runOnIdle { registry.dispatchResult(registry.code, false) }
        compose.onNodeWithText(string(R.string.camera_settings)).assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).performClick()
        assertThat(registry.launches).isEqualTo(2)
    }

    @Test
    fun tapping_album_import_twice_opens_the_picker_once() {
        setAppNavHost()

        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).performClick()
        compose.onNodeWithTag(LAUNCH_IMPORT_TAG).performClick()

        assertThat(registry.launches).isEqualTo(1)
    }

    @Test
    fun async_launch_error_supersedes_the_album_error() {
        setAppNavHost()
        pickAnImageThatFailsToDecode()
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.album_error_decode)).assertIsDisplayed()

        overlayPermissionLost.value = true
        compose.waitForIdle()

        assertThat(albumViewModel.error.value).isNull()
        compose.onNodeWithText(string(R.string.launch_error_overlay_revoked)).assertIsDisplayed()
    }

    @Test
    fun entering_the_launch_destination_dismisses_a_stale_album_error() {
        pickAnImageThatFailsToDecode()
        assertThat(albumViewModel.error.value).isEqualTo(AlbumImportError.Decode)

        setAppNavHost()
        compose.waitForIdle()

        assertThat(albumViewModel.error.value).isNull()
    }
}
