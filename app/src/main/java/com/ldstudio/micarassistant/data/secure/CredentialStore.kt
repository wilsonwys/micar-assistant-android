package com.ldstudio.micarassistant.data.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.ldstudio.micarassistant.data.remote.XiaomiAuth
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 小米凭据加密存储：Android Keystore AES-GCM，密文只落本地 SharedPreferences。
 * 不使用系统备份（Manifest 已关闭 allowBackup）。
 */
class CredentialStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("micar_secure", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun save(auth: XiaomiAuth) {
        val plain = json.encodeToString(XiaomiAuth.serializer(), auth).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        val blob = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        prefs.edit().putString(KEY_AUTH, blob).apply()
    }

    fun load(): XiaomiAuth? {
        val blob = prefs.getString(KEY_AUTH, null) ?: return null
        return runCatching {
            val parts = blob.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(ct)
            json.decodeFromString(XiaomiAuth.serializer(), String(plain, Charsets.UTF_8))
        }.getOrNull()
    }

    fun clear() {
        prefs.edit().remove(KEY_AUTH).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (ks.containsAlias(ALIAS)) {
            return ks.getKey(ALIAS, null) as SecretKey
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    companion object {
        private const val ALIAS = "micar_auth_key"
        private const val KEY_AUTH = "xiaomi_auth_v1"
    }
}
