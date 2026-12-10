package com.uoko.core.common.capability

enum class CapabilityCode(val id: String) {
    OS_LIMIT("CAPABILITY_OS_LIMIT"),
    PERMISSION("CAPABILITY_PERMISSION"),
    DEVICE_RESOURCE("CAPABILITY_DEVICE_RESOURCE"),
    MODEL_MISSING("CAPABILITY_MODEL_MISSING"),
    NO_MEDIA("CAPABILITY_NO_MEDIA"),
    RECOVERY_UNAVAILABLE("CAPABILITY_RECOVERY_UNAVAILABLE"),
    CLOUD_DISABLED("CAPABILITY_CLOUD_DISABLED"),
    SECURITY_SCOPE_LIMITED("SECURITY_SCAN_SCOPE_LIMITED"),
    SECURITY_NEEDS_PERMISSION("SECURITY_SCAN_NEEDS_PERMISSION"),
    SECURITY_NO_VERDICT("SECURITY_SCAN_NO_VERDICT"),
    SECURITY_REMEDIATION_SYSTEM_ONLY("SECURITY_REMEDIATION_SYSTEM_ONLY"),
    APP_NO_LAUNCH_ENTRY("APP_NO_LAUNCH_ENTRY"),
    APP_START_BLOCKED("APP_START_BLOCKED"),
    APP_START_FAILED("APP_START_FAILED"),
    APP_HIGH_RISK_CONFIRM("APP_HIGH_RISK_CONFIRM"),
    LOCAL_RULE_ONLY("CAPABILITY_LOCAL_RULE_ONLY");

    companion object {
        fun of(id: String): CapabilityCode = entries.firstOrNull { it.id == id } ?: OS_LIMIT
    }
}

enum class CapabilityStatus {
    AVAILABLE,
    NEEDS_PERMISSION,
    DEVICE_LIMITED,
    PROCESSING,
    UNAVAILABLE
}

data class CapabilityResult(
    val code: CapabilityCode,
    val status: CapabilityStatus,
    val title: String,
    val detail: String,
    val impact: String,
    val alternatives: List<String> = emptyList(),
    val dataRead: Boolean = false,
    val dataUploaded: Boolean = false,
    val systemDetail: String? = null,
    val detectedAt: Long = System.currentTimeMillis()
) {
    val available: Boolean get() = status == CapabilityStatus.AVAILABLE
}

enum class Capability {
    MEDIA_READ,
    MICROPHONE,
    NOTIFICATION_ACCESS,
    USAGE_ACCESS,
    BIOMETRIC,
    PLAY_PROTECT,
    SAF_PICKER,
    LOCAL_MODEL,
    DEVICE_RESOURCES,
    MEDIA_CONTENT,
    CLOUD_ANALYSIS,
    SECURITY_SCAN,
    INTERFERENCE_FILTER,
    AUTOMATION_RULE,
    MULTI_SOURCE_INDEX,
    SHARE_CHECK
}
