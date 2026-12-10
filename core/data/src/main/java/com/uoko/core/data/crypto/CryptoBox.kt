package com.uoko.core.data.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object CryptoBox {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "lingmou_local_data_key"
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128

    fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun isAvailable(): Boolean = runCatching {
        val ks = keyStore()
        if (!ks.containsAlias(KEY_ALIAS)) generateKey()
        true
    }.getOrDefault(false)

    fun encrypt(plain: ByteArray): ByteArray? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        iv + body
    }.getOrNull()

    fun decrypt(payload: ByteArray): ByteArray? = runCatching {
        if (payload.size <= IV_SIZE) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(TAG_BITS, payload.copyOfRange(0, IV_SIZE))
        )
        cipher.doFinal(payload.copyOfRange(IV_SIZE, payload.size))
    }.getOrNull()

    fun encryptText(text: String): ByteArray? = encrypt(text.toByteArray(Charsets.UTF_8))

    fun decryptText(payload: ByteArray): String? =
        decrypt(payload)?.toString(Charsets.UTF_8)

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun secretKey(): SecretKey {
        val ks = keyStore()
        if (!ks.containsAlias(KEY_ALIAS)) generateKey()
        return (ks.getKey(KEY_ALIAS, null) as? SecretKey)
            ?: error("Keystore 中的本机数据密钥不可用")
    }

    private fun generateKey() {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        generator.generateKey()
    }
}
