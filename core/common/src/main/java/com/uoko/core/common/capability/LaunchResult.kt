package com.uoko.core.common.capability

enum class LaunchOutcome {
    SUCCESS,
    NO_LAUNCH_ENTRY,
    APP_DISABLED,
    START_BLOCKED,
    START_FAILED,
    HIGH_RISK
}

data class LaunchResult(
    val outcome: LaunchOutcome,
    val detail: String,
    val systemDetail: String? = null,
    val detectedAt: Long = System.currentTimeMillis()
) {
    val success: Boolean get() = outcome == LaunchOutcome.SUCCESS
}
