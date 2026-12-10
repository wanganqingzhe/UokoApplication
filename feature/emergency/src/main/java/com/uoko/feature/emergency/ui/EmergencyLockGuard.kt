package com.uoko.feature.emergency.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.WindowManager
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.databinding.EmgLockGuardBinding

internal class EmergencyLockGuard(context: Context) {

    private val appContext: Context = context.applicationContext

    private val windowManager: WindowManager? =
        appContext.getSystemService(WindowManager::class.java)

    private var binding: EmgLockGuardBinding? = null

    val canShow: Boolean
        get() = windowManager != null && Settings.canDrawOverlays(appContext)

    val showing: Boolean
        get() = binding != null

    fun show(appLabel: String, remainingSeconds: Int) {
        if (!canShow || binding != null) return

        val inflated = EmgLockGuardBinding.inflate(LayoutInflater.from(appContext))
        inflated.tvGuardApp.text = appContext.getString(R.string.emg_guard_app, appLabel)
        inflated.tvGuardCountdown.text = EmergencyFormat.countdown(remainingSeconds)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            title = appContext.getString(R.string.emg_guard_window_title)
        }

        val added = runCatching { windowManager?.addView(inflated.root, params) }.isSuccess
        if (added) binding = inflated
    }

    fun update(remainingSeconds: Int) {
        binding?.tvGuardCountdown?.text = EmergencyFormat.countdown(remainingSeconds)
    }

    fun hide() {
        val current = binding ?: return
        binding = null
        runCatching { windowManager?.removeViewImmediate(current.root) }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
}

internal object EmergencyLockGuards {

    @Volatile
    private var instance: EmergencyLockGuard? = null

    fun get(context: Context): EmergencyLockGuard =
        instance ?: synchronized(this) {
            instance ?: EmergencyLockGuard(context).also { instance = it }
        }
}
