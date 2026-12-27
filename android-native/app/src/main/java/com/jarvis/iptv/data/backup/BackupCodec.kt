package com.jarvis.iptv.data.backup

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.settings.AppSettings
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BackupListEntry(
    val list: SavedList,
    val channels: List<Channel> = emptyList(),
    val groups: ProviderGroups = ProviderGroups(),
)

@Serializable
data class BackupPayload(
    val formatVersion: Int = 1,
    val createdAtMs: Long = 0L,
    val source: SourceConfig? = null,
    val channels: List<Channel> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val providerGroups: ProviderGroups = ProviderGroups(),
    val savedLists: List<BackupListEntry> = emptyList(),
    val hiddenGroups: ProviderGroups = ProviderGroups(),
    val history: List<WatchHistoryEntry> = emptyList(),
    val playbackPositions: List<PlaybackPositionEntry> = emptyList(),
    val settings: AppSettings? = null,
    val activeListIds: Set<String> = emptySet(),
    val currentListId: String? = null,
    val favoritesByList: Map<String, Set<String>> = emptyMap(),
    val hiddenGroupsByList: Map<String, ProviderGroups> = emptyMap(),
    val hiddenChannelsByList: Map<String, Set<String>> = emptyMap(),
    val customCategories: List<CustomCategory> = emptyList(),
)

class BackupException(message: String) : Exception(message)

object BackupCodec {
    const val MIN_PASSPHRASE = 4
    const val FORMAT_VERSION = 3
    private val MAGIC = "JRVB1".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: BackupPayload, passphrase: String): ByteArray {
        if (passphrase.length < MIN_PASSPHRASE) {
            throw BackupException("Passphrase must have at least $MIN_PASSPHRASE characters")
        }
        val plain = json.encodeToString(BackupPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        val encrypted = cipher.doFinal(plain)
        val result = MAGIC + salt + iv + encrypted
        if (result.size > MAX_BACKUP_BYTES) throw BackupException("Backup file is too large")
        return result
    }

    fun decode(bytes: ByteArray, passphrase: String): BackupPayload {
        if (bytes.size > MAX_BACKUP_BYTES) throw BackupException("Backup file is too large")
        val minimum = MAGIC.size + SALT_BYTES + IV_BYTES + 16
        if (bytes.size < minimum) throw BackupException("Invalid backup file")
        for (index in MAGIC.indices) {
            if (bytes[index] != MAGIC[index]) throw BackupException("Invalid backup file")
        }
        val saltStart = MAGIC.size
        val ivStart = saltStart + SALT_BYTES
        val dataStart = ivStart + IV_BYTES
        val salt = bytes.copyOfRange(saltStart, ivStart)
        val iv = bytes.copyOfRange(ivStart, dataStart)
        val ciphertext = bytes.copyOfRange(dataStart, bytes.size)
        val key = deriveKey(passphrase, salt)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(MAGIC)
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            throw BackupException("Wrong passphrase or corrupted backup")
        }
        return try {
            val payload = json.decodeFromString(BackupPayload.serializer(), plain.toString(Charsets.UTF_8))
            if (payload.formatVersion !in 1..FORMAT_VERSION) {
                throw BackupException("Unsupported backup content")
            }
            payload
        } catch (error: BackupException) {
            throw error
        } catch (_: Exception) {
            throw BackupException("Unsupported backup content")
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
