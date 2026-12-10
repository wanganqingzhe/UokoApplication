package com.uoko.core.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.uoko.core.data.crypto.CryptoBox
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

data class VaultEntry(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val addedAt: Long,
    val sizeBytes: Long
)

data class VaultLog(
    val at: Long,
    val action: String,
    val count: Int
)

class VaultRepository(context: Context) {

    private val appContext = context.applicationContext
    private val vaultDir = File(appContext.filesDir, DIR_VAULT)
    private val indexFile = File(vaultDir, FILE_INDEX)
    private val logFile = File(vaultDir, FILE_LOG)
    private val prefs = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun isAvailable(): Boolean = CryptoBox.isAvailable()

    fun isIntroDone(): Boolean = prefs.getBoolean(KEY_INTRO, false)

    fun markIntroDone() {
        prefs.edit().putBoolean(KEY_INTRO, true).apply()
    }

    fun entries(): List<VaultEntry> = runCatching {
        if (!indexFile.exists()) return emptyList()
        val text = CryptoBox.decryptText(indexFile.readBytes()) ?: return emptyList()
        if (text.isBlank()) return emptyList()
        text.lines().mapNotNull { line ->
            val parts = line.split(FIELD_SEP)
            if (parts.size < 5) return@mapNotNull null
            val id = parts[0]
            if (id.isBlank() || !File(vaultDir, "$id$BIN_SUFFIX").exists()) return@mapNotNull null
            VaultEntry(
                id = id,
                displayName = decode(parts[1]),
                mimeType = decode(parts[2]),
                addedAt = parts[3].toLongOrNull() ?: return@mapNotNull null,
                sizeBytes = parts[4].toLongOrNull() ?: return@mapNotNull null
            )
        }
    }.getOrDefault(emptyList())

    fun logs(): List<VaultLog> = runCatching {
        if (!logFile.exists()) return emptyList()
        val text = CryptoBox.decryptText(logFile.readBytes()) ?: return emptyList()
        if (text.isBlank()) return emptyList()
        text.lines().mapNotNull { line ->
            val parts = line.split(FIELD_SEP)
            if (parts.size < 3) return@mapNotNull null
            VaultLog(
                at = parts[0].toLongOrNull() ?: return@mapNotNull null,
                action = parts[1],
                count = parts[2].toIntOrNull() ?: 1
            )
        }
    }.getOrDefault(emptyList())

    fun addFromUri(uri: Uri, displayName: String, mimeType: String): VaultEntry? {
        if (!isAvailable()) return null
        val plain = readAll(uri) ?: return null
        val enc = CryptoBox.encrypt(plain) ?: return null
        vaultDir.mkdirs()
        val id = UUID.randomUUID().toString()
        File(vaultDir, "$id$BIN_SUFFIX").writeBytes(enc)
        val entry = VaultEntry(
            id = id,
            displayName = displayName.ifBlank { DEFAULT_NAME },
            mimeType = mimeType.ifBlank { DEFAULT_MIME },
            addedAt = System.currentTimeMillis(),
            sizeBytes = plain.size.toLong()
        )
        saveIndex(entries() + entry)
        appendLog(ACTION_ADD, 1)
        return entry
    }

    fun readDecrypted(id: String): ByteArray? {
        val file = File(vaultDir, "$id$BIN_SUFFIX")
        if (!file.exists()) return null
        return CryptoBox.decrypt(file.readBytes())
    }

    fun writePlainTo(id: String, targetUri: Uri): Boolean {
        val plain = readDecrypted(id) ?: return false
        return writeBytesTo(targetUri, plain)
    }

    fun remove(id: String): Boolean {
        val file = File(vaultDir, "$id$BIN_SUFFIX")
        val existed = file.exists()
        if (existed) file.delete()
        saveIndex(entries().filterNot { it.id == id })
        if (existed) appendLog(ACTION_REMOVE, 1)
        return existed
    }

    fun clearAll(): Int {
        val count = entries().size
        entries().forEach { File(vaultDir, "${it.id}$BIN_SUFFIX").delete() }
        saveIndex(emptyList())
        appendLog(ACTION_CLEAR, count)
        return count
    }

