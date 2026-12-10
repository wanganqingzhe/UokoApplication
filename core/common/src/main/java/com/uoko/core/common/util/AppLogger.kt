package com.uoko.core.common.util

import android.util.Log

object AppLogger {
    private const val TAG_PREFIX = "Uoko"

    @Volatile
    var isDebugEnabled: Boolean = true

    fun d(tag: String, message: String) {
        if (isDebugEnabled) {
            Log.d("$TAG_PREFIX-$tag", message)
        }
    }

    fun i(tag: String, message: String) {
        if (isDebugEnabled) {
            Log.i("$TAG_PREFIX-$tag", message)
        }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (isDebugEnabled) {
            if (throwable != null) {
                Log.w("$TAG_PREFIX-$tag", message, throwable)
            } else {
                Log.w("$TAG_PREFIX-$tag", message)
            }
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$TAG_PREFIX-$tag", message, throwable)
        } else {
            Log.e("$TAG_PREFIX-$tag", message)
        }
    }
}
