package com.movieroulettetuesday.app.mail

import com.movieroulettetuesday.app.community.CommunityError
import com.movieroulettetuesday.app.community.CommunityService
import com.movieroulettetuesday.app.community.FakeCommunityStore
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenerMailTest {
    @Test
    fun validationMatchesMailRequestLimits() {
        assertFalse(ListenerMail("   \n\t  ").isValid)
        assertFalse(ListenerMail("").isValid)
        assertTrue(ListenerMail("Hello hosts").isValid)
        assertTrue(ListenerMail("M".repeat(2000)).isValid)
        assertFalse(ListenerMail("M".repeat(2001)).isValid)
        assertTrue(ListenerMail("Hi", subject = "S".repeat(120)).isValid)
        assertFalse(ListenerMail("Hi", subject = "S".repeat(121)).isValid)
        assertTrue(ListenerMail("Hi", creditName = "A".repeat(60)).isValid)
        assertFalse(ListenerMail("Hi", creditName = "A".repeat(61)).isValid)
        assertEquals(2000, ListenerMail.MESSAGE_LIMIT)
        assertEquals(1880, ListenerMail("M".repeat(120)).messageCharactersLeft)
    }

    @Test
    fun capsAndMailtoIncludeOptionalFields() {
        assertEquals(2000, ListenerMail.capped("x".repeat(2100), ListenerMail.MESSAGE_LIMIT).length)
        val uri = ListenerMail("Loved the episode", subject = "Hello", creditName = "Laura").mailtoUri
        assertTrue(uri.startsWith("mailto:theMrtPodcast@gmail.com?subject=Hello"))
        assertTrue(uri.contains("Loved%20the%20episode"))
        assertTrue(uri.contains("From"))
    }

    @Test
    fun submitMailSuccessValidationRateLimitAndErrors() = runBlocking {
        val store = FakeCommunityStore()
        val service = CommunityService(store, InMemoryKeyValueStore())

        assertEquals("Please check your message and try again.", service.submitMail(ListenerMail("  "), "1.4 (9)"))
        assertTrue(store.mails.isEmpty())

        assertNull(service.submitMail(ListenerMail("Great show", subject = "Hi", creditName = "Burt"), "1.4 (9)"))
        assertEquals(listOf("Great show"), store.mails)

        store.fail = CommunityError.Busy(30)
        val busy = service.submitMail(ListenerMail("Again"), "1.4 (9)")
        assertTrue(busy!!.contains("busy"))
        assertEquals(1, store.mails.size)

        store.fail = CommunityError.Offline()
        // Back-off from the previous 429 still blocks, which is the graceful rate-limit path.
        val blocked = service.submitMail(ListenerMail("Offline note"), "1.4 (9)")
        assertTrue(blocked!!.isNotBlank())

        val readOnly = CommunityService(FakeCommunityStore(canWrite = false), InMemoryKeyValueStore())
        assertEquals(CommunityError.NotConfigured().message, readOnly.submitMail(ListenerMail("Hi"), "1.4 (9)"))
    }

    @Test
    fun offlineWithoutBackoffReturnsOfflineMessage() = runBlocking {
        val store = FakeCommunityStore().apply { fail = CommunityError.Offline() }
        val service = CommunityService(store, InMemoryKeyValueStore())
        assertEquals(CommunityError.Offline().message, service.submitMail(ListenerMail("Hello"), "1.4 (9)"))
        assertTrue(store.mails.isEmpty())
    }
}
