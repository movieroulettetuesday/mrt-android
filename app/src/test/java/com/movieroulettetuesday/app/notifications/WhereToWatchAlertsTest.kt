package com.movieroulettetuesday.app.notifications

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.settings.AppPreferences
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhereToWatchAlertsTest {
    private val hulu = StreamingInfo.Provider(15, "Hulu")
    private val max = StreamingInfo.Provider(1899, "Max")
    private val tubi = StreamingInfo.Provider(73, "Tubi")
    private val netflix = StreamingInfo.Provider(8, "Netflix")

    private fun movie(id: String, stream: List<StreamingInfo.Provider> = emptyList(), free: List<StreamingInfo.Provider> = emptyList(),
                      rent: List<StreamingInfo.Provider> = emptyList(), updated: String? = "2026-12-01", noData: Boolean = false) =
        Movie(id, id.replaceFirstChar { it.uppercase() }, 1990, "Drama",
            streaming = if (noData) null else StreamingInfo(updated = updated, stream = stream, free = free, rent = rent))

    private fun catalog(vararg m: Movie) = MovieCatalog(categories = emptyList(), movies = m.toList())
    private val mine = MyServices(setOf(15, 73))
    private val list = setOf("tremors", "alien")

    private fun diff(old: MovieCatalog, new: MovieCatalog, watchlist: Set<String> = list, services: MyServices = mine) =
        WhereToWatchDiff.newlyAvailable(WhereToWatchDiff.snapshot(old), new, watchlist, services)

    // --- diff ---

    @Test fun newProviderOnMyServiceAlerts() {
        val a = diff(catalog(movie("tremors", listOf(max))), catalog(movie("tremors", listOf(max, hulu))))
        assertEquals(listOf(WhereToWatchAlert("tremors", "Tremors", 1990, listOf("Hulu"))), a)
    }

    @Test fun freeProviderCountsAndRentDoesNot() {
        assertEquals(1, diff(catalog(movie("tremors")), catalog(movie("tremors", free = listOf(tubi)))).size)
        assertTrue(diff(catalog(movie("tremors")), catalog(movie("tremors", rent = listOf(hulu)))).isEmpty())
    }

    @Test fun removedProviderDoesNotAlertAndComesBackAsNews() {
        val before = catalog(movie("tremors", listOf(hulu, max)))
        val after = catalog(movie("tremors", listOf(max)))
        assertTrue(diff(before, after).isEmpty())
        // Once the baseline moves on, Hulu returning is new again.
        assertEquals(1, diff(after, before).size)
    }

    @Test fun noChangeNoAlert() {
        val c = catalog(movie("tremors", listOf(hulu)), movie("alien", listOf(max)))
        assertTrue(diff(c, c).isEmpty())
    }

    @Test fun onlyWatchlistMoviesOnMyServices() {
        val before = catalog(movie("tremors"), movie("jaws"), movie("alien"))
        val after = catalog(movie("tremors", listOf(netflix)), movie("jaws", listOf(hulu)), movie("alien", listOf(hulu)))
        assertEquals(listOf("alien"), diff(before, after).map { it.movieId }) // netflix isn't mine; jaws isn't on the list
        assertTrue(diff(before, after, services = MyServices()).isEmpty())
        assertTrue(diff(before, after, watchlist = emptySet()).isEmpty())
    }

    @Test fun alreadyStreamingThenAddingTheServiceDoesNotAlert() {
        val c = catalog(movie("tremors", listOf(hulu)))
        assertTrue(diff(c, c, services = MyServices(setOf(15))).isEmpty())
        // Same for a movie that was already on the service when it joined the watchlist.
        assertTrue(diff(c, c, watchlist = setOf("tremors")).isEmpty())
    }

    @Test fun movieMissingFromBaselineOrWithoutDataIsNotAnAlert() {
        val old = WhereToWatchBaseline(mapOf("alien" to WhereToWatchEntry("2026-12-01", emptyList())))
        val now = catalog(movie("tremors", listOf(hulu)), movie("alien", noData = true))
        assertTrue(WhereToWatchDiff.newlyAvailable(old, now, list, mine).isEmpty())
    }

    @Test fun olderDataIsIgnoredAndNeverReplacesTheBaseline() {
        val newer = catalog(movie("tremors", listOf(max), updated = "2026-12-05"))
        val older = catalog(movie("tremors", listOf(max, hulu), updated = "2026-11-20"))
        val base = WhereToWatchDiff.snapshot(newer)
        assertTrue(WhereToWatchDiff.newlyAvailable(base, older, list, mine).isEmpty())
        assertEquals(base, WhereToWatchDiff.next(base, older))
    }

    @Test fun nextKeepsHeldMoviesAndMovesTheRest() {
        val old = WhereToWatchDiff.snapshot(catalog(movie("tremors"), movie("alien")))
        val now = catalog(movie("tremors", listOf(hulu)), movie("alien", listOf(max)), movie("jaws", listOf(max)))
        val next = WhereToWatchDiff.next(old, now, hold = setOf("tremors"))
        assertEquals(emptyList<Int>(), next.movies["tremors"]!!.providers)
        assertEquals(listOf(1899), next.movies["alien"]!!.providers)
        assertNotNull(next.movies["jaws"])
    }

    @Test fun text() {
        assertNull(WhereToWatchDiff.text(emptyList()))
        val one = WhereToWatchDiff.text(listOf(WhereToWatchAlert("tremors", "Tremors", 1990, listOf("Hulu"))))!!
        assertEquals("Now streaming on Hulu", one.title)
        assertEquals("Tremors (1990) from your watchlist is now on Hulu.", one.body)
        val many = WhereToWatchDiff.text(listOf(
            WhereToWatchAlert("a", "Alien", 1979, listOf("Max")), WhereToWatchAlert("b", "Jaws", 1975, listOf("Hulu", "Tubi")),
            WhereToWatchAlert("c", "Heat", 1995, listOf("Hulu")),
        ))!!
        assertEquals("3 watchlist movies are now streaming on your services", many.title)
        assertEquals("Alien on Max, Jaws on Hulu and Tubi and 1 more.", many.body)
    }

    // --- checker ---

    private class Rig(clockDay: Long) {
        val kv = InMemoryKeyValueStore()
        val prefs = AppPreferences(kv).apply { setWhereToWatchAlerts(true) }
        val store = WhereToWatchStore(kv)
        var day = clockDay
        var watchlist = setOf("tremors", "alien")
        var services = MyServices(setOf(15, 73))
        var canPost = true
        val posted = mutableListOf<List<WhereToWatchAlert>>()
        val checker = WhereToWatchChecker(prefs, store, { watchlist }, { services },
            { alerts -> if (canPost) { posted += alerts; true } else false },
            clock = { LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 3_600_000 })
    }

    private val none = catalog(movie("tremors"), movie("alien"))
    private val tremorsOnHulu = catalog(movie("tremors", listOf(hulu)), movie("alien"))
    private val bothOnHulu = catalog(movie("tremors", listOf(hulu)), movie("alien", listOf(hulu)))

    @Test fun firstRunWithoutBaselineSetsOneAndSendsNothing() {
        val r = Rig(20_000)
        r.checker.onCatalogRefreshed(bothOnHulu) // everything "new" to us, but no baseline yet
        assertTrue(r.posted.isEmpty())
        assertNotNull(r.store.loadBaseline())
        assertNull(r.store.lastAlertDay)
        r.checker.onCatalogRefreshed(bothOnHulu)
        assertTrue(r.posted.isEmpty())
    }

    @Test fun newProviderAfterBaselineAlertsOnceAndRecordsTheDay() {
        val r = Rig(20_000)
        r.checker.onCatalogRefreshed(none)
        r.checker.onCatalogRefreshed(tremorsOnHulu)
        assertEquals(listOf("tremors"), r.posted.single().map { it.movieId })
        assertEquals(20_000L, r.store.lastAlertDay)
        r.checker.onCatalogRefreshed(tremorsOnHulu) // nothing new
        assertEquals(1, r.posted.size)
    }

    @Test fun offSwitchDoesNothing() {
        val r = Rig(20_000)
        r.prefs.setWhereToWatchAlerts(false)
        r.checker.onCatalogRefreshed(none)
        assertNull(r.store.loadBaseline())
        assertTrue(r.posted.isEmpty())
    }

    @Test fun atMostOneAlertAWeekAndTheHeldOneArrivesLater() {
        val r = Rig(20_000)
        r.checker.onCatalogRefreshed(none)
        r.checker.onCatalogRefreshed(tremorsOnHulu)
        assertEquals(1, r.posted.size)
        r.day = 20_003
        r.checker.onCatalogRefreshed(bothOnHulu) // alien is new, but inside the week
        assertEquals(1, r.posted.size)
        assertEquals(20_000L, r.store.lastAlertDay)
        r.day = 20_006
        r.checker.onCatalogRefreshed(bothOnHulu)
        assertEquals(1, r.posted.size) // still day 6 of the gap
        r.day = 20_007
        r.checker.onCatalogRefreshed(bothOnHulu) // held alert goes out
        assertEquals(listOf("alien"), r.posted.last().map { it.movieId })
        assertEquals(20_007L, r.store.lastAlertDay)
    }

    @Test fun aHeldAlertIsDroppedIfItNoLongerApplies() {
        val r = Rig(20_000)
        r.checker.onCatalogRefreshed(none)
        r.checker.onCatalogRefreshed(tremorsOnHulu)
        r.day = 20_001
        r.checker.onCatalogRefreshed(bothOnHulu) // held
        r.day = 20_008
        r.watchlist = setOf("tremors") // alien left the watchlist
        r.checker.onCatalogRefreshed(bothOnHulu)
        assertEquals(1, r.posted.size)
    }

    @Test fun notificationsOffDoesNotUseUpTheWeek() {
        val r = Rig(20_000)
        r.checker.onCatalogRefreshed(none)
        r.canPost = false
        r.checker.onCatalogRefreshed(tremorsOnHulu)
        assertTrue(r.posted.isEmpty())
        assertNull(r.store.lastAlertDay)
        r.canPost = true
        r.checker.onCatalogRefreshed(tremorsOnHulu) // still pending, now delivered
        assertEquals(1, r.posted.size)
    }

    @Test fun clockMovedBackDoesNotBlockAlertsForever() {
        val r = Rig(20_000)
        r.store.lastAlertDay = 30_000
        r.checker.onCatalogRefreshed(none)
        r.checker.onCatalogRefreshed(tremorsOnHulu)
        assertEquals(1, r.posted.size)
    }

    @Test fun checkNowRefreshesOnlyWhenOn() = runTest {
        var refreshes = 0
        val kv = InMemoryKeyValueStore()
        val prefs = AppPreferences(kv)
        val c = WhereToWatchChecker(prefs, WhereToWatchStore(kv), { emptySet() }, { MyServices() }, { false }, refreshCatalog = { refreshes++ })
        assertTrue(c.checkNow())
        assertEquals(0, refreshes)
        prefs.setWhereToWatchAlerts(true)
        assertTrue(c.checkNow())
        assertEquals(1, refreshes)
    }

    // --- toggle ---

    @Test fun toggleSetsBaselineFromTheCurrentListSoNothingAlertsRightAway() {
        val kv = InMemoryKeyValueStore()
        val prefs = AppPreferences(kv)
        val store = WhereToWatchStore(kv)
        var scheduled = 0
        assertEquals(NewEpisodeAlertToggle.DENIED_NOTE, WhereToWatchAlertToggle.onPermissionResult(false, bothOnHulu, prefs, store) { scheduled++ })
        assertFalse(prefs.whereToWatchAlerts.value)
        assertEquals(0, scheduled)
        assertNull(WhereToWatchAlertToggle.onPermissionResult(true, bothOnHulu, prefs, store) { scheduled++ })
        assertTrue(prefs.whereToWatchAlerts.value)
        assertEquals(1, scheduled)
        assertEquals(WhereToWatchDiff.snapshot(bothOnHulu), store.loadBaseline())
        var cancelled = 0
        WhereToWatchAlertToggle.turnOff(prefs, store) { cancelled++ }
        assertFalse(prefs.whereToWatchAlerts.value)
        assertNull(store.loadBaseline())
        assertEquals(1, cancelled)
    }

    @Test fun baselineSurvivesRoundTripAndIgnoresGarbage() {
        val kv = InMemoryKeyValueStore()
        val store = WhereToWatchStore(kv)
        val b = WhereToWatchDiff.snapshot(bothOnHulu)
        store.saveBaseline(b)
        assertEquals(b, store.loadBaseline())
        kv.putString(WhereToWatchStore.BASELINE_KEY, "{not json")
        assertNull(store.loadBaseline())
    }
}
