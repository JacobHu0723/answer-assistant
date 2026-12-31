package com.jacob.answerassistant.ui.feedback

import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.BuildConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val credentialPattern = Regex(
    """sk-[\w-]{12,}|gh[pousr]_[\w-]{12,}|github_pat_|-----BEGIN .*PRIVATE KEY|Bearer\s+\S{8,}|api[_ -]?key\s*[:=]\s*\S{6,}""",
    RegexOption.IGNORE_CASE,
)

data class FeedbackState(
    val kind: FeedbackKind = FeedbackKind.Bug,
    val text: String = "",
    val image: ByteArray? = null,
    val includeDevice: Boolean = false,
    val accepted: Boolean = false,
    val preparing: Boolean = false,
    val verifying: Boolean = false,
    val submitting: Boolean = false,
    val error: String? = null,
    val receipt: FeedbackReceipt? = null,
    val history: List<FeedbackReceipt> = emptyList(),
) {
    val busy get() = preparing || verifying || submitting
    val canSend get() = !busy && accepted && text.isNotBlank() && text.length <= 2000 && receipt == null
}

// Reference identity distinguishes retries for the same draft from late WebView callbacks.
internal class FeedbackChallenge(val draftId: String)

@HiltViewModel
class FeedbackViewModel @Inject constructor(private val repository: FeedbackRepository) : ViewModel() {
    private val _state = MutableStateFlow(FeedbackState(history = repository.history()))
    val state = _state.asStateFlow()
    val device = "识题助手 " + BuildConfig.VERSION_NAME + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL
    private var id = UUID.randomUUID().toString()
    private val _challenge = MutableStateFlow<FeedbackChallenge?>(null)
    internal val challenge = _challenge.asStateFlow()
    private var proof: String? = null
    private var proofTime = 0L

    fun edit(next: FeedbackState) {
        val current = state.value
        if (current.busy) return
        if (next.kind != current.kind || next.text != current.text || next.image !== current.image ||
            next.includeDevice != current.includeDevice || next.receipt != current.receipt) {
            id = UUID.randomUUID().toString()
            clearVerification()
        }
        _state.value = next.copy(error = null)
        if (!next.canSend || credentialPattern.containsMatchIn(next.text)) {
            clearVerification()
        } else if (proof == null && _challenge.value == null) {
            _challenge.value = FeedbackChallenge(id)
        }
    }

    fun selectPhoto(uri: Uri) {
        if (state.value.busy) return
        clearVerification()
        _state.value = state.value.copy(preparing = true, image = null, error = null, accepted = false)
        id = UUID.randomUUID().toString()
        viewModelScope.launch {
            val bytes = try {
                repository.prepare(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            _state.value = state.value.copy(
                preparing = false, image = bytes,
                error = if (bytes == null) "图片处理失败，请换一张图片" else null,
            )
        }
    }

    fun submit() {
        val draft = state.value
        if (!draft.canSend) return
        if (credentialPattern.containsMatchIn(draft.text)) {
            _state.value = draft.copy(error = "内容可能包含密钥，请移除后再提交")
            return
        }
        val cached = proof
        if (cached != null && SystemClock.elapsedRealtime() - proofTime < 240_000) {
            send(draft, cached)
        } else {
            proof = null
            _state.value = draft.copy(verifying = true, error = null)
            if (_challenge.value == null) _challenge.value = FeedbackChallenge(id)
        }
    }

    internal fun verified(request: FeedbackChallenge, token: String?) {
        if (_challenge.value !== request || request.draftId != id) return
        clearVerification()
        val current = state.value
        val draft = current.copy(verifying = false)
        if (!draft.canSend) return
        if (token == null || token.length !in 1..2048 || token.any { it.code !in 33..126 }) {
            if (current.verifying) _state.value = draft.copy(error = "安全验证未完成，请检查网络后重试")
        } else if (current.verifying) {
            send(draft, token)
        } else {
            proof = token
            proofTime = SystemClock.elapsedRealtime()
        }
    }

    internal fun cancelVerification() {
        clearVerification()
        _state.value = state.value.copy(verifying = false)
    }

    private fun clearVerification() {
        _challenge.value = null
        proof = null
    }

    private fun send(draft: FeedbackState, token: String) {
        clearVerification()
        val post = FeedbackPost(id, draft.kind, draft.text, device.takeIf { draft.includeDevice }, draft.image, token)
        _state.value = draft.copy(submitting = true, error = null)
        viewModelScope.launch {
            try {
                val receipt = repository.send(post)
                _state.value = FeedbackState(receipt = receipt, history = repository.history())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = draft.copy(error = failure.feedbackMessage())
            }
        }
    }
}

// Never expose server response bodies, endpoint names or exception details in the UI.
private fun Exception.feedbackMessage(): String = when (this) {
    is FeedbackFailure -> if (stage == "verification") {
        if (code == 403) "安全验证已失效，请重新提交" else "安全验证暂不可用，请稍后重试"
    } else when (code) {
        400 -> "请检查内容，移除密钥或更换图片后重试"
        401, 403, in 300..399 -> "当前网络无法访问反馈服务，请切换网络后重试"
        409 -> "这条反馈正在处理，请稍后用原内容重试获取编号"
        413 -> "图片过大，请换一张图片"
        415 -> "图片格式不支持，请换一张图片"
        429 -> "提交次数已达限制，请稍后再试"
        502 -> when (stage) {
            "attachment" -> "图片上传失败，请稍后重试或移除图片"
            "issue" -> "GitHub 暂未返回编号，请稍后用原内容重试"
            else -> "反馈服务暂不可用，请稍后重试"
        }
        else -> "反馈服务暂不可用（$code），请稍后重试"
    }
    is UnknownHostException, is ConnectException, is NoRouteToHostException ->
        "无法连接反馈服务，请检查网络或切换网络后重试"
    is SSLException -> "安全连接失败，请切换网络后重试"
    is SocketTimeoutException -> "提交超时，请检查网络后用原内容重试"
    is SocketException -> "网络连接中断，请用原内容重试"
    else -> "未收到反馈编号，请稍后用原内容重试"
}
