package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.R
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateControllerTest {

    private val checker = mockk<UpdateChecker>()
    private val installer = FakeInstaller()
    private val store = FakeUpdateCheckStore()
    private val clock = MutableClock(now = 1_000_000L)

    private fun controller() = UpdateController(
        checker = checker,
        installer = installer,
        checkStore = store,
        clock = clock,
    )

    private val info = UpdateInfo(
        versionName = "0.2.0",
        releaseNotes = "notes",
        apkUrl = "https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/app.apk",
        apkSize = 100L,
    )

    @Test
    fun a_startup_check_runs_when_no_check_was_recorded() = runTest {
        coEvery { checker.check() } returns UpdateChecker.Result.UpToDate
        val controller = controller()

        controller.checkOnStartup()

        assertThat(controller.state.value).isEqualTo(UpdateUiState.UpToDate)
        assertThat(store.lastCheckAt()).isEqualTo(clock.now)
    }

    @Test
    fun a_startup_check_is_skipped_within_the_daily_interval() = runTest {
        store.recordCheck(clock.now - TimeUnit.HOURS.toMillis(23))
        val controller = controller()

        controller.checkOnStartup()

        coVerify(exactly = 0) { checker.check() }
        assertThat(controller.state.value).isEqualTo(UpdateUiState.Idle)
    }

    @Test
    fun a_startup_check_runs_again_after_the_interval() = runTest {
        store.recordCheck(clock.now - TimeUnit.HOURS.toMillis(24))
        coEvery { checker.check() } returns UpdateChecker.Result.UpToDate
        val controller = controller()

        controller.checkOnStartup()

        coVerify(exactly = 1) { checker.check() }
        assertThat(controller.state.value).isEqualTo(UpdateUiState.UpToDate)
    }

    @Test
    fun a_manual_check_ignores_the_throttle() = runTest {
        store.recordCheck(clock.now)
        coEvery { checker.check() } returns UpdateChecker.Result.UpToDate
        val controller = controller()

        controller.check(manual = true)

        coVerify(exactly = 1) { checker.check() }
        assertThat(controller.state.value).isEqualTo(UpdateUiState.UpToDate)
    }

    @Test
    fun an_available_release_is_exposed_and_the_check_time_is_recorded() = runTest {
        coEvery { checker.check() } returns UpdateChecker.Result.Available(info)
        val controller = controller()

        controller.check(manual = true)

        assertThat(controller.state.value).isEqualTo(UpdateUiState.Available(info))
        assertThat(store.lastCheckAt()).isEqualTo(clock.now)
    }

    @Test
    fun a_network_failure_is_shown_in_chinese() = runTest {
        coEvery { checker.check() } returns UpdateChecker.Result.Failure(
            UpdateChecker.FailureKind.NETWORK,
            "offline",
        )
        val controller = controller()

        controller.check(manual = true)

        assertThat(controller.state.value)
            .isEqualTo(UpdateUiState.Failed(R.string.settings_update_error_network))
        assertThat(store.lastCheckAt()).isEqualTo(clock.now)
    }

    @Test
    fun each_failure_kind_maps_to_its_message() = runTest {
        val expected = mapOf(
            UpdateChecker.FailureKind.RATE_LIMIT to R.string.settings_update_error_rate_limited,
            UpdateChecker.FailureKind.SERVER to R.string.settings_update_error_server,
            UpdateChecker.FailureKind.INVALID_RESPONSE to R.string.settings_update_error_invalid,
        )

        for ((kind, messageRes) in expected) {
            coEvery { checker.check() } returns UpdateChecker.Result.Failure(kind, "boom")
            val controller = controller()

            controller.check(manual = true)

            assertThat(controller.state.value).isEqualTo(UpdateUiState.Failed(messageRes))
        }
    }

    @Test
    fun a_second_check_is_ignored_while_the_first_is_running() = runTest {
        val gate = CompletableDeferred<Unit>()
        coEvery { checker.check() } coAnswers {
            gate.await()
            UpdateChecker.Result.UpToDate
        }
        val controller = controller()

        val first = launch { controller.check(manual = true) }
        advanceUntilIdle()
        launch { controller.check(manual = true) }
        advanceUntilIdle()

        coVerify(exactly = 1) { checker.check() }
        assertThat(controller.state.value).isEqualTo(UpdateUiState.Checking)

        gate.complete(Unit)
        advanceUntilIdle()
        first.join()
        assertThat(controller.state.value).isEqualTo(UpdateUiState.UpToDate)
    }

    @Test
    fun download_progress_is_published_and_success_moves_to_installing() = runTest {
        coEvery { checker.check() } returns UpdateChecker.Result.Available(info)
        val gate = CompletableDeferred<Unit>()
        installer.action = { onProgress ->
            onProgress(40)
            gate.await()
            InstallResult.AwaitingConfirmation
        }
        val controller = controller()
        controller.check(manual = true)

        val job = launch { controller.downloadAndInstall() }
        advanceUntilIdle()

        assertThat(controller.state.value).isEqualTo(UpdateUiState.Downloading(40))

        gate.complete(Unit)
        advanceUntilIdle()
        job.join()

        assertThat(installer.calls).isEqualTo(1)
        assertThat(installer.lastInfo).isEqualTo(info)
        assertThat(controller.state.value).isEqualTo(UpdateUiState.Installing)
    }

    @Test
    fun an_install_failure_is_shown_in_chinese() = runTest {
        coEvery { checker.check() } returns UpdateChecker.Result.Available(info)
        installer.action = { InstallResult.Failed(R.string.settings_update_error_install) }
        val controller = controller()
        controller.check(manual = true)

        controller.downloadAndInstall()

        assertThat(controller.state.value)
            .isEqualTo(UpdateUiState.Failed(R.string.settings_update_error_install))
    }

    @Test
    fun downloading_without_an_available_release_does_nothing() = runTest {
        val controller = controller()

        controller.downloadAndInstall()

        assertThat(installer.calls).isEqualTo(0)
        assertThat(controller.state.value).isEqualTo(UpdateUiState.Idle)
    }

    @Test
    fun progress_is_clamped_to_the_valid_range() = runTest {
        coEvery { checker.check() } returns UpdateChecker.Result.Available(info)
        val observed = mutableListOf<UpdateUiState>()
        lateinit var controller: UpdateController
        installer.action = { onProgress ->
            onProgress(-5)
            observed += controller.state.value
            onProgress(240)
            observed += controller.state.value
            InstallResult.AwaitingConfirmation
        }
        controller = controller()
        controller.check(manual = true)

        controller.downloadAndInstall()

        assertThat(observed).containsExactly(
            UpdateUiState.Downloading(0),
            UpdateUiState.Downloading(100),
        ).inOrder()
    }

    private class MutableClock(var now: Long) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = Instant.ofEpochMilli(now)
    }

    private class FakeUpdateCheckStore : UpdateCheckStore {
        private var recorded: Long? = null

        override fun lastCheckAt(): Long? = recorded

        override fun recordCheck(at: Long) {
            recorded = at
        }
    }

    private class FakeInstaller : ApkInstaller {
        var calls = 0
            private set
        var lastInfo: UpdateInfo? = null
            private set
        var action: suspend (onProgress: (Int) -> Unit) -> InstallResult = {
            InstallResult.AwaitingConfirmation
        }

        override suspend fun downloadAndInstall(
            info: UpdateInfo,
            onProgress: (Int) -> Unit,
        ): InstallResult {
            calls++
            lastInfo = info
            return action(onProgress)
        }
    }
}
