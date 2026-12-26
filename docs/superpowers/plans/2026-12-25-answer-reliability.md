# Answer reliability implementation plan

> **For agentic workers:** Use superpowers:executing-plans in order.

**Goal** Keep custom credentials, answer completeness and history consistent.

**Architecture** Keep provider lookup shared and enforce serialization in SessionManager. Verify the protocol at the HTTP boundary.

**Tech Stack** Kotlin, Compose, DataStore, coroutines, MockWebServer, Robolectric and Gradle.

**Spec** [Design](../specs/2026-12-25-answer-reliability-design.md)

## Global constraints

Keep the two existing choices, minSdk 29, targetSdk 35, English comments and Chinese UI. No real requests, release or signing changes.

## Review focus

1. An address edit must not send an old key to a new address.
2. Selecting a preset after editing should respect the final selection.
3. An incomplete stream must preserve partial content.
4. A final delta may share the finish reason.
5. A cancelled writer must not overlap clearing or the next capture.

### Task 1. Protocol

- [x] Add late error, bare EOF, stop with text and length cases to core/ai OpenAiCompatibleClientTest. Expect one terminal event and intact content.
- [x] Run :core:ai:testDebugUnitTest to reproduce. Update ChatChunkParser and OpenAiCompatibleClient, then rerun it.

### Task 2. Provider configuration

- [x] Reproduce old-key reuse in SessionManagerTest and SettingsViewModelTest. Cover address edits in a Compose test and selection in SettingsStoreTest.
- [x] Share the key lookup rule in core/data. Update SettingsStore, SettingsViewModel, SettingsScreen, SettingsProviderSection, AppNavHost and SessionManager. Verify current input, masks, selection and saved values.
- [x] Run :core:data:testDebugUnitTest :core:session:testDebugUnitTest :app:testDebugUnitTest.

### Task 3. History

- [x] Use controlled suspension in SessionManagerTest to verify cancellation, clear failure and a queued capture. Check HistoryViewModelTest delegates to the manager.
- [x] Serialize stream work and clearHistory() in SessionManager. Update HistoryViewModel and rerun both test classes.

### Task 4. Verification

- [x] Add .github/workflows/android.yml for JVM tests and Debug builds. Check workflow syntax and run gradlew.bat test :app:assembleDebug :app:assembleDebugAndroidTest.
- [x] Review the full diff and check device availability before reporting verification limits.

## Review follow-up

- [x] Add a delayed IO test for Key operations. Keep user actions ordered even if background work finishes out of order.
- [x] Check failed screenshot removal with a simulated file operation and verify that a retry succeeds.
- [x] Exercise the saved error state on reopening history and mark incomplete answers in the UI.
- [x] Force all 18 JVM test tasks to run with `testDebugUnitTest --rerun testReleaseUnitTest --rerun`.
