package com.jarvis.iptv.data.tmdb

import com.jarvis.iptv.data.storage.Crypto
import com.jarvis.iptv.data.storage.KeyValueStore
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

interface TmdbKeyStore {
    fun load(): String?
    fun save(key: String)
    fun clear()
}

/**
 * Stores the user-provided TMDB credential encrypted with the Android Keystore
 * key (AES/GCM via [Crypto]) so no key ever lives in the APK.
 */
@OptIn(ExperimentalEncodingApi::class)
class EncryptedTmdbKeyStore(
    private val crypto: Crypto,
    private val prefs: KeyValueStore,
) : TmdbKeyStore {
    override fun load(): String? {
        val stored = prefs.get(PREF_KEY)?.takeIf { it.isNotBlank() } ?: return null
        return try {
            String(crypto.decrypt(Base64.decode(stored)), Charsets.UTF_8).ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    override fun save(key: String) {
        val encrypted = crypto.encrypt(key.toByteArray(Charsets.UTF_8))
        prefs.put(PREF_KEY, Base64.encode(encrypted))
    }

    override fun clear() {
        prefs.remove(PREF_KEY)
    }

    private companion object {
        const val PREF_KEY = "tmdb_api_key.v1"
    }
}
