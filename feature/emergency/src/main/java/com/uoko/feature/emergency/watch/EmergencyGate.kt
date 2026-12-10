package com.uoko.feature.emergency.watch

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.EmergencyConfig
import com.uoko.core.data.repository.EmergencyEvent
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.rule.EmergencyRuleEngine
import com.uoko.feature.emergency.rule.RiskAssessment
import com.uoko.feature.emergency.rule.RiskLevel
import com.uoko.feature.emergency.ui.EmergencyHomeActivity
import com.uoko.feature.emergency.ui.EmergencyLockActivity
import com.uoko.feature.emergency.ui.EmergencyLockGuards
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object EmergencyGate {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var lockJob: Job? = null

    private var lockedPackage: String? = null

    val isLocking: Boolean
        get() = lockJob?.isActive == true

    private var lockedAt = 0L

    private var noticeKey: String? = null

    private var evalPackage: String? = null
    private var evalAt = 0L

    fun onForeground(context: Context, foreground: String) {
        val app = context.applicationContext
        val config = ServiceLocator.init(app).emergency.current()

        if (!config.active || foreground !in config.protectedPackages) {
            rearm()
            return
        }

        if (lockJob?.isActive == true) return

        if (foreground == lockedPackage) return
        if (System.currentTimeMillis() - lockedAt < LOCK_COOLDOWN_MS) return

        val now = System.currentTimeMillis()
        if (foreground == evalPackage && now - evalAt < EVAL_INTERVAL_MS) return

        evalPackage = foreground
        evalAt = now
        lockJob = scope.launch { runCatching { evaluate(app, foreground, config) } }
    }

    fun shutdown() {
        lockJob?.cancel()
        lockJob = null
        rearm()
    }


    private fun rearm() {
        if (lockJob?.isActive == true) return
        lockedPackage = null
        noticeKey = null
        evalPackage = null
    }

    private suspend fun evaluate(app: Context, target: String, config: EmergencyConfig) {
        val assessment = EmergencyRuleEngine.evaluate(app, config, target)

        when {
            assessment.triggered -> {
                lockedPackage = target
                lockedAt = System.currentTimeMillis()
                lock(app, target, config, assessment)
            }

            assessment.level == RiskLevel.MEDIUM && !assessment.silent -> {
                val key = target + "|" + assessment.ruleId
                if (key == noticeKey) return
                noticeKey = key
                recordAssessment(app, target, assessment)
                notifyMedium(app, target, assessment)
            }

        }
    }

    private suspend fun lock(
        app: Context,
        target: String,
        config: EmergencyConfig,
        assessment: RiskAssessment
    ) {
        val label = EmergencyRuleEngine.packageLabel(app, target)
        val guard = EmergencyLockGuards.get(app)

        if (!guard.canShow) {
            showAlert(app, label, target, assessment)
            return
        }

        val eventId = System.currentTimeMillis()
        ServiceLocator.require().emergency.appendEvent(
            EmergencyEvent(
                id = eventId,
                triggeredAt = System.currentTimeMillis(),
                packageName = target,
                appLabel = label,
                riskLevel = assessment.level.name,
                evidence = assessment.evidence,
                ruleVersion = assessment.ruleVersion,
                lockSeconds = config.lockSeconds,
                released = false,
                releasedAt = 0L
            )
        )

        try {
            withContext(Dispatchers.Main) {
                guard.show(label, config.lockSeconds)
                delay(OVERLAY_SETTLE_MS)
                launchLock(app, label, target, eventId, assessment)
            }

            var remaining = config.lockSeconds
            while (remaining > 0 && scope.isActive) {
                delay(1_000L)
                remaining -= 1
                guard.update(remaining)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { guard.hide() }
        }
    }

    private fun launchLock(
        app: Context,
        label: String,
        target: String,
        eventId: Long,
        assessment: RiskAssessment
    ) {
        val intent = Intent(app, EmergencyLockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(AppActions.EXTRA_EMERGENCY_APP, label)
            putExtra(AppActions.EXTRA_EMERGENCY_PACKAGE, target)
            putExtra(AppActions.EXTRA_EMERGENCY_EVENT_ID, eventId)
            putExtra(AppActions.EXTRA_EMERGENCY_EVIDENCE, assessment.evidence)
            putExtra(AppActions.EXTRA_EMERGENCY_DETAIL, assessment.detail)
        }
        runCatching { app.startActivity(intent) }
            .onFailure { showAlert(app, label, target, assessment) }
    }

    private fun showAlert(
        app: Context,
        label: String,
        target: String,
        assessment: RiskAssessment
    ) {
        val open = PendingIntent.getActivity(
            app,
            1,
            Intent(app, EmergencyLockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(AppActions.EXTRA_EMERGENCY_APP, label)
                putExtra(AppActions.EXTRA_EMERGENCY_PACKAGE, target)
                putExtra(AppActions.EXTRA_EMERGENCY_EVIDENCE, assessment.evidence)
                putExtra(AppActions.EXTRA_EMERGENCY_DETAIL, assessment.detail)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(app, EmergencyWatchdog.CHANNEL_ALERT)
            .setSmallIcon(R.drawable.emg_ic_shield_filled)
            .setContentTitle(app.getString(R.string.emg_watch_alert_title, label))
            .setContentText(app.getString(R.string.emg_watch_alert_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
        runCatching {
            app.getSystemService(NotificationManager::class.java)
                ?.notify(EmergencyWatchdog.NOTIFICATION_ALERT, notification)
        }
    }


    private fun recordAssessment(app: Context, target: String, assessment: RiskAssessment) {
        val now = System.currentTimeMillis()
        ServiceLocator.require().emergency.appendEvent(
            EmergencyEvent(
                id = now,
                triggeredAt = now,
                packageName = target,
                appLabel = EmergencyRuleEngine.packageLabel(app, target),
                riskLevel = assessment.level.name,
                evidence = assessment.evidence,
                ruleVersion = assessment.ruleVersion,
                lockSeconds = 0,
                released = true,
                releasedAt = now
            )
        )
    }

    private fun notifyMedium(app: Context, target: String, assessment: RiskAssessment) {
        val label = EmergencyRuleEngine.packageLabel(app, target)
        val open = PendingIntent.getActivity(
            app,
            2,
            Intent(app, EmergencyHomeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(app, EmergencyWatchdog.CHANNEL_NOTICE)
            .setSmallIcon(R.drawable.emg_ic_shield)
            .setContentTitle(app.getString(R.string.emg_medium_title, label))
            .setContentText(assessment.evidence)
            .setStyle(NotificationCompat.BigTextStyle().bigText(assessment.detail))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        runCatching {
            app.getSystemService(NotificationManager::class.java)
                ?.notify(EmergencyWatchdog.NOTIFICATION_NOTICE, notification)
        }
    }

    private const val OVERLAY_SETTLE_MS = 150L

    private const val LOCK_COOLDOWN_MS = 3_000L

    private const val EVAL_INTERVAL_MS = 5_000L
}
