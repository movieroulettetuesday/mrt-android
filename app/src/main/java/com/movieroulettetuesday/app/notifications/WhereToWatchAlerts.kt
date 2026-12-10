package com.movieroulettetuesday.app.notifications

import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.data.KeyValueStore
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.settings.AppPreferences
import com.movieroulettetuesday.app.taste.TasteAdapter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the last checked catalog said about one movie: the services it streams on (subscription plus
 * free, by provider id) and the data's `updated` date. Rent and buy never count.
 */
@Serializable
data class WhereToWatchEntry(val updated: String? = null, val providers: List<Int> = emptyList())

/** The remembered catalog state the next refresh is compared with. Movie id -> entry. */
@Serializable
data class WhereToWatchBaseline(val movies: Map<String, WhereToWatchEntry> = emptyMap())

/** One watchlist movie that newly streams on services the user has. */
data class WhereToWatchAlert(val movieId: String, val title: String, val year: Int, val providerNames: List<String>)

/** The compare step behind Where to Watch alerts. Pure, so the rules are testable. */
object WhereToWatchDiff {
    fun entry(movie: Movie): WhereToWatchEntry? {
        val s = movie.streaming ?: return null
        return WhereToWatchEntry(s.updated, (s.stream + s.free).map { it.id }.distinct().sorted())
    }

    /** Everything in the catalog right now; the baseline set when alerts are turned on. */
    fun snapshot(catalog: MovieCatalog): WhereToWatchBaseline =
        WhereToWatchBaseline(catalog.movies.mapNotNull { m -> entry(m)?.let { m.id to it } }.toMap())

    /**
     * An older copy of a movie's data (an earlier `updated` date) never counts as news and never
     * replaces what we remember, so a bundled or cached list that lags the last refresh can't
     * make a service look "new" later.
     */
    private fun isOlder(new: WhereToWatchEntry, old: WhereToWatchEntry): Boolean {
        val n = new.updated ?: return false
        val o = old.updated ?: return false
        return n < o
    }

    /**
     * Watchlist movies that gained a service the user has, comparing [catalog] with [old]. A movie
     * with no entry in [old], no streaming data now, or older data than [old] is never an alert.
     * Removed services, services the user adds later, and movies added to the watchlist later
     * never alert either, because only a service that is new in the data counts.
     */
    fun newlyAvailable(old: WhereToWatchBaseline, catalog: MovieCatalog, watchlist: Set<String>, services: MyServices): List<WhereToWatchAlert> {
        if (services.isEmpty || watchlist.isEmpty()) return emptyList()
        return catalog.movies.mapNotNull { m ->
            if (m.id !in watchlist) return@mapNotNull null
            val before = old.movies[m.id] ?: return@mapNotNull null
            val now = entry(m) ?: return@mapNotNull null
            if (isOlder(now, before)) return@mapNotNull null
            val gained = now.providers.filter { it !in before.providers && services.contains(it) }
            if (gained.isEmpty()) return@mapNotNull null
            val s = m.streaming!!
            val names = (s.stream + s.free).filter { it.id in gained }.distinctBy { it.id }.map { it.name }
            WhereToWatchAlert(m.id, m.title, m.year, names)
        }
    }

    /**
     * The baseline after a check: the catalog's state, except movies in [hold] (alerts not delivered
     * yet) keep their old entry, and movies the catalog has no usable data for (or only older data
     * for) keep what we remembered.
     */
    fun next(old: WhereToWatchBaseline, catalog: MovieCatalog, hold: Set<String> = emptySet()): WhereToWatchBaseline {
        val out = LinkedHashMap<String, WhereToWatchEntry>()
        for (m in catalog.movies) {
            val before = old.movies[m.id]
            val now = entry(m)
            val keep = before != null && (m.id in hold || now == null || isOlder(now, before))
            (if (keep) before else now)?.let { out[m.id] = it }
        }
        return WhereToWatchBaseline(out)
    }

    data class Text(val title: String, val body: String)

    fun text(alerts: List<WhereToWatchAlert>): Text? {
        val first = alerts.firstOrNull() ?: return null
        if (alerts.size == 1) {
            return Text("Now streaming on ${joinNames(first.providerNames)}", "${first.title} (${first.year}) from your watchlist is now on ${joinNames(first.providerNames)}.")
        }
        val shown = alerts.take(2).joinToString(", ") { "${it.title} on ${joinNames(it.providerNames)}" }
        val rest = alerts.size - 2
        val body = if (rest > 0) "$shown and $rest more." else "$shown."
        return Text("${alerts.size} watchlist movies are now streaming on your services", body)
    }

