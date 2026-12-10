package com.uoko.core.data.repository

import android.content.Context
import android.os.StatFs
import com.uoko.core.data.model.StorageOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class StorageRepository(context: Context) {

    private val appContext: Context = context.applicationContext

    suspend fun overview(): StorageOverview = withContext(Dispatchers.IO) {
        runCatching {
            val stat = StatFs(appContext.filesDir.absolutePath)
            StorageOverview(
                totalBytes = stat.totalBytes,
                freeBytes = stat.availableBytes
            )
        }.getOrDefault(StorageOverview())
    }
}
