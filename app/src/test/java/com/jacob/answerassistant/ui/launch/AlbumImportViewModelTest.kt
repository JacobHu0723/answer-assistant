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
    fun photo_submits_once_without_opening_the_album_decoder() = runTest {
        val vm = newViewModel()
        val photo = requireNotNull(decoder.bitmap)
        every { sessionManager.startCapture(any(), any()) } returns Unit
        vm.onPhotoTaken(photo)
        vm.onPhotoTaken(photo)
        vm.onImagePicked(uri)
        runCurrent()
        assertThat(vm.isImporting.value).isTrue()
        currentSessionId.value = CREATED_SESSION_ID
        runCurrent()
        verify(exactly = 1) { sessionManager.startCapture(photo, "camera") }
        assertThat(decoder.decodeCalls).isEqualTo(0)
        assertThat(vm.createdSessionId.value).isEqualTo(CREATED_SESSION_ID)
    }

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
