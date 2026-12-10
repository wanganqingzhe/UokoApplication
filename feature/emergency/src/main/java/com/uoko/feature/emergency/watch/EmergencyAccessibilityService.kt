package com.uoko.feature.emergency.watch

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

class EmergencyAccessibilityService : AccessibilityService() {

    private var imePackages: Set<String>? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        imePackages = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (isNoise(pkg)) return

        runCatching { EmergencyGate.onForeground(this, pkg) }
    }

    override fun onInterrupt() = Unit

    private fun isNoise(pkg: String): Boolean {
        if (pkg == packageName) return true
        if (pkg == "android" || pkg == "com.android.systemui") return true
        return pkg in enabledImePackages()
    }

    private fun enabledImePackages(): Set<String> {
        imePackages?.let { return it }
        val set = runCatching {
            getSystemService(InputMethodManager::class.java)
                ?.enabledInputMethodList
                ?.mapNotNull { it.packageName }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())
        imePackages = set
        return set
    }
}
