package com.uoko.core.common.util

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object AsyncExecutor {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor: ExecutorService = Executors.newFixedThreadPool(
        Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    )

    fun runOnMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    fun <T> execute(
        backgroundTask: () -> T,
        onSuccess: (T) -> Unit,
        onError: ((Throwable) -> Unit)? = null
    ) {
        ioExecutor.execute {
            try {
                val result = backgroundTask()
                runOnMain { onSuccess(result) }
            } catch (t: Throwable) {
                AppLogger.e("AsyncExecutor", "Background task failed", t)
                runOnMain { onError?.invoke(t) }
            }
        }
    }
}
