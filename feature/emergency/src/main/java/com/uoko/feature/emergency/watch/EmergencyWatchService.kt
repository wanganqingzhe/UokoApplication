package com.uoko.feature.emergency.watch

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.repository.EmergencyConfig
import com.uoko.feature.emergency.R
import com.uoko.feature.emergency.rule.EmergencyRuleEngine
import com.uoko.feature.emergency.ui.EmergencyHomeActivity
import com.uoko.feature.emergency.ui.EmergencyLockGuards
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class EmergencyWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var notifiedCount = -1

    override fun onCreate() {
        super.onCreate()
        EmergencyWatchdog.ensureChannels(this)
        startAsForeground()
        mainHandler.postDelayed(tickLoop, POLL_INTERVAL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ServiceLocator.require().emergency.current().active) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(tickLoop)
        tickJob?.cancel()
        scope.cancel()
        mainHandler.post { EmergencyLockGuards.get(this).hide() }
        super.onDestroy()
    }


    private fun startAsForeground() {
        notifiedCount = ServiceLocator.require().emergency.current().protectedPackages.size
        val notification = buildServiceNotification()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, EmergencyWatchdog.NOTIFICATION_SERVICE, notification, type)
    }

    private fun refreshNotificationIfNeeded(config: EmergencyConfig) {
        val count = config.protectedPackages.size
        if (count == notifiedCount) return
        notifiedCount = count
        runCatching {
            getSystemService(NotificationManager::class.java)
                ?.notify(EmergencyWatchdog.NOTIFICATION_SERVICE, buildServiceNotification())
        }
    }

    private fun buildServiceNotification(): Notification {
        val config = ServiceLocator.require().emergency.current()
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, EmergencyHomeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, EmergencyWatchdog.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.emg_ic_shield)
            .setContentTitle(getString(R.string.emg_watch_notif_title))
            .setContentText(
                getString(R.string.emg_watch_notif_text, config.protectedPackages.size)
            )
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }


    private val tickLoop = object : Runnable {
        override fun run() {
            mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            if (tickJob?.isActive == true) return
            tickJob = scope.launch { runCatching { tick() } }
        }
    }

    private fun tick() {
        val config = ServiceLocator.require().emergency.current()
        if (!config.active) {
            stopSelf()
            return
        }

        refreshNotificationIfNeeded(config)

        val foreground = EmergencyRuleEngine.foregroundPackage(this, FOREGROUND_WINDOW_MS)
            ?: return

        if (foreground == packageName) return

        EmergencyGate.onForeground(this, foreground)
    }

    private companion object {
        const val POLL_INTERVAL_MS = 1_500L

        const val FOREGROUND_WINDOW_MS = 60_000L
    }
}
