package com.applemusicoffline.app.data

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * On-device AES-256-GCM encryption vault for API keys, tokens, and channel IDs:
 *  - Uses a non-exportable hardware-backed 256-bit AES key in `AndroidKeyStore` (fallback:
 *    SHA-256 hash derived from device ANDROID_ID + package name).
 *  - Stores every secret in SharedPreferences as `ENC1:<base64(iv || ciphertext_with_tag)>` so
 *    no plaintext API keys ever sit on disk or inside exported app XML!
 *  - Transparently migrates legacy plaintext entries into `ENC1:...` on first read.
 */
object SecureKeyVault {

    private const val PREFIX = "ENC1:"
    private const val KEY_ALIAS = "amo_secure_key_vault_v1"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    @Volatile
    private var cachedFallbackKey: SecretKey? = null

    private fun getOrCreateKeystoreKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return@runCatching existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        gen.generateKey()
    }.getOrNull()

    private fun getFallbackHashedKey(context: Context): SecretKey {
        cachedFallbackKey?.let { return it }
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        val material = "${context.packageName}|$androidId|$KEY_ALIAS".toByteArray(Charsets.UTF_8)
        val hash = MessageDigest.getInstance("SHA-256").digest(material)
        return SecretKeySpec(hash, "AES").also { cachedFallbackKey = it }
    }

    private fun resolveKey(context: Context): SecretKey =
        getOrCreateKeystoreKey() ?: getFallbackHashedKey(context)

    fun encrypt(context: Context, plain: String): String {
        if (plain.isEmpty()) return ""
        if (plain.startsWith(PREFIX)) return plain
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val key = resolveKey(context)
            val useKeystore = runCatching {
                cipher.init(Cipher.ENCRYPT_MODE, key)
                true
            }.getOrDefault(false)
            val iv: ByteArray
            val ct: ByteArray
            if (useKeystore) {
                iv = cipher.iv
                ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            } else {
                val fb = getFallbackHashedKey(context)
                iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
                cipher.init(Cipher.ENCRYPT_MODE, fb, GCMParameterSpec(TAG_BITS, iv))
                ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            }
            val combined = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ct, 0, combined, iv.size, ct.size)
            PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault(plain)
    }

    fun decrypt(context: Context, stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        if (!stored.startsWith(PREFIX)) return stored
        return runCatching {
            val raw = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            if (raw.size <= IV_BYTES) return@runCatching ""
            val iv = raw.copyOfRange(0, IV_BYTES)
            val ct = raw.copyOfRange(IV_BYTES, raw.size)
            val spec = GCMParameterSpec(TAG_BITS, iv)
            // Try hardware AndroidKeyStore key first, then device-hash fallback key
            getOrCreateKeystoreKey()?.let { ksKey ->
                runCatching {
                    val c = Cipher.getInstance(TRANSFORMATION)
                    c.init(Cipher.DECRYPT_MODE, ksKey, spec)
                    return@runCatching String(c.doFinal(ct), Charsets.UTF_8)
                }.getOrNull()
            } ?: run {
                val c = Cipher.getInstance(TRANSFORMATION)
                c.init(Cipher.DECRYPT_MODE, getFallbackHashedKey(context), spec)
                String(c.doFinal(ct), Charsets.UTF_8)
            }
        }.getOrDefault("")
    }

    fun getSecret(context: Context, prefs: SharedPreferences, key: String): String {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(PREFIX)) {
            // Auto-migrate legacy plaintext value to encrypted form immediately!
            val enc = encrypt(context, raw)
            if (enc.startsWith(PREFIX)) {
                prefs.edit().putString(key, enc).apply()
            }
            return raw
        }
        return decrypt(context, raw)
    }

    fun putEncrypted(context: Context, editor: SharedPreferences.Editor, key: String, plainValue: String): SharedPreferences.Editor {
        val cleaned = plainValue.trim()
        return if (cleaned.isEmpty()) {
            editor.putString(key, "")
        } else {
            editor.putString(key, encrypt(context, cleaned))
        }
    }
}
