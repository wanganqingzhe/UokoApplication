package com.uoko.core.common.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

object PermissionUtils {

    fun getMediaReadPermissions(
        includeImages: Boolean = true,
        includeVideos: Boolean = true
    ): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            buildList {
                if (includeImages) add(Manifest.permission.READ_MEDIA_IMAGES)
                if (includeVideos) add(Manifest.permission.READ_MEDIA_VIDEO)
            }.toTypedArray()
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasMediaReadPermission(
        context: Context,
        includeImages: Boolean = true,
        includeVideos: Boolean = true
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasPartialAccess = isPermissionGranted(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            if (hasPartialAccess) return true
        }
        val required = getMediaReadPermissions(includeImages, includeVideos)
        return required.all { isPermissionGranted(context, it) }
    }

    fun isPermissionGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
