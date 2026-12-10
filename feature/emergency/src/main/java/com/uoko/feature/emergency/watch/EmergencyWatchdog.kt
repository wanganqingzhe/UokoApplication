package com.uoko.feature.emergency.watch

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.uoko.core.data.ServiceLocator
import com.uoko.feature.emergency.R

object EmergencyWatchdog {

    const val CHANNEL_SERVICE = "emg_watch_service"
    const val CHANNEL_ALERT = "emg_watch_alert"

    const val CHANNEL_NOTICE = "emg_watch_notice"

    const val NOTIFICATION_SERVICE = 4101
    const val NOTIFICATION_ALERT = 4102
    const val NOTIFICATION_NOTICE = 4104

    const val REQUEST_POST_NOTIFICATIONS = 4103

    const val ACTION_HEARTBEAT = "com.uoko.action.EMG_HEARTBEAT"

    private const val HEARTBEAT_INTERVAL_MS = 15 * 60 * 1000L

    fun sync(context: Context) {
        val config = ServiceLocator.init(context).emergency.current()
        if (config.active) {
            start(context)
            scheduleHeartbeat(context)
        } else {
            stop(context)
            cancelHeartbeat(context)
        }
    }

    fun start(context: Context) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, EmergencyWatchService::class.java)
            )
        }
    }

    fun stop(context: Context) {
        EmergencyGate.shutdown()
        runCatching { context.stopService(Intent(context, EmergencyWatchService::class.java)) }
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val expected = ComponentName(context, EmergencyAccessibilityService::class.java)
        val raw = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull() ?: return false
        return raw.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        val component = ComponentName(context, EmergencyAccessibilityService::class.java)
        val detail = Intent(ACTION_ACCESSIBILITY_DETAILS)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, component)
        if (context !is Activity) detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (runCatching { context.startActivity(detail) }.isSuccess) return true

        val list = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        if (context !is Activity) list.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(list) }.isSuccess
    }

    private const val ACTION_ACCESSIBILITY_DETAILS =
        "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"

    fun scheduleHeartbeat(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + HEARTBEAT_INTERVAL_MS
        runCatching {
            manager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                heartbeatIntent(context)
            )
        }
    }

    fun cancelHeartbeat(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { manager.cancel(heartbeatIntent(context)) }
    }

    private fun heartbeatIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        1,
        Intent(context, EmergencyBootReceiver::class.java).setAction(ACTION_HEARTBEAT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val service = NotificationChannel(
            CHANNEL_SERVICE,
            context.getString(R.string.emg_watch_channel_service),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.emg_watch_channel_service_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val alert = NotificationChannel(
            CHANNEL_ALERT,
            context.getString(R.string.emg_watch_channel_alert),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.emg_watch_channel_alert_desc)
            enableVibration(true)
        }

        val notice = NotificationChannel(
            CHANNEL_NOTICE,
            context.getString(R.string.emg_watch_channel_notice),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.emg_watch_channel_notice_desc)
            setShowBadge(true)
            enableVibration(false)
            setSound(null, null)
        }

        manager.createNotificationChannels(listOf(service, alert, notice))
    }

    fun requestNotificationPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            activity, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        runCatching {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_POST_NOTIFICATIONS
            )
        }
    }
}
