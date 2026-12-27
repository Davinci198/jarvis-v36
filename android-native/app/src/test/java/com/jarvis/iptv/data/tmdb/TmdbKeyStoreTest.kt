package com.jarvis.iptv.data.tmdb

import com.jarvis.iptv.data.storage.Crypto
import com.jarvis.iptv.data.storage.KeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbKeyStoreTest {
    private class FakeCrypto : Crypto {
        override fun encrypt(plain: ByteArray): ByteArray =
            ByteArray(plain.size) { i -> (plain[i].toInt() xor 0x5A).toByte() }

        override fun decrypt(cipher: ByteArray): ByteArray =
            ByteArray(cipher.size) { i -> (cipher[i].toInt() xor 0x5A).toByte() }
    }

    private class MapKeyValueStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    @Test
    fun savesEncryptedAndLoadsPlainKey() {
        val prefs = MapKeyValueStore()
        val store = EncryptedTmdbKeyStore(FakeCrypto(), prefs)
        assertNull(store.load())

        val key = "0123456789abcdef0123456789abcdef"
        store.save(key)
        assertEquals(key, store.load())
        assertEquals(1, prefs.values.size)
        val stored = prefs.values.values.single()
        assertFalse(stored.contains(key))
        assertTrue(stored.isNotBlank())
    }

    @Test
    fun clearRemovesStoredKey() {
        val prefs = MapKeyValueStore()
        val store = EncryptedTmdbKeyStore(FakeCrypto(), prefs)
        store.save("0123456789abcdef0123456789abcdef")
        store.clear()
        assertNull(store.load())
        assertTrue(prefs.values.isEmpty())
    }

    @Test
    fun corruptedPayloadReturnsNullInsteadOfCrashing() {
        val prefs = MapKeyValueStore()
        val store = EncryptedTmdbKeyStore(FakeCrypto(), prefs)
        prefs.put("tmdb_api_key.v1", "%%%not-base64%%%")
        assertNull(store.load())
    }

    @Test
    fun laterSaveOverwritesPreviousKey() {
        val prefs = MapKeyValueStore()
        val store = EncryptedTmdbKeyStore(FakeCrypto(), prefs)
        val first = "0123456789abcdef0123456789abcdef"
        val second = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiJ0ZXN0In0.signaturelongenough123456"
        store.save(first)
        store.save(second)
        assertEquals(second, store.load())
        assertEquals(1, prefs.values.size)
    }
}
