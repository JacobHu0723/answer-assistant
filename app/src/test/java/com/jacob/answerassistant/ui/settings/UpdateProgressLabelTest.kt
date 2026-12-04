package com.jacob.answerassistant.ui.settings

import com.jacob.answerassistant.R
import com.jacob.answerassistant.update.UpdateUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The update dialog's progress line, which the prototype drives through three texts
 * (`startDownload`): `正在下载 n%` while bytes arrive, `下载完成，等待系统安装确认…` at 100%, and
 * `已交给系统安装` once the installer takes over.
 */
class UpdateProgressLabelTest {

    @Test
    fun a_running_download_reports_the_percentage() {
        val label = requireNotNull(updateProgressLabel(UpdateUiState.Downloading(42)))

        assertEquals(R.string.settings_update_dialog_progress, label.res)
        assertEquals(42, label.percent)
    }

    @Test
    fun a_finished_download_waits_for_the_system_confirmation() {
        val label = requireNotNull(updateProgressLabel(UpdateUiState.Downloading(100)))

        assertEquals(R.string.settings_update_dialog_complete, label.res)
        assertNull("the completed text carries no percentage", label.percent)
    }

    @Test
    fun an_install_handoff_reports_the_system_installer() {
        val label = requireNotNull(updateProgressLabel(UpdateUiState.Installing))

        assertEquals(R.string.settings_update_dialog_handed_off, label.res)
        assertNull(label.percent)
    }

    @Test
    fun an_unknown_total_clamps_to_zero() {
        // A negative progress means the response carried no Content-Length.
        val label = requireNotNull(updateProgressLabel(UpdateUiState.Downloading(-1)))

        assertEquals(R.string.settings_update_dialog_progress, label.res)
        assertEquals(0, label.percent)
    }

    @Test
    fun a_progress_above_a_hundred_is_treated_as_finished() {
        val label = requireNotNull(updateProgressLabel(UpdateUiState.Downloading(140)))

        assertEquals(R.string.settings_update_dialog_complete, label.res)
    }

    @Test
    fun a_state_without_a_running_download_has_no_progress_line() {
        assertNull(updateProgressLabel(UpdateUiState.Idle))
        assertNull(updateProgressLabel(UpdateUiState.UpToDate))
    }
}
