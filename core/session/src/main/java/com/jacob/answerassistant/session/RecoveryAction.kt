package com.jacob.answerassistant.session

import com.jacob.answerassistant.ai.AiErrorKind

/** Executable way out of an error state (Spec §10.5). */
enum class RecoveryAction {
    RETRY,
    REENTER_KEY,
    SWITCH_MODEL,
}

/** Actions offered for a failure of [kind]; call sites may override (e.g. no actions when the session is gone). */
fun AiErrorKind.defaultRecoveryActions(): Set<RecoveryAction> = when (this) {
    AiErrorKind.AUTH -> setOf(RecoveryAction.REENTER_KEY)
    AiErrorKind.RATE_LIMIT -> setOf(RecoveryAction.RETRY, RecoveryAction.SWITCH_MODEL)
    AiErrorKind.NETWORK, AiErrorKind.SERVER -> setOf(RecoveryAction.RETRY)
    AiErrorKind.CANCELLED -> emptySet()
    AiErrorKind.UNKNOWN -> setOf(RecoveryAction.RETRY, RecoveryAction.SWITCH_MODEL)
}
