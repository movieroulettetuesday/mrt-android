package com.movieroulettetuesday.app.taste

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalizationStoreTest {
    private fun tmp(): File = Files.createTempDirectory("pers").toFile().resolve(PersonalizationStore.FILE_NAME)

    @Test fun defaultsMatchTheSpec() {
        val p = PersonalizationStore(null).value
        assertTrue(p.personalize)
        assertFalse(p.onboarded)
        assertNull(p.existingUser)
    }

    @Test fun roundTripsThroughTheFile() {
        val f = tmp()
        val s = PersonalizationStore(f)
        s.finishOnboarding(listOf("a", "b", "a", "c"))
        s.hide("x"); s.hide("x"); s.hide("y")
        s.recordKept("k", 20000)
        s.setPersonalize(false)
        val again = PersonalizationStore(f).value
        assertEquals(listOf("a", "b", "c"), again.lovedMovies)
        assertEquals(listOf("x", "y"), again.notForMe)
        assertEquals(listOf(Personalization.Kept("k", 20000)), again.keptSpins)
        assertFalse(again.personalize)
        assertTrue(again.onboarded)
    }

    @Test fun existingUserIsSetOnceAndNeverRecomputed() {
        val f = tmp()
        PersonalizationStore(f).markExistingUserOnce { true }
        val s = PersonalizationStore(f)
        s.markExistingUserOnce { false }
        assertEquals(true, s.value.existingUser)
        val fresh = PersonalizationStore(tmp())
        fresh.markExistingUserOnce { false }
        fresh.markExistingUserOnce { true }
        assertEquals(false, fresh.value.existingUser)
    }

    @Test fun resetTasteClearsOnlyTasteTuning() {
        val s = PersonalizationStore(null)
        s.finishOnboarding(listOf("a"))
        s.hide("x")
        s.recordKept("k", 1)
        s.setPersonalize(false)
        s.resetTaste()
        val p = s.value
        assertEquals(emptyList<String>(), p.lovedMovies)
        assertEquals(emptyList<String>(), p.notForMe)
        assertEquals(emptyList<Personalization.Kept>(), p.keptSpins)
        assertFalse("Personalize stays as the user set it", p.personalize)
        assertTrue("onboarding flags stay", p.onboarded)
    }

    @Test fun showAgainUnhides() {
        val s = PersonalizationStore(null)
        s.hide("x"); s.showAgain("x")
        assertFalse(s.value.isHidden("x"))
    }

    @Test fun corruptFileStartsFresh() {
        val f = tmp()
        f.parentFile!!.mkdirs()
        f.writeText("{not json")
        assertTrue(PersonalizationStore(f).value.personalize)
    }
}
