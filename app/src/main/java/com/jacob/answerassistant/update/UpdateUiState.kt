package com.jacob.answerassistant.update

import androidx.annotation.StringRes

/** What the 关于/version row shows about the update check. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState

    data object Checking : UpdateUiState

    data object UpToDate : UpdateUiState

    data class Available(val info: UpdateInfo) : UpdateUiState

    /** [progress] is 0..100; a negative value means the total size is unknown. */
    data class Downloading(val progress: Int) : UpdateUiState

    data object Installing : UpdateUiState

    /** [messageRes] is rendered by the screen through `stringResource`. */
    data class Failed(@StringRes val messageRes: Int) : UpdateUiState
}