    fun exportTo(targetUri: Uri): Int {
        val items = entries().mapNotNull { entry -> readDecrypted(entry.id)?.let { entry to it } }
        if (items.isEmpty()) return 0
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.write(MAGIC)
            out.writeInt(items.size)
            items.forEach { (entry, data) ->
                out.writeUTF(entry.displayName)
                out.writeUTF(entry.mimeType)
                out.writeLong(entry.addedAt)
                out.writeInt(data.size)
                out.write(data)
            }
        }
        val enc = CryptoBox.encrypt(buffer.toByteArray()) ?: return -1
        if (!writeBytesTo(targetUri, enc)) return -1
        appendLog(ACTION_EXPORT, items.size)
        return items.size
    }

    fun importPackage(uri: Uri): Int {
        val blob = readAll(uri) ?: return -1
        val plain = CryptoBox.decrypt(blob) ?: return -1
        val added = runCatching {
            val input = DataInputStream(ByteArrayInputStream(plain))
            val magic = ByteArray(MAGIC.size).also { input.readFully(it) }
            check(magic.contentEquals(MAGIC)) { "unsupported package" }
            val count = input.readInt().coerceIn(0, MAX_IMPORT)
            val fresh = mutableListOf<VaultEntry>()
            repeat(count) {
                val name = input.readUTF()
                val mime = input.readUTF()
                val at = input.readLong()
                val len = input.readInt().coerceAtLeast(0)
                val data = ByteArray(len).also { input.readFully(it) }
                addEncrypted(name, mime, at, data)?.let { fresh.add(it) }
            }
            fresh
        }.getOrDefault(emptyList())
        if (added.isNotEmpty()) {
            saveIndex(entries() + added)
            appendLog(ACTION_IMPORT, added.size)
        }
        return if (added.isEmpty() && countOf(plain) > 0) -1 else added.size
    }


    private fun countOf(plain: ByteArray): Int = runCatching {
        val input = DataInputStream(ByteArrayInputStream(plain))
        val magic = ByteArray(MAGIC.size).also { input.readFully(it) }
        if (!magic.contentEquals(MAGIC)) 0 else input.readInt()
    }.getOrDefault(0)

    private fun addEncrypted(name: String, mime: String, at: Long, data: ByteArray): VaultEntry? {
        val enc = CryptoBox.encrypt(data) ?: return null
        vaultDir.mkdirs()
        val id = UUID.randomUUID().toString()
        File(vaultDir, "$id$BIN_SUFFIX").writeBytes(enc)
        return VaultEntry(
            id = id,
            displayName = name.ifBlank { DEFAULT_NAME },
            mimeType = mime.ifBlank { DEFAULT_MIME },
            addedAt = at,
            sizeBytes = data.size.toLong()
        )
    }

    private fun saveIndex(list: List<VaultEntry>) {
        vaultDir.mkdirs()
        val text = list.joinToString(RECORD_SEP) { entry ->
            listOf(
                entry.id,
                encode(entry.displayName),
                encode(entry.mimeType),
                entry.addedAt.toString(),
                entry.sizeBytes.toString()
            ).joinToString(FIELD_SEP)
        }
        val enc = CryptoBox.encryptText(text) ?: return
        indexFile.writeBytes(enc)
    }

    private fun appendLog(action: String, count: Int) {
        vaultDir.mkdirs()
        val next = (logs() + VaultLog(System.currentTimeMillis(), action, count)).takeLast(MAX_LOG)
        val text = next.joinToString(RECORD_SEP) { "${it.at}$FIELD_SEP${it.action}$FIELD_SEP${it.count}" }
        val enc = CryptoBox.encryptText(text) ?: return
        logFile.writeBytes(enc)
    }

    private fun readAll(uri: Uri): ByteArray? = runCatching {
        appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()

    private fun writeBytesTo(uri: Uri, bytes: ByteArray): Boolean {
        val out = runCatching { appContext.contentResolver.openOutputStream(uri) }.getOrNull()
            ?: return false
        return runCatching {
            out.use { it.write(bytes) }
            true
        }.getOrDefault(false)
    }

    private fun encode(value: String): String = Base64.encodeToString(
        value.toByteArray(Charsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_WRAP
    )

    private fun decode(value: String): String = runCatching {
        String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrDefault(value)

    private companion object {
        const val DIR_VAULT = "vault"
        const val FILE_INDEX = "index.bin"
        const val FILE_LOG = "log.bin"
        const val BIN_SUFFIX = ".bin"
        const val PREF_NAME = "lingmou_vault"
        const val KEY_INTRO = "intro_done"
        const val FIELD_SEP = "|"
        const val RECORD_SEP = "\n"
        const val DEFAULT_NAME = "未命名文件"
        const val DEFAULT_MIME = "application/octet-stream"
        const val MAX_LOG = 30
        const val MAX_IMPORT = 500
        const val ACTION_ADD = "ADD"
        const val ACTION_REMOVE = "REMOVE"
        const val ACTION_EXPORT = "EXPORT"
        const val ACTION_IMPORT = "IMPORT"
        const val ACTION_CLEAR = "CLEAR"
        val MAGIC = byteArrayOf(0x4C, 0x4D, 0x56, 0x31)
    }
}
