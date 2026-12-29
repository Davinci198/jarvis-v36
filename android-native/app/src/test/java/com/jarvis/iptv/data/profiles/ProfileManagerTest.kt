package com.jarvis.iptv.data.profiles

import com.jarvis.iptv.data.storage.KeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileManagerTest {
    private class MemoryStore : KeyValueStore {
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
    fun defaultsToSingleUnscopedDefaultProfile() {
        val manager = ProfileManager(MemoryStore())

        assertEquals(listOf(AppProfile("default", "Default")), manager.profiles())
        assertEquals("default", manager.activeProfileId())
        assertNull(manager.storageScope())
        assertEquals("Default", manager.activeProfile().name)
    }

    @Test
    fun addsSwitchesRenamesAndPersistsProfiles() {
        val store = MemoryStore()
        val manager = ProfileManager(store)
        val created = manager.addProfile("  Ana   Maria ").getOrThrow()
        assertEquals("Ana Maria", created.name)
        assertTrue(manager.switchTo(created.id))
        assertEquals(created.id, manager.activeProfileId())
        assertEquals(created.id, manager.storageScope())
        assertEquals(setOf("default", created.id), manager.profiles().map { it.id }.toSet())

        assertTrue(manager.renameProfile(created.id, "Ana").isSuccess)
        val reloaded = ProfileManager(store)
        assertEquals("Ana", reloaded.activeProfile().name)
        assertEquals(created.id, reloaded.activeProfileId())
        assertEquals(created.id, reloaded.storageScope())
    }

    @Test
    fun rejectsInvalidDuplicateAndExcessProfiles() {
        val manager = ProfileManager(MemoryStore())
        assertTrue(manager.addProfile("   ").isFailure)
        assertTrue(manager.addProfile("x".repeat(33)).isFailure)
        val first = manager.addProfile("Kids").getOrThrow()
        assertTrue(manager.addProfile("kids").isFailure)
        assertTrue(manager.renameProfile(first.id, "Default").isFailure)
        assertTrue(manager.renameProfile("missing", "Name").isFailure)
        for (index in 2 until ProfileManager.MAX_PROFILES) {
            manager.addProfile("Profile $index").getOrThrow()
        }
        assertEquals(ProfileManager.MAX_PROFILES, manager.profiles().size)
        assertTrue(manager.addProfile("Overflow").isFailure)
    }

    @Test
    fun deletesExtraProfilesAndFallsBackToDefaultWhenActiveDeleted() {
        val manager = ProfileManager(MemoryStore())
        val extra = manager.addProfile("Guest").getOrThrow()
        assertTrue(manager.switchTo(extra.id))
        assertTrue(manager.deleteProfile(ProfileManager.DEFAULT_PROFILE_ID).isFailure)
        assertTrue(manager.deleteProfile(extra.id).isSuccess)
        assertEquals(listOf("default"), manager.profiles().map { it.id })
        assertEquals("default", manager.activeProfileId())
        assertNull(manager.storageScope())
        assertFalse(manager.switchTo("missing"))
    }

    @Test
    fun corruptedStoreFallsBackSafely() {
        val store = MemoryStore()
        store.put("jarvis.profiles.v1", "{not-json")
        val manager = ProfileManager(store)
        assertEquals(listOf("default"), manager.profiles().map { it.id })
        assertEquals("default", manager.activeProfileId())
    }

    @Test
    fun setsVerifiesClearsAndPersistsProfilePin() {
        val store = MemoryStore()
        val manager = ProfileManager(store)
        val kids = manager.addProfile("Kids").getOrThrow()
        assertFalse(manager.isProtected(kids.id))
        assertFalse(manager.verifyPin(kids.id, "1234"))

        assertFalse(manager.setPin(kids.id, "12a4"))
        assertFalse(manager.setPin(kids.id, "123"))
        assertFalse(manager.setPin("missing", "1234"))
        assertFalse(manager.isProtected(kids.id))

        assertTrue(manager.setPin(kids.id, "1234"))
        assertTrue(manager.isProtected(kids.id))
        assertTrue(manager.verifyPin(kids.id, "1234"))
        assertFalse(manager.verifyPin(kids.id, "4321"))
        assertFalse(manager.isProtected(ProfileManager.DEFAULT_PROFILE_ID))

        val stored = manager.profiles().first { it.id == kids.id }
        assertTrue(stored.pinHash != null)
        assertFalse(stored.pinHash == "1234")
        assertFalse(store.values.values.any { it.contains("\"1234\"") || it.contains(":1234") })

        val reloaded = ProfileManager(store)
        assertTrue(reloaded.isProtected(kids.id))
        assertTrue(reloaded.verifyPin(kids.id, "1234"))
        assertFalse(reloaded.verifyPin(kids.id, "0000"))

        assertTrue(reloaded.setPin(kids.id, null))
        assertFalse(reloaded.isProtected(kids.id))
        val reloadedAfterClear = ProfileManager(store)
        assertFalse(reloadedAfterClear.isProtected(kids.id))
        assertNull(reloadedAfterClear.profiles().first { it.id == kids.id }.pinHash)
    }

    @Test
    fun oldProfilesJsonWithoutPinHashLoadsAndKeepsWorking() {
        val store = MemoryStore()
        store.put(
            "jarvis.profiles.v1",
            """{"profiles":[{"id":"default","name":"Default"},{"id":"p-kids","name":"Kids"}],"activeId":"p-kids"}""",
        )
        val manager = ProfileManager(store)
        assertEquals(setOf("default", "p-kids"), manager.profiles().map { it.id }.toSet())
        assertEquals("p-kids", manager.activeProfileId())
        assertTrue(manager.profiles().all { it.pinHash == null })
        assertFalse(manager.isProtected("p-kids"))
        assertTrue(manager.setPin("p-kids", "0042"))
        assertTrue(manager.verifyPin("p-kids", "0042"))
    }
}
