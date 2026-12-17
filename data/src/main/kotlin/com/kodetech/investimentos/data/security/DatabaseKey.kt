package com.kodetech.investimentos.data.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * INV-BR-05: a random 256-bit database key, stored only wrapped (AES-256-GCM) by an Android Keystore key.
 * The wrapped blob lives in noBackupFilesDir. Never log the key (INV-R6).
 */
class DatabaseKey(private val context: Context) {
    private val file get() = File(context.noBackupFilesDir, "db.key")

    fun getOrCreate(): ByteArray {
        if (file.exists()) return unwrap(file.readBytes())
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        file.writeBytes(wrap(key))
        return key
    }

    /** INV-BR-55: forget the key (the database becomes unreadable). */
    fun destroy() {
        file.delete()
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS)
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        fun gen(strongBox: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .apply { if (strongBox && Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
        }
        // StrongBox is optional hardware; fall back to the TEE-backed Keystore
        // the exception class only exists from API 28, so it must not be referenced below that
        return if (Build.VERSION.SDK_INT >= 28) try { gen(strongBox = true) } catch (_: StrongBoxUnavailableException) { gen(strongBox = false) }
        else gen(strongBox = false)
    }

    private fun wrap(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, wrappingKey()) }
        return byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(plain)
    }

    private fun unwrap(blob: ByteArray): ByteArray {
        val ivLen = blob[0].toInt()
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, blob, 1, ivLen))
        return c.doFinal(blob, 1 + ivLen, blob.size - 1 - ivLen)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "inv_db_wrap"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
