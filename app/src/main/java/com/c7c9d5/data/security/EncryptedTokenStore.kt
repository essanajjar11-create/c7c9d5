package com.c7c9d5.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

interface TokenStore {
    fun saveToken(alias: String, token: String)
    fun getToken(alias: String): String?
    fun removeToken(alias: String)
}

/**
 * Stores per-device Bearer tokens encrypted via Android Keystore (AES256-GCM / AES256-SIV)
 * with a fallback to MODE_PRIVATE SharedPreferences only if Keystore initialization fails
 * on non-standard ROMs.
 */
class EncryptedTokenStore(context: Context) : TokenStore {
    private val prefs: SharedPreferences = createPreferences(context.applicationContext)

    override fun saveToken(alias: String, token: String) {
        prefs.edit().putString(alias, token).apply()
    }

    override fun getToken(alias: String): String? = prefs.getString(alias, null)

    override fun removeToken(alias: String) {
        prefs.edit().remove(alias).apply()
    }

    companion object {
        private const val PREFS_NAME = "c7c9d5_secure_tokens"
        private const val FALLBACK_PREFS_NAME = "c7c9d5_tokens_fallback"

        private fun createPreferences(context: Context): SharedPreferences = try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }
}

class InMemoryTokenStore : TokenStore {
    private val map = LinkedHashMap<String, String>()
    override fun saveToken(alias: String, token: String) {
        synchronized(map) { map[alias] = token }
    }
    override fun getToken(alias: String): String? = synchronized(map) { map[alias] }
    override fun removeToken(alias: String) {
        synchronized(map) { map.remove(alias) }
    }
}
