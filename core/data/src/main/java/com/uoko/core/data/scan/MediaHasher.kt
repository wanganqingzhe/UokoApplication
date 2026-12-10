package com.uoko.core.data.scan

import android.content.Context
import android.net.Uri
import com.uoko.core.common.util.AppLogger
import java.security.MessageDigest

object MediaHasher {

    private const val TAG = "MediaHasher"
    private const val BUFFER_SIZE = 64 * 1024

    const val MAX_HASH_BYTES = 300L * 1024 * 1024

    fun md5(context: Context, uri: Uri, sizeBytes: Long): String? {
        if (sizeBytes > MAX_HASH_BYTES) return null
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val digest = MessageDigest.getInstance("MD5")
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }.onFailure { AppLogger.w(TAG, "hash failed for $uri", it) }.getOrNull()
    }
}
