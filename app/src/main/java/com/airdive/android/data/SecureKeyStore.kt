package com.airdive.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.airdive.android.model.ApiKeysState
import com.airdive.android.model.ProviderKind
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureKeyStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAllKeys(): ApiKeysState {
        return ApiKeysState(
            openAiApiKey = getKey(ProviderKind.OPENAI),
            geminiApiKey = getKey(ProviderKind.GEMINI),
            claudeApiKey = getKey(ProviderKind.CLAUDE)
        )
    }

    fun saveKey(provider: ProviderKind, rawKey: String) {
        if (provider == ProviderKind.DEMO) return
        val prefKey = keyPrefName(provider)
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(prefKey).apply()
            return
        }
        val encrypted = encrypt(trimmed)
        prefs.edit().putString(prefKey, encrypted).apply()
    }

    fun getKey(provider: ProviderKind): String {
        if (provider == ProviderKind.DEMO) return ""
        val stored = prefs.getString(keyPrefName(provider), null) ?: return ""
        return decrypt(stored)
    }

    private fun keyPrefName(provider: ProviderKind): String = "enc_key_${provider.name.lowercase()}"

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            PREFIX_GCM + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse {
            ""
        }
    }

    private fun decrypt(encoded: String): String {
        if (!encoded.startsWith(PREFIX_GCM)) return ""
        return runCatching {
            val raw = Base64.decode(encoded.removePrefix(PREFIX_GCM), Base64.NO_WRAP)
            if (raw.size <= GCM_IV_LENGTH) return ""
            val iv = raw.copyOfRange(0, GCM_IV_LENGTH)
            val ciphertext = raw.copyOfRange(GCM_IV_LENGTH, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrElse {
            ""
        }
    }

    companion object {
        private const val PREFS_NAME = "airdive_keystore_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "airdive_api_key_aes_gcm"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val PREFIX_GCM = "v1:"
    }
}
