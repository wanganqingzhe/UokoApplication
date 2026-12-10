package com.uoko.feature.home.ui

import com.uoko.core.data.model.ScanGate
import com.uoko.core.data.model.ScanState
import com.uoko.core.data.model.ScanStatus

data class HomeUiState(
    val loading: Boolean = true,
    val scan: ScanState = ScanState(),
    val mediaCount: Int = 0,
    val duplicateGroupCount: Int = 0,
    val appCount: Int = 0,
    val hasMediaPermission: Boolean = false,
    val lastIndexedAt: Long = 0L
) {

    val hasIndex: Boolean get() = mediaCount > 0

    val isScanning: Boolean get() = scan.status == ScanStatus.SCANNING

    val isPaused: Boolean get() = scan.status == ScanStatus.PAUSED

    val showProgress: Boolean get() = isScanning || isPaused

    val gated: Boolean
        get() = scan.gate != ScanGate.READY && scan.gate != ScanGate.NEEDS_PERMISSION

    val healthScore: Int
        get() = (if (hasIndex) 40 else 0) +
            (if (duplicateGroupCount <= 0) 35 else (35 - duplicateGroupCount * 5).coerceAtLeast(0)) +
            (if (hasMediaPermission) 25 else 0)
}
