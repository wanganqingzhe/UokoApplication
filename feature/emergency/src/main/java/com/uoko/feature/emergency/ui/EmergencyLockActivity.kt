package com.uoko.feature.emergency.ui

import android.app.ActivityManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.EmergencyEvent
import com.uoko.core.data.repository.EmergencyRuleBook
import com.uoko.core.ui.widget.AppToast
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.databinding.ActivityEmergencyLockBinding
import com.uoko.feature.emergency.watch.EmergencyGate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class EmergencyLockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmergencyLockBinding
    private val repository by lazy { ServiceLocator.require().emergency }

    private var totalSeconds = EmergencyRuleBook.DEFAULT_LOCK_SECONDS
    private var remainingSeconds = EmergencyRuleBook.DEFAULT_LOCK_SECONDS
    private var countdownJob: Job? = null
    private var barGuardJob: Job? = null
    private var eventId = 0L
    private var released = false

    private var appLabel = "支付应用"
    private var evidence = "高风险链接特征匹配"
    private var detail = ""
    private var demo = false
    private var triggerPackage = ""

    private var providedEventId = 0L

    private var restoredRemaining = 0

    private var relaunching = false

    private var windowed = false

    private var windowedSamples = 0

    private val guard by lazy { EmergencyLockGuards.get(this) }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val restoreLock = Runnable { bringLockBackToFront() }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityEmergencyLockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        readArguments()
        applyLockWindow()
        hideSystemBars()
        excludeSystemGestures()
        startBarGuard()

        totalSeconds = repository.current().lockSeconds
            .coerceIn(EmergencyRuleBook.MIN_LOCK_SECONDS, EmergencyRuleBook.MAX_LOCK_SECONDS)
        remainingSeconds = if (restoredRemaining in 1 until totalSeconds) {
            restoredRemaining
        } else {
            totalSeconds
        }

        bindCopy()
        ensureEvent()
        updateCountdownUi()
        startCountdown()
    }

    override fun onResume() {
        super.onResume()
        if (isWindowedNow()) {
            windowed = true
            guard.show(appLabel, remainingSeconds)
            guard.update(remainingSeconds)
        } else {
            windowed = false
            guard.hide()
            resetRelaunchQuota()
        }
        mainHandler.removeCallbacks(restoreLock)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (released) return
        if (hasFocus) {
            mainHandler.removeCallbacks(restoreLock)
        }
        hideSystemBars()
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (!isInMultiWindowMode || released || relaunching) return
        onWindowedDetected()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        scheduleRestoreLock()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (released || relaunching || windowed) return
        if (isWindowedNow()) onWindowedDetected()
    }

    override fun onPause() {
        super.onPause()
        if (!released && !isFinishing && !relaunching) {
            guard.show(appLabel, remainingSeconds)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!released && !isFinishing && !relaunching) {
            guard.show(appLabel, remainingSeconds)
            scheduleRestoreLock()
        }
    }

    override fun onDestroy() {
        countdownJob?.cancel()
        countdownJob = null
        barGuardJob?.cancel()
        barGuardJob = null
        mainHandler.removeCallbacks(restoreLock)
        if (!relaunching && !EmergencyGate.isLocking) guard.hide()
        super.onDestroy()
    }


    private fun readArguments() {
        appLabel = intent.getStringExtra(AppActions.EXTRA_EMERGENCY_APP) ?: "支付应用"
        evidence = intent.getStringExtra(AppActions.EXTRA_EMERGENCY_EVIDENCE)
            ?: "高风险链接特征匹配"
        detail = intent.getStringExtra(AppActions.EXTRA_EMERGENCY_DETAIL).orEmpty()
        demo = intent.getBooleanExtra(AppActions.EXTRA_EMERGENCY_DEMO, false)
        triggerPackage = intent.getStringExtra(AppActions.EXTRA_EMERGENCY_PACKAGE).orEmpty()
        providedEventId = intent.getLongExtra(AppActions.EXTRA_EMERGENCY_EVENT_ID, 0L)
        restoredRemaining = intent.getIntExtra(EXTRA_RESTORE_REMAINING, 0)
    }

    private fun applyLockWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val barsVisible = insets.isVisible(WindowInsetsCompat.Type.statusBars()) ||
                insets.isVisible(WindowInsetsCompat.Type.navigationBars())
            if (barsVisible && !released) window.decorView.post { hideSystemBars() }
            insets
        }

        onBackPressedDispatcher.addCallback(this, backCallback)

        binding.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (released || relaunching || windowed) return@addOnLayoutChangeListener
            window.decorView.post {
                if (!released && !relaunching && !windowed && isWindowedNow()) {
                    onWindowedDetected()
                }
            }
        }
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun excludeSystemGestures() {
        val root = window.decorView
        root.post {
            val width = root.width
            val height = root.height
            if (width > 0 && height > 0) {
                ViewCompat.setSystemGestureExclusionRects(
                    root,
                    listOf(Rect(0, 0, width, height))
                )
            }
        }
    }

    private fun startBarGuard() {
        barGuardJob = lifecycleScope.launch {
            while (isActive) {
                delay(BAR_GUARD_INTERVAL_MS)
                if (released) break

                val insets = ViewCompat.getRootWindowInsets(window.decorView)
                if (insets != null &&
                    (insets.isVisible(WindowInsetsCompat.Type.statusBars()) ||
                        insets.isVisible(WindowInsetsCompat.Type.navigationBars()))
                ) {
                    hideSystemBars()
                }

                if (isWindowedNow()) {
                    if (++windowedSamples >= WINDOWED_CONFIRM_SAMPLES) onWindowedDetected()
                } else {
                    windowedSamples = 0
                    if (windowed && !relaunching && hasWindowFocus()) {
                        windowed = false
                        guard.hide()
                        resetRelaunchQuota()
                    }
                }
            }
        }
    }

    private fun onWindowedDetected() {
        if (released || relaunching) return
        android.util.Log.i("EmgLock", "windowed detected, guard=${guard.showing} relaunching=$relaunching")
        if (!windowed) {
            windowed = true
            guard.show(appLabel, remainingSeconds)
            guard.update(remainingSeconds)
        }
        relaunchFullscreen()
    }


    private fun resetRelaunchQuota() {
        relaunchCount = 0
        relaunchWindowStart = 0L
    }

    private fun isWindowedNow(): Boolean {
        val slack = (WINDOW_SLACK_DP * resources.displayMetrics.density).toInt()
        val current = windowBounds()
        val max = maxWindowBounds()
        val diffW = max.width() - current.width()
        val diffH = max.height() - current.height()
        if (diffW > 0 || diffH > 0) {
            android.util.Log.i(
                "EmgLock",
                "bounds current=$current max=$max diffW=$diffW diffH=$diffH slack=$slack"
            )
        }
        return diffW > slack || diffH > slack
    }

    private fun windowBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        } else {
            Rect(0, 0, window.decorView.width, window.decorView.height)
        }

    private fun maxWindowBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        } else {
            val metrics = resources.displayMetrics
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }


    private fun scheduleRestoreLock() {
        if (released || isFinishing) return
        val power = getSystemService(PowerManager::class.java)
        if (power != null && !power.isInteractive) return
        mainHandler.removeCallbacks(restoreLock)
        mainHandler.postDelayed(restoreLock, RESTORE_DELAY_MS)
    }

    private fun bringLockBackToFront() {
        if (released || isFinishing || isDestroyed) return
        val manager = getSystemService(ActivityManager::class.java)
        if (manager != null) {
            runCatching {
                manager.moveTaskToFront(taskId, ActivityManager.MOVE_TASK_NO_USER_ACTION)
            }
        }
        runCatching {
            startActivity(
                Intent(this, EmergencyLockActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        }
    }

    private fun relaunchFullscreen() {
        if (released || relaunching || isFinishing || isDestroyed) return

        val now = System.currentTimeMillis()
        if (now - relaunchWindowStart > RELAUNCH_WINDOW_MS) {
            relaunchWindowStart = now
            relaunchCount = 0
        }
        if (relaunchCount >= MAX_RELAUNCH) {
            guard.show(appLabel, remainingSeconds)
            guard.update(remainingSeconds)
            return
        }
        relaunchCount++
        relaunching = true
        android.util.Log.i("EmgLock", "relaunch fullscreen #$relaunchCount remaining=$remainingSeconds")

        guard.show(appLabel, remainingSeconds)

        val next = Intent(this, EmergencyLockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(AppActions.EXTRA_EMERGENCY_APP, appLabel)
            putExtra(AppActions.EXTRA_EMERGENCY_PACKAGE, triggerPackage)
            putExtra(AppActions.EXTRA_EMERGENCY_EVENT_ID, eventId)
            putExtra(AppActions.EXTRA_EMERGENCY_EVIDENCE, evidence)
            putExtra(AppActions.EXTRA_EMERGENCY_DETAIL, detail)
            putExtra(AppActions.EXTRA_EMERGENCY_DEMO, demo)
            putExtra(EXTRA_RESTORE_REMAINING, remainingSeconds)
        }

        finishAndRemoveTask()
        mainHandler.postDelayed({
            runCatching { applicationContext.startActivity(next) }
                .onFailure { guard.show(appLabel, remainingSeconds) }
        }, RELAUNCH_DELAY_MS)
    }


    private fun bindCopy() {
        binding.tvLockTitle.setText(R.string.emg_lock_heading)
        binding.tvLockEvidence.text = getString(
            R.string.emg_lock_rule_line,
            evidence,
            EmergencyRuleBook.VERSION
        )
        binding.tvLockReason.text = when {
            demo -> getString(R.string.emg_preview_lock_note) +
                "本次没有真实风险，也不会代替你处理任何交易。"

            detail.isNotBlank() -> detail
            else -> getString(R.string.emg_lock_why_note)
        }
        binding.tvLockFooter.setText(R.string.emg_lock_footer)
    }


    private fun updateCountdownUi() {
        binding.tvCountdown.text = EmergencyFormat.countdown(remainingSeconds)
        guard.update(remainingSeconds)
        val ratio = if (totalSeconds <= 0) 0f else remainingSeconds.toFloat() / totalSeconds
        binding.ringCountdown.progress = ratio
        binding.viewProgress.scaleX = ratio.coerceIn(0f, 1f)
    }

    private fun startCountdown() {
        countdownJob = lifecycleScope.launch {
            while (isActive && remainingSeconds > 0) {
                delay(1_000L)
                remainingSeconds = (remainingSeconds - 1).coerceAtLeast(0)
                updateCountdownUi()
            }
            if (isActive) release()
        }
    }

    private fun ensureEvent() {
        if (providedEventId > 0L) {
            eventId = providedEventId
            return
        }
        eventId = System.currentTimeMillis()
        repository.appendEvent(
            EmergencyEvent(
                id = eventId,
                triggeredAt = System.currentTimeMillis(),
                packageName = triggerPackage,
                appLabel = appLabel,
                riskLevel = if (demo) "PREVIEW" else "HIGH",
                evidence = evidence,
                ruleVersion = EmergencyRuleBook.VERSION,
                lockSeconds = totalSeconds,
                released = false,
                releasedAt = 0L,
                demo = demo
            )
        )
    }

    private fun release() {
        if (released) return
        released = true
        guard.hide()

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())

        repository.markReleased(eventId, System.currentTimeMillis())

        binding.tvLockFooter.setText(R.string.emg_lock_release_note)
        binding.ringCountdown.progress = 0f
        binding.viewProgress.scaleX = 0f
        AppToast.show(this, R.string.emg_lock_toast_released)

        lifecycleScope.launch {
            delay(900L)
            finish()
        }
    }

    private companion object {
        const val BAR_GUARD_INTERVAL_MS = 250L

        const val RESTORE_DELAY_MS = 150L

        const val EXTRA_RESTORE_REMAINING = "com.uoko.extra.EMG_LOCK_REMAINING"

        const val RELAUNCH_DELAY_MS = 120L

        const val MAX_RELAUNCH = 2

        const val RELAUNCH_WINDOW_MS = 60_000L

        const val WINDOW_SLACK_DP = 32

        const val WINDOWED_CONFIRM_SAMPLES = 2

        var relaunchCount = 0
        var relaunchWindowStart = 0L
    }
}