    private fun joinNames(names: List<String>): String = when (names.size) {
        0 -> "your services"
        1 -> names[0]
        2 -> "${names[0]} and ${names[1]}"
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }
}

/** Baseline and weekly-cap persistence. The cap day is an epoch day, the unit the taste model uses for its reminder gap. */
class WhereToWatchStore(private val store: KeyValueStore) {
    private val json = Json { ignoreUnknownKeys = true }

    fun loadBaseline(): WhereToWatchBaseline? =
        store.getString(BASELINE_KEY)?.let { runCatching { json.decodeFromString<WhereToWatchBaseline>(it) }.getOrNull() }

    fun saveBaseline(b: WhereToWatchBaseline) = store.putString(BASELINE_KEY, json.encodeToString(b))

    /** Forget the baseline; the next catalog refresh only sets a new one (no alert). */
    fun resetBaseline() = store.putString(BASELINE_KEY, null)

    var lastAlertDay: Long?
        get() = store.getLong(LAST_ALERT_DAY_KEY)
        set(value) = store.putLong(LAST_ALERT_DAY_KEY, value)

    companion object {
        const val BASELINE_KEY = "whereToWatchAlerts.baseline"
        const val LAST_ALERT_DAY_KEY = "whereToWatchAlerts.lastAlertDay"
    }
}

/** Shows one Where to Watch notification. Returns false when nothing was posted (notifications off). */
fun interface WhereToWatchNotifier {
    fun notify(alerts: List<WhereToWatchAlert>): Boolean
}

/**
 * Runs after every applied catalog refresh (and from the background worker): compare with the
 * baseline, send at most one notification a week, then move the baseline forward.
 */
class WhereToWatchChecker(
    private val prefs: AppPreferences,
    private val store: WhereToWatchStore,
    private val watchlist: () -> Set<String>,
    private val services: () -> MyServices,
    private val notifier: WhereToWatchNotifier,
    /** Worker path: load and refresh the catalog; an applied refresh calls [onCatalogRefreshed]. */
    private val refreshCatalog: suspend () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Synchronized
    fun onCatalogRefreshed(catalog: MovieCatalog) {
        if (!prefs.whereToWatchAlerts.value) return
        // First run (or after a reset): remember today's state, alert about nothing.
        val old = store.loadBaseline() ?: run { store.saveBaseline(WhereToWatchDiff.snapshot(catalog)); return }
        val alerts = WhereToWatchDiff.newlyAvailable(old, catalog, watchlist(), services())
        var hold = emptySet<String>()
        if (alerts.isNotEmpty()) {
            val today = TasteAdapter.day(clock())
            val last = store.lastAlertDay
            val capped = last != null && last <= today && today - last < MIN_GAP_DAYS
            if (!capped && notifier.notify(alerts)) store.lastAlertDay = today
            else hold = alerts.mapTo(HashSet()) { it.movieId } // delivered on a later refresh, if still true
        }
        store.saveBaseline(WhereToWatchDiff.next(old, catalog, hold))
    }

    /** The periodic worker's job. Returns success. */
    suspend fun checkNow(): Boolean {
        if (!prefs.whereToWatchAlerts.value) return true
        refreshCatalog()
        return true
    }

    companion object {
        /** iOS `TasteModel.reminderMinGapDays`: at most one a week. */
        const val MIN_GAP_DAYS = 7L
    }
}

/** Settings toggle logic, pure so it is testable without a permission dialog. */
object WhereToWatchAlertToggle {
    /** After the permission answer. Returns the note to show (null when on). */
    fun onPermissionResult(granted: Boolean, catalog: MovieCatalog?, prefs: AppPreferences, store: WhereToWatchStore, schedule: () -> Unit): String? {
        if (!granted) {
            prefs.setWhereToWatchAlerts(false)
            return NewEpisodeAlertToggle.DENIED_NOTE
        }
        prefs.setWhereToWatchAlerts(true)
        // What already streams on your services never alerts: the baseline starts from the list you have now.
        if (catalog != null) store.saveBaseline(WhereToWatchDiff.snapshot(catalog)) else store.resetBaseline()
        schedule()
        return null
    }

    fun turnOff(prefs: AppPreferences, store: WhereToWatchStore, cancel: () -> Unit) {
        prefs.setWhereToWatchAlerts(false)
        store.resetBaseline()
        cancel()
    }
}
