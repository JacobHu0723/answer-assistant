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
import com.jacob.answerassistant.data.secure.apiKeyId
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.session.di.ApplicationScope
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    // Keep ownership through cancellation cleanup, even after stop() drops activeJob.
    private val workMutex = Mutex()
    private var pendingClear: CompletableDeferred<Result<Unit>>? = null

    private val reconcileMutex = Mutex()
    private var streamingRowsReconciled = false

    init {
        // A process death during a stream leaves a `streaming` row behind; mark it interrupted
        // before the history is shown. A new stream also awaits this sweep (Spec §7.6).
        // A corrupt/locked DB must not take the application scope down at startup: a failed
        // sweep leaves the flag unset so the next stream retries it.
        scope.launch { runCatching { reconcileStaleStreamingOnce() } }
    }

    /**
     * Captures [bitmap] as a new session and starts streaming the answer.
     * Any previous stream is cancelled and its partial answer is kept as `stopped`.
     */
    fun startCapture(bitmap: Bitmap, source: String) {
        launchStream(resetSession = true) { token -> runCapture(bitmap, source, token) }
    }

    /**
     * Makes [sessionId] the current session and returns true, or false when it does not exist.
     *
     * While a stream is running the current session is left untouched: the stream keeps
     * publishing its own id, so opening history cannot hijack an in-flight answer.
     */
    suspend fun openSession(sessionId: String): Boolean {
        if (sessionStore.getSession(sessionId) == null) return false
        synchronized(lock) {
            if (!streaming && pendingClear == null) {
                _currentSessionId.value = sessionId
                _state.value = SessionState.Idle
            }
        }
        return true
    }

    /** Sends [text] to the current session; returns false while a stream is running. */
    fun sendFollowUp(text: String): Boolean {
        val sessionId = _currentSessionId.value ?: return false
        return sendFollowUp(sessionId, text)
    }

    /**
     * Sends [text] to [sessionId] (for example, a history session that is not current).
     * Rejected while another stream is running. The session's own image and history are
     * loaded by the stream, which then becomes the current session.
     */
    fun sendFollowUp(sessionId: String, text: String): Boolean {
        if (text.isBlank()) return false
        synchronized(lock) {
            if (streaming || pendingClear != null) return false
            launchStream { token -> runFollowUp(sessionId, text, token) }
            return true
        }
    }

    /**
     * Replaces the last assistant message of [sessionId] with a fresh stream over the same
     * history, without appending a duplicate answer (Spec §4.1). Returns false while a stream
     * is running, when the session is missing, or when its last message is not an answer.
     */
    suspend fun regenerate(sessionId: String): Boolean {
        synchronized(lock) { if (streaming || pendingClear != null) return false }
        val history = sessionStore.getMessages(sessionId)
        val last = history.lastOrNull() ?: return false
        if (last.role != ROLE_ASSISTANT) return false
        synchronized(lock) {
            if (streaming || pendingClear != null) return false
            launchStream { token -> runRegenerate(sessionId, last.id, token) }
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
    fun exitAll() = synchronized(lock) {
        stop()
        _currentSessionId.value = null
        _state.value = SessionState.Idle
    }

    /** Drain all old writers before deleting. New captures wait for this specific clear. */
    suspend fun clearHistory() {
        val gate = CompletableDeferred<Result<Unit>>()
        val existing = synchronized(lock) {
            pendingClear.also {
                if (it == null) {
                    pendingClear = gate
                    exitAll()
                }
            }
        }
        if (existing != null) return existing.await().getOrThrow()

        // Once confirmed, leaving the screen must not interrupt deletion halfway through.
        withContext(NonCancellable) {
            val result = runCatching { workMutex.withLock { sessionStore.clearAll() } }
            synchronized(lock) { pendingClear = null }
            gate.complete(result)
            result.getOrThrow()
        }
    }

    /**
     * Runs the stale-row sweep at most once per process. Callers starting a new stream await it so
     * the sweep can never mark the new placeholder as stopped.
     */
    private suspend fun reconcileStaleStreamingOnce() {
        if (streamingRowsReconciled) return
        reconcileMutex.withLock {
            if (streamingRowsReconciled) return
            sessionStore.markStreamingMessagesStopped()
            streamingRowsReconciled = true
        }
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
            val clear = pendingClear
            val previous = activeJob
            activeJob = null
            activeToken = token
            streaming = true
            previous?.cancel()
            val job = scope.launch {
                clear?.join()
                workMutex.withLock {
                    if (isActiveToken(token)) block(token)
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
        var sessionId = ""
        var assistant: AssistantMessage? = null
        try {
            reconcileStaleStreamingOnce()
            when (val lookup = lookupProvider()) {
                is ProviderLookup.Missing -> {
                    publishError(token, sessionId = "", message = lookup.message, kind = lookup.kind)
                    return
                }
                is ProviderLookup.Ready -> {
                    val setup = lookup.setup
                    val imagePath = imageStore.saveScreenshot(bitmap, UUID.randomUUID().toString())
                    val session = sessionStore.createSession(imagePath, source, setup.provider.model, TITLE_PENDING)
                    sessionId = session.id
                    val question = if (source == PromptBuilder.CAMERA_SOURCE) PromptBuilder.CAMERA_QUESTION else INITIAL_USER_TEXT
                    sessionStore.addMessage(session.id, ROLE_USER, question, null, null, STATUS_DONE)
                    val placeholder = sessionStore.addMessage(
                        session.id,
                        ROLE_ASSISTANT,
                        "",
                        null,
                        setup.provider.model,
                        STATUS_STREAMING,
                    )
                    val stream = AssistantMessage(placeholder.id, STATUS_STREAMING)
                    assistant = stream
                    val imageBase64 = imageEncoder.toBase64Jpeg(bitmap)
                    val prompt = promptBuilder.build(emptyList(), imageBase64, question, source)
                    publishStreaming(
                        token,
                        session.id,
                        answer = "",
                        reasoning = "",
                        contextCompressed = prompt.compressed,
                    )
                    streamInto(
                        sessionId = session.id,
                        assistant = stream,
                        setup = setup,
                        messages = prompt.messages,
                        token = token,
                        updateTitle = true,
                        contextCompressed = prompt.compressed,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            assistant?.let { persistStopped(it) }
            throw cancelled
        } catch (error: Exception) {
            // Setup failures (image save, session/message insert, prompt build) must not
            // escape the application scope; report them like stream failures.
            assistant?.let { runCatching { finish(it, STATUS_ERROR) } }
            publishError(
                token,
                sessionId,
                error.message ?: STREAM_FAILED_MESSAGE,
                AiErrorKind.UNKNOWN,
                actions = setupFailureActions(assistant),
            )
        }
    }

    private suspend fun runFollowUp(sessionId: String, text: String, token: Any) {
        var assistant: AssistantMessage? = null
        try {
            reconcileStaleStreamingOnce()
            when (val lookup = lookupProvider()) {
                is ProviderLookup.Missing -> {
                    publishError(token, sessionId, lookup.message, lookup.kind)
                    return
                }
                is ProviderLookup.Ready -> {
                    val setup = lookup.setup
                    val session = sessionStore.getSession(sessionId)
                    if (session == null) {
                        publishError(
                            token,
                            sessionId,
                            SESSION_MISSING_MESSAGE,
                            AiErrorKind.UNKNOWN,
                            actions = emptySet(),
                        )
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
                    val stream = AssistantMessage(placeholder.id, STATUS_STREAMING)
                    assistant = stream
                    val prompt = promptBuilder.build(history, imageBase64, text, session.source)
                    publishStreaming(
                        token,
                        sessionId,
                        answer = "",
                        reasoning = "",
                        contextCompressed = prompt.compressed,
                    )
                    streamInto(
                        sessionId = sessionId,
                        assistant = stream,
                        setup = setup,
                        messages = prompt.messages,
                        token = token,
                        updateTitle = false,
                        contextCompressed = prompt.compressed,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            assistant?.let { persistStopped(it) }
            throw cancelled
        } catch (error: Exception) {
            assistant?.let { runCatching { finish(it, STATUS_ERROR) } }
            publishError(
                token,
                sessionId,
                error.message ?: STREAM_FAILED_MESSAGE,
                AiErrorKind.UNKNOWN,
                actions = setupFailureActions(assistant),
            )
        }
    }

    private suspend fun runRegenerate(sessionId: String, assistantId: String, token: Any) {
        var assistant: AssistantMessage? = null
        try {
            reconcileStaleStreamingOnce()
            when (val lookup = lookupProvider()) {
                is ProviderLookup.Missing -> {
                    // Leave the stored answer intact; the error is surfaced inline.
                    publishError(token, sessionId, lookup.message, lookup.kind)
                }
                is ProviderLookup.Ready -> {
                    val setup = lookup.setup
                    val session = sessionStore.getSession(sessionId)
                    if (session == null) {
                        publishError(
                            token,
                            sessionId,
                            SESSION_MISSING_MESSAGE,
                            AiErrorKind.UNKNOWN,
                            actions = emptySet(),
                        )
                        return
                    }
                    val history = sessionStore.getMessages(sessionId)
                        .filterNot { it.id == assistantId }
                    val imageBase64 = imageStore.load(session.imagePath)
                        ?.let { imageEncoder.toBase64Jpeg(it) }
                        .orEmpty()

                    val stream = AssistantMessage(assistantId, STATUS_STREAMING)
                    assistant = stream
                    val prompt = promptBuilder.build(history, imageBase64, newUserText = null, source = session.source)
                    // Do not clear the stored answer here: replacement is commit-on-content, so a
                    // failed or stopped retry cannot destroy what the user already has.
                    publishStreaming(
                        token,
                        sessionId,
                        answer = "",
                        reasoning = "",
                        contextCompressed = prompt.compressed,
                    )
                    // Only the first answer describes the screenshot; regenerating a
                    // follow-up must not rename the history card.
                    val updateTitle = history.none { it.role == ROLE_ASSISTANT }
                    streamInto(
                        sessionId = sessionId,
                        assistant = stream,
                        setup = setup,
                        messages = prompt.messages,
                        token = token,
                        updateTitle = updateTitle,
                        contextCompressed = prompt.compressed,
                        preserveExistingOnEmpty = true,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            assistant?.let { persistStopped(it, preserveExistingOnEmpty = true) }
            throw cancelled
        } catch (error: Exception) {
            assistant?.let { runCatching { finish(it, STATUS_ERROR, preserveExistingOnEmpty = true) } }
            publishError(
                token,
                sessionId,
                error.message ?: STREAM_FAILED_MESSAGE,
                AiErrorKind.UNKNOWN,
                actions = setupFailureActions(assistant),
            )
        }
    }

    private suspend fun streamInto(
        sessionId: String,
        assistant: AssistantMessage,
        setup: ProviderSetup,
        messages: List<ChatMessage>,
        token: Any,
        updateTitle: Boolean,
        contextCompressed: Boolean = false,
        preserveExistingOnEmpty: Boolean = false,
    ) {
        val dirty = Channel<Unit>(Channel.CONFLATED)
        var titleUpdated = false
        var latestAnswer = ""

        suspend fun updateTitleIfPossible(answer: String, atEnd: Boolean) {
            if (!updateTitle || titleUpdated) return
            val split = splitQuestionHeader(answer, atEnd)
            // The capture prompt's first line names the recognized question: the detail page's
            // card shows it whole, so only a runaway recognition is capped. The history card's
            // title is the same text trimmed to a card-sized line.
            val question = split.question?.take(MAX_QUESTION_LENGTH)
            val title = (question ?: titleFromAnswer(split.body, atEnd)).take(MAX_TITLE_LENGTH)
            if (title.isEmpty()) return
            titleUpdated = true
            withContext(NonCancellable) {
                sessionStore.updateSessionTitle(sessionId, title)
                if (question != null) {
                    sessionStore.updateSessionQuestion(sessionId, question)
                }
            }
        }

        coroutineScope {
            // Saves the partial answer at most once per PERSIST_INTERVAL_MS; the loop
            // only suspends on delay while chunks are flowing, so idle tests stay quiescent.
            val saver = launch {
                for (ignored in dirty) {
                    delay(PERSIST_INTERVAL_MS)
                    assistant.snapshotIfStreaming()?.let {
                        writeMessage(it, preserveExistingOnEmpty)
                    }
                }
            }

            // Cancel and join the saver before the terminal write, so a late streaming
            // write can never land after `done`/`error`/`stopped`.
            suspend fun terminate(status: String) {
                withContext(NonCancellable) {
                    saver.cancelAndJoin()
                    finish(assistant, status, preserveExistingOnEmpty)
                    // A stream that ends before any newline still has a complete answer
                    // for title purposes; an empty answer keeps the pending title.
                    updateTitleIfPossible(latestAnswer, atEnd = true)
                }
            }

            try {
                aiClient.stream(setup.provider, setup.apiKey, messages, setup.quickMode)
                    .takeWhile { event ->
                        when (event) {
                            is ChatStreamEvent.Content -> {
                                val snapshot = assistant.appendContent(event.text)
                                latestAnswer = snapshot.answer
                                // The `【题目】` header titles the session; it is not answer text.
                                val visible = splitQuestionHeader(snapshot.answer, atEnd = false).body
                                publishStreaming(
                                    token,
                                    sessionId,
                                    visible,
                                    snapshot.reasoning,
                                    contextCompressed,
                                )
                                // Only a complete first line may become the title; chunks
                                // split mid-token, so waiting for the newline keeps
                                // partial words out of history cards.
                                if (snapshot.answer.contains('\n')) {
                                    updateTitleIfPossible(snapshot.answer, atEnd = false)
                                }
                                dirty.trySend(Unit)
                                true
                            }
                            is ChatStreamEvent.Reasoning -> {
                                val snapshot = assistant.appendReasoning(event.text)
                                publishStreaming(
                                    token,
                                    sessionId,
                                    splitQuestionHeader(snapshot.answer, atEnd = false).body,
                                    snapshot.reasoning,
                                    contextCompressed,
                                )
                                dirty.trySend(Unit)
                                true
                            }
                            ChatStreamEvent.Done -> {
                                // An empty completion is not a valid answer: keep the session in
                                // an error state with retry/switch-model actions (Spec §10.5).
                                val snapshot = assistant.snapshotIfStreaming()
                                val answered = snapshot?.let {
                                    splitQuestionHeader(it.answer, atEnd = true).body.isNotBlank()
                                } == true
                                if (!answered) {
                                    terminate(STATUS_ERROR)
                                    publishError(
                                        token,
                                        sessionId,
                                        EMPTY_ANSWER_MESSAGE,
                                        AiErrorKind.UNKNOWN,
                                        actions = setOf(
                                            RecoveryAction.RETRY,
                                            RecoveryAction.SWITCH_MODEL,
                                        ),
                                    )
                                } else {
                                    terminate(STATUS_DONE)
                                    publishIdle(token)
                                }
                                false
                            }
                            is ChatStreamEvent.Failure -> {
                                terminate(STATUS_ERROR)
                                publishError(token, sessionId, event.message, event.kind)
                                false
                            }
                        }
                    }
                    .collect { }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                terminate(STATUS_ERROR)
                publishError(token, sessionId, error.message ?: STREAM_FAILED_MESSAGE, AiErrorKind.UNKNOWN)
            } finally {
                // Same ordering for cancellation/stop and for a flow that ends silently.
                terminate(STATUS_STOPPED)
            }
        }
    }

    private suspend fun lookupProvider(): ProviderLookup {
        val settings = settingsSource.settings.first()
        val provider = resolveProvider(settings)
            ?: return ProviderLookup.Missing(MISSING_PROVIDER_MESSAGE, AiErrorKind.UNKNOWN)
        val apiKey = apiKeyStore.getKey(apiKeyId(provider.id, provider.baseUrl))
        return when {
            apiKey.isNullOrBlank() -> ProviderLookup.Missing(MISSING_API_KEY_MESSAGE, AiErrorKind.AUTH)
            else -> ProviderLookup.Ready(ProviderSetup(provider, apiKey, settings.quickMode))
        }
    }

    /**
     * Resolves the selected provider: a built-in preset, or the user-defined `custom` provider
     * from its saved endpoint and model (R52). A blank custom configuration is unavailable rather
     * than an exception, so the UI can point the user at settings.
     */
    private fun resolveProvider(settings: AppSettings): ProviderConfig? {
        ProviderPresets.all.firstOrNull { it.id == settings.defaultProviderId }?.let { return it }
        if (settings.defaultProviderId != CUSTOM_PROVIDER_ID) return null
        val baseUrl = settings.customBaseUrl.trim().trimEnd('/')
        val model = settings.customModel.trim()
        if (baseUrl.isEmpty() || model.isEmpty()) return null
        return ProviderPresets.custom(CUSTOM_PROVIDER_NAME, baseUrl, model)
    }

    private suspend fun writeMessage(
        snapshot: AssistantMessage.Snapshot,
        preserveExistingOnEmpty: Boolean = false,
    ) {
        // The `【题目】` header titles the session; it is not part of the answer the user reads.
        val answer = splitQuestionHeader(
            snapshot.answer,
            atEnd = snapshot.status != STATUS_STREAMING,
        ).body
        // A regenerate replacement only becomes real once it has content. Writing a blank
        // snapshot (empty or whitespace-only) would destroy the previous answer before the
        // retry has produced anything.
        if (preserveExistingOnEmpty && answer.isBlank()) return
        withContext(NonCancellable) {
            sessionStore.updateMessage(
                snapshot.id,
                answer,
                snapshot.reasoning.ifEmpty { null },
                snapshot.status,
            )
        }
    }

    /** Writes [status] exactly once; later calls are no-ops. Returns true when this call wrote it. */
    private suspend fun finish(
        assistant: AssistantMessage,
        status: String,
        preserveExistingOnEmpty: Boolean = false,
    ): Boolean {
        val snapshot = assistant.finish(status) ?: return false
        writeMessage(snapshot, preserveExistingOnEmpty)
        return true
    }

    private suspend fun persistStopped(
        assistant: AssistantMessage,
        preserveExistingOnEmpty: Boolean = false,
    ) {
        withContext(NonCancellable) { finish(assistant, STATUS_STOPPED, preserveExistingOnEmpty) }
    }

    private fun publishStreaming(
        token: Any,
        sessionId: String,
        answer: String,
        reasoning: String,
        contextCompressed: Boolean = false,
    ) {
        synchronized(lock) {
            if (activeToken === token) {
                _currentSessionId.value = sessionId
                _state.value = SessionState.Streaming(
                    sessionId = sessionId,
                    answer = answer,
                    reasoning = reasoning,
                    contextCompressed = contextCompressed,
                )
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

    private fun publishError(
        token: Any,
        sessionId: String,
        message: String,
        kind: AiErrorKind,
        actions: Set<RecoveryAction> = kind.defaultRecoveryActions(),
    ) {
        synchronized(lock) {
            if (activeToken === token) {
                _state.value = SessionState.Error(
                    sessionId = sessionId,
                    message = userFacingErrorMessage(kind, message),
                    kind = kind,
                    actions = actions,
                )
            }
        }
    }

    /**
     * Recovery actions for a setup failure. When [assistant] is null the placeholder was never
     * created, so `regenerate()` would refuse and RETRY would be a dead button (T18 final review
     * G3); a failure after the placeholder keeps the normal actions.
     */
    private fun setupFailureActions(assistant: AssistantMessage?): Set<RecoveryAction> =
        AiErrorKind.UNKNOWN.defaultRecoveryActions().let { actions ->
            if (assistant == null) actions - RecoveryAction.RETRY else actions
        }

    private fun isActiveToken(token: Any): Boolean = synchronized(lock) { activeToken === token }

    /**
     * Derives the title from the first complete line whose stripped text holds a letter or digit.
     * Marker-only lines (`##`, `-`, `**`, a backtick) are skipped so a partial marker never freezes
     * as the title while streaming. While [atEnd] is false the final line is an in-progress token
     * and is excluded; at termination it is complete and may be used. Returns "" when no line
     * qualifies, leaving the pending title in place for a later line.
     */
    private fun titleFromAnswer(answer: String, atEnd: Boolean): String {
        val lines = answer.lineSequence().toList()
        // Without a trailing newline the last line may still be growing; only `atEnd` ends it.
        val completeLines = if (atEnd) lines else lines.dropLast(1)
        val plain = completeLines
            .asSequence()
            .map { line ->
                line.trim()
                    .replace(HEADING_PREFIX, "")
                    .replace(LIST_PREFIX, "")
                    .replace(BLOCKQUOTE_PREFIX, "")
                    .replace(EMPHASIS_MARKERS, "")
                    .replace(BACKTICK, "")
                    // Inline/display math delimiters read as noise in a history card title.
                    .replace(DOLLAR_DELIMITERS, "")
                    .trim()
            }
            .firstOrNull { candidate ->
                candidate.isNotEmpty() &&
                    candidate.any { char -> char.isLetterOrDigit() } &&
                    // "1." is a list marker whose trailing space has not arrived yet, not a title.
                    !BARE_LIST_MARKER.matches(candidate)
            }
            ?: return ""
        return plain.take(MAX_TITLE_LENGTH)
    }

    /**
     * Mutable answer being streamed. The collector appends chunks while the debounced
     * saver reads snapshots, so all access is serialized by [mutex].
     */
    private class AssistantMessage(val id: String, private val streamingStatus: String) {
        private val mutex = Mutex()
        private val answer = StringBuilder()
        private val reasoning = StringBuilder()
        private var status = streamingStatus

        data class Snapshot(
            val id: String,
            val answer: String,
            val reasoning: String,
            val status: String,
        )

        suspend fun appendContent(text: String): Snapshot = mutex.withLock {
            answer.append(text)
            snapshot()
        }

        suspend fun appendReasoning(text: String): Snapshot = mutex.withLock {
            reasoning.append(text)
            snapshot()
        }

        suspend fun snapshotIfStreaming(): Snapshot? = mutex.withLock {
            if (status == streamingStatus) snapshot() else null
        }

        /** Records a terminal status once; returns null when one was already recorded. */
        suspend fun finish(newStatus: String): Snapshot? = mutex.withLock {
            if (status != streamingStatus) {
                null
            } else {
                status = newStatus
                snapshot()
            }
        }

        private fun snapshot(): Snapshot = Snapshot(id, answer.toString(), reasoning.toString(), status)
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

        /**
         * Longest recognized question kept for the detail page's card. The card renders the whole
         * question, so this only stops a runaway recognition from filling the database.
         */
        const val MAX_QUESTION_LENGTH = 1000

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
        private const val EMPTY_ANSWER_MESSAGE = "模型未返回答案，请重试或切换模型"

        private const val CUSTOM_PROVIDER_ID = "custom"
        private const val CUSTOM_PROVIDER_NAME = "自定义"

        private const val BACKTICK = "`"
        /** `$...$` and `$$...$$` math fences; only the fence characters are dropped. */
        private val DOLLAR_DELIMITERS = Regex("\\$+")
        private val HEADING_PREFIX = Regex("^#{1,6}\\s*")
        private val LIST_PREFIX = Regex("^(?:[-*+]|\\d+[.)])\\s+")
        /** An ordered-list marker whose trailing whitespace has not streamed in yet. */
        private val BARE_LIST_MARKER = Regex("^\\d+[.)、．）]$")
        private val BLOCKQUOTE_PREFIX = Regex("^>\\s*")
        private val EMPHASIS_MARKERS = Regex("[*_]{1,3}")
    }
}

/**
 * Keeps the Chinese messages the manager writes itself and replaces provider/transport text
 * (e.g. `HTTP 401`, `Failed to connect`) with an actionable Chinese sentence (Spec §10.5).
 */
internal fun userFacingErrorMessage(kind: AiErrorKind, raw: String): String {
    if (raw.any { it in '一'..'鿿' }) return raw
    return when (kind) {
        AiErrorKind.AUTH -> "API Key 无效或已过期，请重新填写"
        AiErrorKind.RATE_LIMIT -> "请求过于频繁或额度不足，请稍后重试或切换模型"
        AiErrorKind.NETWORK -> "网络连接失败，请检查网络后重试"
        AiErrorKind.SERVER -> "服务暂时不可用，请稍后重试"
        AiErrorKind.CANCELLED -> "请求已取消"
        AiErrorKind.UNKNOWN -> "请求失败，请稍后重试"
    }
}
