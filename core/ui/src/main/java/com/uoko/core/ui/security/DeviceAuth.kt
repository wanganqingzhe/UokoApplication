package com.uoko.core.ui.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

object DeviceAuth {

    enum class Availability {
        AVAILABLE,

        NO_LOCK,

        LEGACY_ONLY
    }

    fun availability(context: Context): Availability {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
            ?: return Availability.NO_LOCK
        if (!keyguard.isDeviceSecure) return Availability.NO_LOCK
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Availability.AVAILABLE
        } else {
            Availability.LEGACY_ONLY
        }
    }

    fun authenticate(
        activity: Activity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFailure: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onUnavailable()
            return
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                onFailure()
            }
        }

        runCatching {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }

            @Suppress("DEPRECATION")
            builder.build().authenticate(
                CancellationSignal(),
                ContextCompat.getMainExecutor(activity),
                callback
            )
        }.onFailure { onUnavailable() }
    }

    fun legacyIntent(context: Context, title: String, subtitle: String): Intent? {
        val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return null
        if (!keyguard.isDeviceSecure) return null
        @Suppress("DEPRECATION")
        return keyguard.createConfirmDeviceCredentialIntent(title, subtitle)
    }
}
