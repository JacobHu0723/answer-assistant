package com.jacob.answerassistant.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.annotation.StringRes
import com.jacob.answerassistant.R
import com.jacob.answerassistant.di.IoDispatcher
import com.jacob.answerassistant.di.UpdateHttpClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads a release APK into the cache and commits it to a full-install `PackageInstaller`
 * session. The system shows the install confirmation and enforces the same-signature rule;
 * this class never tries to bypass either.
 */
@Singleton
class UpdateInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    @UpdateHttpClient private val httpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ApkInstaller {

    override suspend fun downloadAndInstall(
        info: UpdateInfo,
        onProgress: (Int) -> Unit,
    ): InstallResult {
        if (!isAllowedUpdateUrl(info.apkUrl)) {
            return InstallResult.Failed(R.string.settings_update_error_invalid_url)
        }
        val apk = try {
            download(info, onProgress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            return InstallResult.Failed(R.string.settings_update_error_download_network)
        } catch (_: Exception) {
            return InstallResult.Failed(R.string.settings_update_error_download)
        }
        return try {
            install(apk)
            InstallResult.AwaitingConfirmation
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            InstallResult.Failed(R.string.settings_update_error_install)
        }
    }

    private suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File =
        withContext(ioDispatcher) {
            val directory = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
            val target = File(directory, "answer-assistant-${sanitize(info.versionName)}.apk")
            val request = Request.Builder().url(info.apkUrl).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty response body")
                val total = body.contentLength().takeIf { it > 0L }
                    ?: info.apkSize.takeIf { it > 0L }
                    ?: -1L
                var lastPercent = -1
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0) {
                                val percent = (copied * 100 / total).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                }
            }
            onProgress(100)
            target
        }

    private fun install(apk: File) {
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL,
        )
        val sessionId = packageInstaller.createSession(params)
        try {
            packageInstaller.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite(APK_NAME, 0L, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val statusIntent = Intent(context, UpdateInstallReceiver::class.java)
                    .setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS)
                    .setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else {
                        0
                    }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    statusIntent,
                    flags,
                )
                session.commit(pendingIntent.intentSender)
            }
        } catch (error: Exception) {
            packageInstaller.abandonSession(sessionId)
            throw error
        }
    }

    private fun sanitize(versionName: String): String =
        versionName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)

    private companion object {
        const val UPDATES_DIR = "updates"
        const val APK_NAME = "base.apk"
    }
}

/**
 * Only GitHub release downloads are accepted. The browser URL is checked here; OkHttp may
 * follow GitHub's redirect to its CDN afterwards.
 */
internal fun isAllowedUpdateUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (!uri.host.equals("github.com", ignoreCase = true)) return false
    val path = uri.path
    return !path.isNullOrBlank() && path != "/"
}

/** Chinese message for a `PackageInstaller` status code. */
@StringRes
internal fun installStatusMessageRes(status: Int): Int = when (status) {
    PackageInstaller.STATUS_FAILURE_BLOCKED ->
        R.string.settings_update_error_install_blocked

    PackageInstaller.STATUS_FAILURE_CONFLICT,
    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
    -> R.string.settings_update_error_install_incompatible

    PackageInstaller.STATUS_FAILURE_STORAGE ->
        R.string.settings_update_error_install_storage

    PackageInstaller.STATUS_FAILURE_INVALID ->
        R.string.settings_update_error_install_invalid

    else -> R.string.settings_update_error_install
}
