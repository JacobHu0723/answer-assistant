package com.jacob.answerassistant.update

import androidx.annotation.StringRes

/** Outcome of handing an APK to the system installer. */
sealed interface InstallResult {
    /** The system install confirmation is being shown; the user decides. */
    data object AwaitingConfirmation : InstallResult

    /** A Chinese message resource for the screen or the install receiver. */
    data class Failed(@StringRes val messageRes: Int) : InstallResult
}

/** Downloads a release APK and starts a `PackageInstaller` session. */
interface ApkInstaller {

    /**
     * Downloads [info]'s APK (reporting 0..100 [onProgress]) and commits it to the system
     * installer. Same-signature enforcement is left to the system.
     */
    suspend fun downloadAndInstall(
        info: UpdateInfo,
        onProgress: (Int) -> Unit,
    ): InstallResult
}
