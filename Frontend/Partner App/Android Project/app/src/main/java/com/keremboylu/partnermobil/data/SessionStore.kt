package com.keremboylu.partnermobil.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.Serializable
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class StoredSession(val sessionToken: String, val expiresAtUtc: String, val email: String? = null)

/**
 * Keeps the session token encrypted with an Android Keystore AES key.
 * Only ciphertext reaches SharedPreferences. Never log the token.
 */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("partner_session", Context.MODE_PRIVATE)

    fun load(): StoredSession? = runCatching {
        val payload = prefs.getString(KEY_DATA, null) ?: return null
        val iv = Base64.decode(prefs.getString(KEY_IV, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(Base64.decode(payload, Base64.NO_WRAP)).toString(Charsets.UTF_8)
        PartnerJson.decodeFromString<StoredSession>(plain)
    }.getOrNull()

    fun store(session: StoredSession) {
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val data = cipher.doFinal(PartnerJson.encodeToString(StoredSession.serializer(), session).toByteArray())
            prefs.edit()
                .putString(KEY_DATA, Base64.encodeToString(data, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
        }
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ALIAS = "partner_session_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_DATA = "data"
        const val KEY_IV = "iv"
    }
}
