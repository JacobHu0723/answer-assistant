package com.jacob.answerassistant.ui.feedback

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.jacob.answerassistant.designsystem.component.CircleIconButton
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import kotlinx.coroutines.delay

private const val ORIGIN = "https://answer-assistant-feedback.pages.dev"
private const val CHALLENGE = "$ORIGIN/challenge"

/** This view receives only a random draft id. It never has access to answers, text or photos. */
@Composable
internal fun FeedbackVerification(
    request: FeedbackChallenge,
    waiting: Boolean,
    onResult: (String?) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var interactive by remember { mutableStateOf(false) }
    // Don't recreate the browser for each keystroke if consent was given before typing.
    LaunchedEffect(waiting) {
        if (!waiting) delay(400)
        ready = true
    }
    BackHandler(enabled = waiting, onBack = onCancel)
    if (!ready) return
    LaunchedEffect(interactive, waiting) {
        delay(if (interactive) 150_000 else 25_000)
        onResult(null)
    }
    val visible = waiting && interactive
    BoxWithConstraints(
        Modifier.fillMaxSize().zIndex(if (visible) 1f else -1f).alpha(if (visible) 1f else 0f),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxWidth < 344.dp
        if (visible) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f))
                .clickable(interactionSource = null, indication = null, onClick = onCancel))
        }
        val view = remember {
            try {
                createVerificationView(context, request, colors.isDark, compact, { interactive = true }, onResult)
            } catch (_: RuntimeException) {
                null
            }
        }
        if (view == null) {
            LaunchedEffect(Unit) { onResult(null) }
            return@BoxWithConstraints
        }
        Column(
            Modifier.background(colors.cardSolid, RoundedCornerShape(24.dp)).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (visible) {
                Row(Modifier.size(if (compact) 180.dp else 300.dp, 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("安全验证", Modifier.weight(1f).padding(start = 6.dp), color = colors.text,
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    CircleIconButton(AnswerIcons.Close, "取消验证", onCancel, plain = true)
                }
            }
            AndroidView(
                factory = { view },
                modifier = Modifier.size(if (compact) 180.dp else 302.dp, if (compact) 146.dp else 78.dp),
                update = {
                    it.importantForAccessibility = if (visible) View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                },
                onRelease = { it.destroy() },
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createVerificationView(
    context: Context,
    request: FeedbackChallenge,
    dark: Boolean,
    compact: Boolean,
    interactive: () -> Unit,
    result: (String?) -> Unit,
): WebView = WebView(context).apply {
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        javaScriptCanOpenWindowsAutomatically = false
    }
    webViewClient = object : WebViewClient() {
        var issued = false

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.isForMainFrame) return request.url.toString() != CHALLENGE
            val url = request.url
            return !(url.scheme == "https" && url.host == "challenges.cloudflare.com" ||
                url.toString() == "about:blank" || url.toString() == "about:srcdoc")
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (issued || url != CHALLENGE || view.url != CHALLENGE) return
            issued = true
            // Only the top-level HTTPS origin receives the port. No JavascriptInterface.
            val ports = view.createWebMessageChannel()
            ports[0].setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                    val data = message.data.orEmpty()
                    when {
                        data == "interactive" -> interactive()
                        data.startsWith("verified:") -> result(data.removePrefix("verified:"))
                        else -> result(null)
                    }
                }
            })
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) { ports[0].close() }
            })
            val theme = if (dark) "dark" else "light"
            val size = if (compact) "compact" else "normal"
            view.postWebMessage(WebMessage("${request.draftId}:$theme:$size", arrayOf(ports[1])), Uri.parse(ORIGIN))
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) result(null)
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
            if (request.isForMainFrame) result(null)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            result(null)
            return true
        }
    }
    loadUrl(CHALLENGE)
}
