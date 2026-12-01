package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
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
 * Behavior of the album-import ViewModel (R59–R62): picking a single image fills the preview,
 * submitting decodes once and starts an `album` capture, success navigates to the created
 * session, and decode/config failures stay inline without creating a session.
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

    /** Decoder fake: returns [bitmap], optionally gated to keep a submit in flight. */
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

    /** Subscribes before the action so the replay-free SharedFlow deliveries are observed. */
    private fun TestScope.collectEvents(vm: AlbumImportViewModel): List<AlbumEvent> {
        val events = mutableListOf<AlbumEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { events += it }
        }
        return events
    }

    @Test
    fun picking_single_image_loads_preview() = runTest {
        val vm = newViewModel()

        vm.onImagePicked(uri)

        assertThat(vm.previewUri.value).isEqualTo(uri)
        assertThat(vm.error.value).isNull()
    }

    @Test
    fun submit_decodes_once_and_starts_album_capture() = runTest {
        val vm = newViewModel()
        vm.onImagePicked(uri)

        vm.submit()
        runCurrent()

        assertThat(decoder.decodeCalls).isEqualTo(1)
        assertThat(decoder.lastUri).isEqualTo(uri)
        assertThat(decoder.lastMaxLongSide).isEqualTo(MAX_LONG_SIDE)
        verify(exactly = 1) { sessionManager.startCapture(any(), eq(SOURCE_ALBUM)) }
    }

    @Test
    fun success_navigates_to_created_session() = runTest {
        val vm = newViewModel()
        val events = collectEvents(vm)
        vm.onImagePicked(uri)

        vm.submit()
        runCurrent()

        assertThat(events).containsExactly(AlbumEvent.NavigateToSession(CREATED_SESSION_ID))
        assertThat(vm.isSubmitting.value).isFalse()
        assertThat(vm.error.value).isNull()
    }

    @Test
    fun decode_failure_shows_inline_error_without_creating_session() = runTest {
        decoder.bitmap = null
        val vm = newViewModel()
        val events = collectEvents(vm)
        vm.onImagePicked(uri)

        vm.submit()
        runCurrent()

        assertThat(vm.error.value).isEqualTo(R.string.album_error_decode)
        assertThat(vm.isSubmitting.value).isFalse()
        assertThat(events.filterIsInstance<AlbumEvent.NavigateToSession>()).isEmpty()
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }
    }

    @Test
    fun out_of_memory_shows_size_error_without_creating_session() = runTest {
        decoder.failure = OutOfMemoryError("bitmap too large")
        val vm = newViewModel()
        vm.onImagePicked(uri)

        vm.submit()
        runCurrent()

        assertThat(vm.error.value).isEqualTo(R.string.album_error_oom)
        assertThat(vm.isSubmitting.value).isFalse()
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }
    }

    @Test
    fun missing_key_shows_configuration_error_and_does_not_navigate() = runTest {
        every { sessionManager.startCapture(any(), any()) } answers {
            state.value = SessionState.Error(
                sessionId = "",
                message = "missing key",
                kind = AiErrorKind.AUTH,
            )
        }
        val vm = newViewModel()
        val events = collectEvents(vm)
        vm.onImagePicked(uri)

        vm.submit()
        runCurrent()

        assertThat(vm.error.value).isEqualTo(R.string.album_error_config)
        assertThat(vm.isSubmitting.value).isFalse()
        assertThat(events.filterIsInstance<AlbumEvent.NavigateToSession>()).isEmpty()
    }

    @Test
    fun duplicate_submit_while_decoding_is_ignored() = runTest {
        decoder.gate = CompletableDeferred()
        val vm = newViewModel()
        vm.onImagePicked(uri)

        vm.submit()
        vm.submit()

        assertThat(decoder.decodeCalls).isEqualTo(1)
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }

        decoder.gate?.complete(Unit)
        runCurrent()

        verify(exactly = 1) { sessionManager.startCapture(any(), eq(SOURCE_ALBUM)) }
        assertThat(vm.isSubmitting.value).isFalse()
    }

    @Test
    fun picking_again_clears_a_previous_error() = runTest {
        decoder.bitmap = null
        val vm = newViewModel()
        vm.onImagePicked(uri)
        vm.submit()
        runCurrent()
        assertThat(vm.error.value).isEqualTo(R.string.album_error_decode)

        decoder.bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        vm.onImagePicked(Uri.parse("content://media/picker/0/2"))

        assertThat(vm.error.value).isNull()
    }

    @Test
    fun submit_without_a_picked_image_does_nothing() = runTest {
        val vm = newViewModel()

        vm.submit()
        runCurrent()

        assertThat(decoder.decodeCalls).isEqualTo(0)
        verify(exactly = 0) { sessionManager.startCapture(any(), any()) }
    }

    private companion object {
        const val CREATED_SESSION_ID = "session-1"
        const val SOURCE_ALBUM = "album"
        const val MAX_LONG_SIDE = 4096
    }
}
