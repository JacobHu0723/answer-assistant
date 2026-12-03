package com.jacob.answerassistant.update

import androidx.annotation.StringRes
import com.jacob.answerassistant.R
import com.jacob.answerassistant.update.UpdateChecker.FailureKind
import com.jacob.answerassistant.update.UpdateChecker.Result
import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for update state: the throttled startup check, the manual check and
 * the download/install hand-off. One check or install runs at a time.
 */
@Singleton
class UpdateController @Inject constructor(
    private val checker: UpdateChecker,
    private val installer: ApkInstaller,
    private val checkStore: UpdateCheckStore,
    private val clock: Clock,
) {

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val busy = AtomicBoolean(false)

    /** Called once per process start; the daily throttle decides whether a request is sent. */
    suspend fun checkOnStartup() {
        check(manual = false)
    }

    /** A manual tap always runs; an automatic check waits for the daily interval. */
    suspend fun check(manual: Boolean) {
        if (!manual &&
            !UpdateThrottle.shouldCheck(checkStore.lastCheckAt(), clock.millis())
        ) {
            return
        }
        if (!busy.compareAndSet(false, true)) return
        _state.value = UpdateUiState.Checking
        try {
            val result = try {
                checker.check()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Result.Failure(FailureKind.NETWORK, "Unexpected update check failure")
            }
            // Record every completed attempt so the startup check stays at most daily.
            checkStore.recordCheck(clock.millis())
            _state.value = when (result) {
                Result.UpToDate -> UpdateUiState.UpToDate
                is Result.Available -> UpdateUiState.Available(result.info)
                is Result.Failure -> UpdateUiState.Failed(result.kind.messageRes())
            }
        } finally {
            busy.set(false)
        }
    }

    /** Downloads the available APK and hands it to the system installer. */
    suspend fun downloadAndInstall() {
        val info = (_state.value as? UpdateUiState.Available)?.info ?: return
        if (!busy.compareAndSet(false, true)) return
        _state.value = UpdateUiState.Downloading(0)
        try {
            val result = try {
                installer.downloadAndInstall(info) { percent ->
                    _state.value = UpdateUiState.Downloading(percent.coerceIn(0, 100))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                InstallResult.Failed(R.string.settings_update_error_download)
            }
            _state.value = when (result) {
                InstallResult.AwaitingConfirmation -> UpdateUiState.Installing
                is InstallResult.Failed -> UpdateUiState.Failed(result.messageRes)
            }
        } finally {
            busy.set(false)
        }
    }
}

@StringRes
private fun FailureKind.messageRes(): Int = when (this) {
    FailureKind.NETWORK -> R.string.settings_update_error_network
    FailureKind.RATE_LIMIT -> R.string.settings_update_error_rate_limited
    FailureKind.SERVER -> R.string.settings_update_error_server
    FailureKind.INVALID_RESPONSE -> R.string.settings_update_error_invalid
}
