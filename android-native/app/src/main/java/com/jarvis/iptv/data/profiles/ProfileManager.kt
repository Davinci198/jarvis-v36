package com.jarvis.iptv.data.profiles

import com.jarvis.iptv.data.settings.ParentalControl
import com.jarvis.iptv.data.storage.KeyValueStore
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class AppProfile(
    val id: String,
    val name: String,
    val pinHash: String? = null,
)

@Serializable
private data class ProfilesEnvelope(
    val profiles: List<AppProfile> = listOf(ProfileManager.defaultProfile()),
    val activeId: String = ProfileManager.DEFAULT_PROFILE_ID,
)

/**
 * Stores the list of local profiles and which one is active. Profile data (settings,
 * favorites, history, hidden items, custom categories, active providers) is isolated by
 * namespacing storage keys with the active profile id; playlists/sources stay shared.
 * The default profile uses the legacy unscoped keys so existing installs keep their data.
 */
class ProfileManager(
    private val store: KeyValueStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var profilesState: List<AppProfile>
    private var activeIdState: String

    init {
        val loaded = load()
        profilesState = loaded.first
        activeIdState = loaded.second
    }

    @Synchronized
    fun profiles(): List<AppProfile> = profilesState.toList()

    @Synchronized
    fun activeProfileId(): String = activeIdState

    @Synchronized
    fun activeProfile(): AppProfile =
        profilesState.firstOrNull { it.id == activeIdState } ?: defaultProfile()

    /**
     * Returns null for the default profile (legacy keys) and the profile id for extra
     * profiles, used to suffix profile-scoped storage keys.
     */
    fun storageScope(): String? =
        activeProfileId().takeIf { it != DEFAULT_PROFILE_ID }

    @Synchronized
    fun switchTo(profileId: String): Boolean {
        if (profilesState.none { it.id == profileId }) return false
        if (activeIdState == profileId) return true
        activeIdState = profileId
        persist()
        return true
    }

    @Synchronized
    fun addProfile(rawName: String): Result<AppProfile> {
        if (profilesState.size >= MAX_PROFILES) {
            return Result.failure(IllegalStateException("Too many profiles"))
        }
        val name = validateName(rawName) ?: return Result.failure(IllegalArgumentException("Invalid name"))
        if (profilesState.any { it.name.equals(name, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("Duplicate profile name"))
        }
        val profile = AppProfile(
            id = "p-" + UUID.randomUUID().toString().replace("-", "").take(10),
            name = name,
        )
        profilesState = profilesState + profile
        persist()
        return Result.success(profile)
    }

    @Synchronized
    fun renameProfile(profileId: String, rawName: String): Result<Unit> {
        if (profilesState.none { it.id == profileId }) {
            return Result.failure(IllegalArgumentException("Unknown profile"))
        }
        val name = validateName(rawName) ?: return Result.failure(IllegalArgumentException("Invalid name"))
        if (profilesState.any { it.id != profileId && it.name.equals(name, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("Duplicate profile name"))
        }
        profilesState = profilesState.map { profile ->
            if (profile.id == profileId) profile.copy(name = name) else profile
        }
        persist()
        return Result.success(Unit)
    }

    /** Sets a 4-digit profile PIN (hashed) or clears it when [pin] is null/blank. */
    @Synchronized
    fun setPin(profileId: String, pin: String?): Boolean {
        if (profilesState.none { it.id == profileId }) return false
        val normalized = pin?.trim()?.takeIf { it.isNotEmpty() }
        val hash = if (normalized == null) {
            null
        } else {
            if (!ParentalControl.isValidPin(normalized)) return false
            ParentalControl.hashPin(normalized)
        }
        profilesState = profilesState.map { profile ->
            if (profile.id == profileId) profile.copy(pinHash = hash) else profile
        }
        persist()
        return true
    }

    @Synchronized
    fun isProtected(profileId: String): Boolean =
        profilesState.firstOrNull { it.id == profileId }?.pinHash?.isNotBlank() == true

    @Synchronized
    fun verifyPin(profileId: String, pin: String): Boolean {
        val storedHash = profilesState.firstOrNull { it.id == profileId }?.pinHash ?: return false
        return ParentalControl.verifyPin(pin, storedHash)
    }

    @Synchronized
    fun deleteProfile(profileId: String): Result<Unit> {
        if (profileId == DEFAULT_PROFILE_ID) {
            return Result.failure(IllegalArgumentException("The default profile cannot be deleted"))
        }
        if (profilesState.none { it.id == profileId }) {
            return Result.failure(IllegalArgumentException("Unknown profile"))
        }
        profilesState = profilesState.filterNot { it.id == profileId }
        if (activeIdState == profileId) {
            activeIdState = DEFAULT_PROFILE_ID
        }
        persist()
        return Result.success(Unit)
    }

    private fun validateName(rawName: String): String? {
        val name = rawName.trim().replace(WHITESPACE_RE, " ")
        if (name.isEmpty() || name.length > MAX_NAME_LENGTH) return null
        return name
    }

    private fun load(): Pair<List<AppProfile>, String> {
        val raw = store.get(KEY_PROFILES) ?: return listOf(defaultProfile()) to DEFAULT_PROFILE_ID
        val envelope = try {
            json.decodeFromString(ProfilesEnvelope.serializer(), raw)
        } catch (_: Exception) {
            return listOf(defaultProfile()) to DEFAULT_PROFILE_ID
        }
        val profiles = LinkedHashMap<String, AppProfile>()
        val storedDefault = envelope.profiles.firstOrNull { it.id == DEFAULT_PROFILE_ID }
        profiles[DEFAULT_PROFILE_ID] = storedDefault?.let {
            defaultProfile().copy(pinHash = it.pinHash?.trim()?.takeIf { hash -> hash.isNotEmpty() })
        } ?: defaultProfile()
        for (profile in envelope.profiles) {
            if (profile.id.isBlank() || profile.id == DEFAULT_PROFILE_ID) continue
            if (profiles.size >= MAX_PROFILES) break
            val name = validateName(profile.name) ?: continue
            profiles.putIfAbsent(
                profile.id,
                AppProfile(
                    id = profile.id,
                    name = name,
                    pinHash = profile.pinHash?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
        }
        val activeId = envelope.activeId.takeIf { it in profiles } ?: DEFAULT_PROFILE_ID
        return profiles.values.toList() to activeId
    }

    private fun persist() {
        val envelope = ProfilesEnvelope(profiles = profilesState, activeId = activeIdState)
        store.put(KEY_PROFILES, json.encodeToString(ProfilesEnvelope.serializer(), envelope))
    }

    companion object {
        const val DEFAULT_PROFILE_ID = "default"
        const val DEFAULT_PROFILE_NAME = "Default"
        const val MAX_PROFILES = 8
        const val MAX_NAME_LENGTH = 32
        private const val KEY_PROFILES = "jarvis.profiles.v1"
        private val WHITESPACE_RE = Regex("\\s+")

        fun defaultProfile(): AppProfile = AppProfile(DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME)
    }
}
