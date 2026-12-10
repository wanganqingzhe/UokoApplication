package com.uoko.feature.emergency.watch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.uoko.core.data.ServiceLocator

class EmergencyBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_USER_UNLOCKED,
            EmergencyWatchdog.ACTION_HEARTBEAT -> EmergencyWatchdog.sync(context)
        }
    }
}
