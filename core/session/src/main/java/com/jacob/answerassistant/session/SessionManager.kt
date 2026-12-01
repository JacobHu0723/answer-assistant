package com.jacob.answerassistant.session

import android.graphics.Bitmap
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.image.ImageStore
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.session.di.ApplicationScope
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the single active answer stream.
 *
 * Only one model request may run at a time (Spec §7.6, decision A): starting a new
 * capture cancels the previous stream, persists its partial answer as `stopped` and
 * keeps it in history. [stop] and [closePanel] end the current stream the same way;
 * [exitAll] additionally clears [currentSessionId]. A cancelled stream never emits
 * an error. Work runs on the injected application-scoped [scope].
 *
 * The manager is the only owner of assistant messages: the debounced writer and the
 * terminal writer always persist the accumulated text the manager itself holds, so a
 * cancellation can never leave a message stuck in the `streaming` state.
 */
@Singleton
class SessionManager @Inject constructor(
    private val aiClient: AiClient,
    private val sessionStore: SessionStore,
    private val imageStore: ImageStore,
    private val apiKeyStore: ApiKeyStore,
    private val settingsSource: SettingsSource,
    private val imageEncoder: ImageEncoder,
    @ApplicationScope private val scope: CoroutineScope,
    private val promptBuilder: PromptBuilder = PromptBuilder(),
) {

    private val lock = Any()

    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _currentSessionId = MutableStateFlow<String?>(null)
    val currentSessionId: StateFlow<String?> = _currentSessionId.asStateFlow()

    private var activeJob: Job? = null
    private var activeToken: Any? = null
    private var streaming = false

    /**
     * Captures [bitmap] as a new session and starts streaming the answer.
     * Any previous stream is cancelled and its partial answer is kept as `stopped`.
     */
    fun startCapture(bitmap: Bitmap, source: String) {
        launchStream(resetSession = true) { token -> runCapture(bitmap, source, token) }
    }

    /** Sends [text] to the current session; returns false while a stream is running. */
    fun sendFollowUp(text: String): Boolean {
        if (text.isBlank()) return false
        synchronized(lock) {
            if (streaming) return false
            val sessionId = _currentSessionId.value ?: return false
            launchStream { token -> runFollowUp(sessionId, text, token) }
            return true
        }
    }

    /** Cancels the running stream; its partial answer is persisted as `stopped`. */
    fun stop() {
        synchronized(lock) {
            val job = activeJob
            activeJob = null
            activeToken = null
            streaming = false
            job?.cancel()
            if (_state.value is SessionState.Streaming) {
                _state.value = SessionState.Idle
            }
        }
    }

    /** Closing the answer panel has the same effect as [stop]. */
    fun closePanel() = stop()

    /** Ends the stream and forgets the active session id. */
    fun exitAll() {
        stop()
        _currentSessionId.value = null
        _state.value = SessionState.Idle
    }

    private fun launchStream(resetSession: Boolean = false, block: suspend (token: Any) -> Unit) {
        val token = Any()
        // Launch and publish the handle under the same lock: another capture either
        // sees this job and cancels it, or is seen by the token check below and loses.
        synchronized(lock) {
            if (resetSession) {
                _state.value = SessionState.Idle
                _currentSessionId.value = null
            }
            val previous = activeJob
            activeJob = null
            activeToken = token
            streaming = true
            previous?.cancel()
            val job = scope.launch {
                previous?.join()
                if (isActiveToken(token)) {
                    block(token)
                }
            }
            activeJob = job
            job.invokeOnCompletion {
                synchronized(lock) {
                    if (activeToken === token) {
                        activeJob = null
                        activeToken = null
                        streaming = false
                    }
                }
            }
        }
    }

    private suspend fun runCapture(bitmap: Bitmap, source: String, token: Any) {
        when (val lookup = lookupProvider()) {
            is ProviderLookup.Missing -> publishError(token, sessionId = "", message = lookup.message, kind = lookup.kind)
            is ProviderLookup.Ready -> {
                val setup = lookup.setup
                val imagePath = imageStore.saveScreenshot(bitmap, UUID.randomUUID().toString())
                val session = sessionStore.createSession(imagePath, source, setup.provider.model, TITLE_PENDING)
                sessionStore.addMessage(session.id, ROLE_USER, INITIAL_USER_TEXT, null, null, STATUS_DONE)
                val placeholder = sessionStore.addMessage(
                    session.id,
                    ROLE_ASSISTANT,
                    "",
                    null,
                    setup.provider.model,
                    STATUS_STREAMING,
                )
                publishStreaming(token, session.id, answer = "", reasoning = "")

                val assistant = AssistantMessage(placeholder.id, STATUS_STREAMING)
                try {
                    val imageBase64 = imageEncoder.toBase64Jpeg(bitmap)
                    val messages = promptBuilder.build(emptyList(), imageBase64, INITIAL_USER_TEXT)
                    streamInto(session.id, assistant, setup, messages, token)
                } catch (cancelled: CancellationException) {
                    finishIfStreaming(assistant, STATUS_STOPPED)
                    throw cancelled
                } catch (error: Exception) {
                    finishIfStreaming(assistant, STATUS_ERROR)
                    publishError(token, session.id, error.message ?: STREAM_FAILED_MESSAGE, AiErrorKind.UNKNOWN)
                }
            }
        }
    }

    private suspend fun runFollowUp(sessionId: String, text: String, token: Any) {
        when (val lookup = lookupProvider()) {
            is ProviderLookup.Missing -> publishError(token, sessionId, lookup.message, lookup.kind)
            is ProviderLookup.Ready -> {
                val setup = lookup.setup
                val session = sessionStore.getSession(sessionId)
                if (session == null) {
                    publishError(token, sessionId, SESSION_MISSING_MESSAGE, AiErrorKind.UNKNOWN)
                    return
                }
                val history = sessionStore.getMessages(sessionId)
                val imageBase64 = imageStore.load(session.imagePath)
                    ?.let { imageEncoder.toBase64Jpeg(it) }
                    .orEmpty()

                sessionStore.addMessage(sessionId, ROLE_USER, text, null, null, STATUS_DONE)
                val placeholder = sessionStore.addMessage(
                    sessionId,
                    ROLE_ASSISTANT,
                    "",
                    null,
                    setup.provider.model,
                    STATUS_STREAMING,
                )
                publishStreaming(token, sessionId, answer = "", reasoning = "")

                val assistant = AssistantMessage(placeholder.id, STATUS_STREAMING)
                try {
                    val messages = promptBuilder.build(history, imageBase64, text)
                    streamInto(sessionId, assistant, setup, messages, token)
                } catch (cancelled: CancellationException) {
                    finishIfStreaming(assistant, STATUS_STOPPED)
                    throw cancelled
                } catch (error: Exception) {
                    finishIfStreaming(assistant, STATUS_ERROR)
                    publishError(token, sessionId, error.message ?: STREAM_FAILED_MESSAGE, AiErrorKind.UNKNOWN)
                }
            }
        }
    }

    private suspend fun streamInto(
        sessionId: String,
        assistant: AssistantMessage,
        setup: ProviderSetup,
        messages: List<ChatMessage>,
        token: Any,
    ) {
        val dirty = Channel<Unit>(Channel.CONFLATED)
        var titleUpdated = false

        suspend fun updateTitleIfPossible() {
            if (titleUpdated) return
            val title = titleFromAnswer(assistant.answer.toString())
            if (title.isEmpty()) return
            titleUpdated = true
            withContext(NonCancellable) { sessionStore.updateSessionTitle(sessionId, title) }
        }

        coroutineScope {
            // Saves the partial answer at most once per PERSIST_INTERVAL_MS; the loop
            // only suspends on delay while chunks are flowing, so idle tests stay quiescent.
            val saver = launch {
                for (ignored in dirty) {
                    delay(PERSIST_INTERVAL_MS)
                    if (assistant.status == STATUS_STREAMING) writeMessage(assistant)
                }
            }
            try {
                aiClient.stream(setup.provider, setup.apiKey, messages, setup.quickMode)
                    .takeWhile { event ->
                        when (event) {
                            is ChatStreamEvent.Content -> {
                                assistant.answer.append(event.text)
                                publishStreaming(
                                    token,
                                    sessionId,
                                    assistant.answer.toString(),
                                    assistant.reasoning.toString(),
                                )
                                updateTitleIfPossible()
                                dirty.trySend(Unit)
                                true
                            }
                            is ChatStreamEvent.Reasoning -> {
                                assistant.reasoning.append(event.text)
                                publishStreaming(
                                    token,
                                    sessionId,
                                    assistant.answer.toString(),
                                    assistant.reasoning.toString(),
                                )
                                dirty.trySend(Unit)
                                true
                            }
                            ChatStreamEvent.Done -> {
                                updateTitleIfPossible()
                                finish(assistant, STATUS_DONE)
                                publishIdle(token)
                                false
                            }
                            is ChatStreamEvent.Failure -> {
                                finish(assistant, STATUS_ERROR)
                                publishError(token, sessionId, event.message, event.kind)
                                false
                            }
                        }
                    }
                    .collect { }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                finishIfStreaming(assistant, STATUS_ERROR)
                publishError(token, sessionId, error.message ?: STREAM_FAILED_MESSAGE, AiErrorKind.UNKNOWN)
            } finally {
                saver.cancel()
                dirty.close()
                finishIfStreaming(assistant, STATUS_STOPPED)
            }
        }
    }

    private suspend fun lookupProvider(): ProviderLookup {
        val settings = settingsSource.settings.first()
        val provider = ProviderPresets.all.firstOrNull { it.id == settings.defaultProviderId }
        val apiKey = apiKeyStore.getKey(settings.defaultProviderId)
        return when {
            provider == null -> ProviderLookup.Missing(MISSING_PROVIDER_MESSAGE, AiErrorKind.UNKNOWN)
            apiKey.isNullOrBlank() -> ProviderLookup.Missing(MISSING_API_KEY_MESSAGE, AiErrorKind.AUTH)
            else -> ProviderLookup.Ready(ProviderSetup(provider, apiKey, settings.quickMode))
        }
    }

    private suspend fun writeMessage(assistant: AssistantMessage) {
        withContext(NonCancellable) {
            sessionStore.updateMessage(
                assistant.id,
                assistant.answer.toString(),
                assistant.reasoning.toString().ifEmpty { null },
                assistant.status,
            )
        }
    }

    private suspend fun finish(assistant: AssistantMessage, status: String) {
        assistant.status = status
        writeMessage(assistant)
    }

    private suspend fun finishIfStreaming(assistant: AssistantMessage, status: String) {
        if (assistant.status == STATUS_STREAMING) finish(assistant, status)
    }

    private fun publishStreaming(token: Any, sessionId: String, answer: String, reasoning: String) {
        synchronized(lock) {
            if (activeToken === token) {
                _currentSessionId.value = sessionId
                _state.value = SessionState.Streaming(sessionId, answer, reasoning)
            }
        }
    }

    private fun publishIdle(token: Any) {
        synchronized(lock) {
            if (activeToken === token) {
                _state.value = SessionState.Idle
            }
        }
    }

    private fun publishError(token: Any, sessionId: String, message: String, kind: AiErrorKind) {
        synchronized(lock) {
            if (activeToken === token) {
                _state.value = SessionState.Error(sessionId, message, kind)
            }
        }
    }

    private fun isActiveToken(token: Any): Boolean = synchronized(lock) { activeToken === token }

    private fun titleFromAnswer(answer: String): String {
        val firstLine = answer.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return ""
        val plain = firstLine
            .replace(HEADING_PREFIX, "")
            .replace(LIST_PREFIX, "")
            .replace(BLOCKQUOTE_PREFIX, "")
            .replace(EMPHASIS_MARKERS, "")
            .replace(BACKTICK, "")
            .trim()
        return plain.take(MAX_TITLE_LENGTH)
    }

    private class AssistantMessage(val id: String, var status: String) {
        val answer = StringBuilder()
        val reasoning = StringBuilder()
    }

    private class ProviderSetup(
        val provider: ProviderConfig,
        val apiKey: String,
        val quickMode: Boolean,
    )

    private sealed interface ProviderLookup {
        data class Ready(val setup: ProviderSetup) : ProviderLookup
        data class Missing(val message: String, val kind: AiErrorKind) : ProviderLookup
    }

    companion object {
        /** Debounce window for persisting the partial answer while streaming. */
        const val PERSIST_INTERVAL_MS = 750L

        /** Longest history-card title derived from the first answer line. */
        const val MAX_TITLE_LENGTH = 80

        private const val TITLE_PENDING = "解答中"
        private const val INITIAL_USER_TEXT = "请解答截图中的题目"
        private const val ROLE_USER = "user"
        private const val ROLE_ASSISTANT = "assistant"
        private const val STATUS_STREAMING = "streaming"
        private const val STATUS_DONE = "done"
        private const val STATUS_STOPPED = "stopped"
        private const val STATUS_ERROR = "error"

        private const val MISSING_API_KEY_MESSAGE = "未配置 API Key，请先在设置中添加"
        private const val MISSING_PROVIDER_MESSAGE = "模型配置不可用，请在设置中选择模型"
        private const val SESSION_MISSING_MESSAGE = "会话不存在或已被删除"
        private const val STREAM_FAILED_MESSAGE = "请求失败，请检查网络后重试"

        private const val BACKTICK = "`"
        private val HEADING_PREFIX = Regex("^#{1,6}\\s*")
        private val LIST_PREFIX = Regex("^(?:[-*+]|\\d+[.)])\\s+")
        private val BLOCKQUOTE_PREFIX = Regex("^>\\s*")
        private val EMPHASIS_MARKERS = Regex("[*_]{1,3}")
    }
}
