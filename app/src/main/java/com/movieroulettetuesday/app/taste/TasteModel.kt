package com.movieroulettetuesday.app.taste

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Port of the shared taste model v2 (mrt-shared `personalization/taste.py`, spec TASTE-MODEL.md).
 * Pure and deterministic; everything runs on the device and nothing is sent anywhere.
 * Port rules: scores are rounded like Python's `round(x, 6)` (exact binary value, ties to even),
 * ties break by unsigned FNV-1a 64 of `"<seed>:<movieId>"` ascending, and maps keep insertion order.
 */
object TasteModel {
    // ---- v1 constants (unchanged) ----
    const val HALF_LIFE_DAYS = 90.0
    const val SMOOTHING_K = 1.0
    const val COLD_START_SIGNALS = 3
    const val W_TASTE = 1.5
    const val W_AVAIL = 0.30
    const val W_WATCHLIST = 0.50
    const val W_RECENT = -0.50
    const val W_PRIOR = 0.15
    const val RECENT_SPIN_WINDOW = 10
    const val REWATCH_MIN_HALF_STARS = 8

    // ---- v2 constants ----
    const val RELATED_LIMIT = 6
    const val RELATED_MIN_ROW = 3
    const val W_REL = 0.6
    const val W_REL_TASTE = 0.4
    const val TMDB_BOOST = 0.5
    const val SPIN_FOR_ME_POOL = 12
    const val EPISODE_LIMIT = 5
    const val REMINDER_MIN_GAP_DAYS = 7
    val REMINDER_LEAD_DAYS = 1L..4L
    const val STALE_AFTER_DAYS = 30
    const val WHY_MAX_CHARS = 140
    const val FOR_YOU_LIMIT = 10

    fun ratingSignal(halfStars: Int): Double = (halfStars - 6) / 4.0

    fun implicitWeight(ageDays: Double): Double = 0.5.pow(max(ageDays, 0.0) / HALF_LIFE_DAYS)

    fun decade(year: Int): String = "decade:${Math.floorDiv(year, 10) * 10}"

    fun features(m: TasteMovie): Set<String> = LinkedHashSet<String>().apply {
        m.categories.forEach { add("cat:$it") }
        add("genre:${m.genre.trim().lowercase()}")
        add(decade(m.year))
        if (m.isInfamous) add("infamous")
    }

    private fun features(o: OffCatalogMovie): Set<String> = linkedSetOf("genre:${o.genre.trim().lowercase()}", decade(o.year))

    /** Python `round(x, 6)`: the exact binary value, half-even. */
    fun round6(x: Double): Double = BigDecimal(x).setScale(6, RoundingMode.HALF_EVEN).toDouble()

    /** Unsigned FNV-1a 64 over UTF-8 bytes. */
    fun fnv1a(s: String): ULong {
        var h = 0xcbf29ce484222325uL
        for (b in s.encodeToByteArray()) {
            h = (h xor (b.toInt() and 0xff).toULong()) * 0x100000001b3uL
        }
        return h
    }


    // ---- signals and the taste vector ----

    /** movieId (or "seed:<category>") -> signed signal, insertion-ordered like the reference dict. */
    fun signals(state: TasteState, nowDay: Long): LinkedHashMap<String, Double> {
        val s = LinkedHashMap<String, Double>()
        fun add(k: String, v: Double) { s[k] = (s[k] ?: 0.0) + v }
        for ((mid, e) in state.personal) {
            var v = 0.0
            val hs = e.halfStars?.takeIf { it != 0 }
            if (hs != null) v += ratingSignal(hs) else if (e.status == WatchState.WATCHED) v += 0.2
            if (e.status == WatchState.WANT_TO_WATCH) v += 0.6
            if (e.notInterested) v -= 1.0
            if (v != 0.0) add(mid, v)
        }
        for (spin in state.keptSpins) add(spin.movieId, 0.15 * implicitWeight((nowDay - spin.day).toDouble()))
        for (mid in state.lovedMovies) add(mid, 1.0)
        return s
    }

    private fun tasteVector(byId: Map<String, TasteMovie>, sig: Map<String, Double>): Map<String, Double> {
        val t = LinkedHashMap<String, Double>()
        var total = 0.0
        for ((key, v) in sig) {
            val feats: Set<String> = when {
                key.startsWith("seed:") -> setOf("cat:${key.substring(5)}")
                key in byId -> features(byId.getValue(key))
                else -> emptySet()
            }
            if (feats.isEmpty()) continue
            total += abs(v)
            for (f in feats) t[f] = (t[f] ?: 0.0) + v
        }
        return t.mapValues { it.value / (total + SMOOTHING_K) }
    }

    // ---- Where to Watch brand matching ----

    private val BRAND_SUFFIXES = listOf(" standard with ads", " free with ads", " with ads", " premium", " essential")

    fun brandKey(name: String): String {
        val k = name.trim().lowercase()
        for (s in BRAND_SUFFIXES) if (k.endsWith(s)) return k.substring(0, k.length - s.length)
        return k
    }

    /** (1.0 on your services | 0.25 free anywhere | 0, reason). */
    fun availability(movie: TasteMovie, services: Collection<String>): Pair<Double, Reason?> {
        val st = movie.streaming ?: TasteStreaming()
        val owned = services.map(::brandKey).toSet()
        val streamBrands = st.stream.map(::brandKey).toSet()
        val hit = st.stream.firstOrNull { brandKey(it) in owned }
            ?: st.free.firstOrNull { brandKey(it) in owned && brandKey(it) !in streamBrands }
        if (hit != null) return 1.0 to Reason.OnYourServices(hit)
        if (st.free.isNotEmpty()) return 0.25 to Reason.FreeOn(st.free.first())
        return 0.0 to null
    }

    private fun showPrior(movie: TasteMovie, episodeRank: Map<String, Int>): Double {
        val ranks = movie.episodeIds.mapNotNull { episodeRank[it] }
        return if (ranks.isEmpty()) 0.0 else max(0.0, 1.0 - ranks.min() / 52.0)
    }

    // ---- the shared model context ----

    /** Personalize off: no signals at all, so taste, the watchlist bonus and "because you liked" are off. */
    class Model(val catalog: TasteCatalog, val state: TasteState, val now: Long, val decisions: TasteDecisions = TasteDecisions.DEFAULT) {
        val movies = catalog.movies
        val byId = catalog.byId
        val episodeRank: Map<String, Int> = catalog.episodeOrder.withIndex().associate { it.value to it.index }
        val personalize = state.personalize
        val personal = state.personal
        val sig: Map<String, Double> = if (personalize) signals(state, now) else emptyMap()
        private val tv = tasteVector(byId, sig)
        val alpha: Double = min(1.0, sig.keys.count { !it.startsWith("seed:") }.toDouble() / COLD_START_SIGNALS)
        val services: List<String> = state.services
        val recent: List<String> = state.recentSpins.takeLast(RECENT_SPIN_WINDOW)
        val loved: List<String> = state.lovedMovies
        val rewatch: Boolean = state.rewatch ?: decisions.rewatchDefault

        private fun entry(id: String) = personal[id] ?: TasteEntry()

        fun excluded(m: TasteMovie): Boolean {
            val e = entry(m.id)
            if (e.notInterested || m.id in loved) return true
            val hs = e.halfStars ?: 0
            val watched = e.status == WatchState.WATCHED || hs != 0
            return watched && !(rewatch && hs >= REWATCH_MIN_HALF_STARS)
        }

        fun taste(fs: Set<String>): Double = fs.sumOf { tv[it] ?: 0.0 } / sqrt(fs.size.toDouble())

        fun score(m: TasteMovie, withRecent: Boolean = true): Double {
            val e = entry(m.id)
            val avail = availability(m, services).first
            val prior = showPrior(m, episodeRank)
            val onList = personalize && e.status == WatchState.WANT_TO_WATCH
            return round6(
                alpha * W_TASTE * taste(features(m)) + W_AVAIL * avail +
                    (if (onList) W_WATCHLIST else 0.0) +
                    (if (withRecent && m.id in recent) W_RECENT else 0.0) +
                    W_PRIOR * prior * (1.0 - 0.75 * alpha),
            )
        }

        fun reasons(m: TasteMovie, availReason: Reason?): List<Reason> {
            val r = ArrayList<Reason>()
            if (personalize && entry(m.id).status == WatchState.WANT_TO_WATCH) r += Reason.OnWatchlist
            val fm = features(m)
            var best: Triple<Double, String, String>? = null // (key, title, mid)
            for ((mid, v) in sig) {
                if (mid.startsWith("seed:") || mid == m.id || mid !in byId || v <= 0) continue
                if ((personal[mid]?.halfStars ?: 0) == 0 && mid !in loved) continue
                val other = byId.getValue(mid)
                val overlap = fm.count { it in features(other) }
                if (overlap < 2) continue
                val k = overlap * v
                val b = best
                if (b == null || k > b.first || (k == b.first && other.title < b.second)) best = Triple(k, other.title, mid)
            }
            best?.let { r += Reason.BecauseYouLiked(it.third) }
            availReason?.let { r += it }
            m.episodeIds.firstOrNull()?.let { r += Reason.FromEpisode(it) }
            return r.take(3)
        }

        fun ranked(seed: Int): List<Pair<Double, TasteMovie>> =
            movies.filterNot(::excluded)
                .map { Triple(score(it), fnv1a("$seed:${it.id}"), it) }
                .sortedWith(compareByDescending<Triple<Double, ULong, TasteMovie>> { it.first }.thenBy { it.second })
                .map { it.first to it.third }
    }

    // ---- For you ----

    fun rank(catalog: TasteCatalog, state: TasteState, nowDay: Long, seed: Int = 0, limit: Int = FOR_YOU_LIMIT, decisions: TasteDecisions = TasteDecisions.DEFAULT): List<RankedMovie> {
        val md = Model(catalog, state, nowDay, decisions)
        return md.ranked(seed).take(limit).map { (s, m) ->
            RankedMovie(m.id, s, md.reasons(m, availability(m, md.services).second))
        }
    }

    // ---- Gap 1: films like X ----

    private fun likeReason(fc: Set<String>, x: TasteMovie): Reason {
        x.categories.firstOrNull { "cat:$it" in fc }?.let { return Reason.SameCategory(it) }
        if ("genre:${x.genre.trim().lowercase()}" in fc) return Reason.SameGenre(x.genre.trim())
        val d = decade(x.year)
        if (d in fc) return Reason.SameDecade(d.substringAfter(':').toInt())
        return Reason.RecommendedWith(x.id)
    }

    fun related(catalog: TasteCatalog, state: TasteState, movieId: String, nowDay: Long, seed: Int = 0, limit: Int = RELATED_LIMIT, decisions: TasteDecisions = TasteDecisions.DEFAULT): RelatedResult {
        val md = Model(catalog, state, nowDay, decisions)
        val x = md.byId[movieId] ?: return RelatedResult(emptyList(), false)
        val fx = features(x)
        val recIds = x.related.mapNotNull { it.movieId }.toSet()
        val out = ArrayList<Triple<Double, ULong, RelatedItem>>()
        for (c in md.movies) {
            if (c.id == movieId || md.excluded(c)) continue
            val fc = features(c)
            val rel = fx.count { it in fc } / sqrt((fx.size * fc.size).toDouble()) + if (c.id in recIds) TMDB_BOOST else 0.0
            if (rel <= 0) continue
            val s = if (md.personalize) round6(W_REL * rel + W_REL_TASTE * md.score(c)) else round6(rel)
            val avail = availability(c, md.services).second
            val rs = buildList {
                add(likeReason(fc, x))
                avail?.let(::add)
                c.episodeIds.firstOrNull()?.let { add(Reason.FromEpisode(it)) }
            }.take(3)
            out += Triple(s, fnv1a("$seed:${c.id}"), RelatedItem(movieId = c.id, score = s, reasons = rs))
        }
        if (decisions.includeOffCatalog) {
            for (r in x.related) {
                val tid = r.tmdbId ?: continue
                val o = catalog.offCatalog["tmdb:$tid"] ?: continue
                val fo = features(o)
                val rel = fx.count { it in fo } / sqrt((fx.size * fo.size).toDouble()) + TMDB_BOOST
                val s = if (md.personalize) round6(W_REL * rel + W_REL_TASTE * round6(md.alpha * W_TASTE * md.taste(fo))) else round6(rel)
                out += Triple(s, fnv1a("$seed:tmdb:${o.tmdbId}"), RelatedItem(tmdbId = o.tmdbId, title = o.title, year = o.year, score = s, reasons = listOf(Reason.NotOnShowYet)))
            }
        }
        val items = out.sortedWith(compareByDescending<Triple<Double, ULong, RelatedItem>> { it.first }.thenBy { it.second }).take(limit).map { it.third }
        return RelatedResult(items, items.size >= RELATED_MIN_ROW)
    }

    // ---- Gap 2: Spin for me (ships in 1.3; ported so the shared cases gate it) ----

    fun spinForMe(catalog: TasteCatalog, state: TasteState, nowDay: Long, seed: Int, decisions: TasteDecisions = TasteDecisions.DEFAULT): SpinForMePick? {
        val md = Model(catalog, state, nowDay, decisions)
        if (!md.personalize) return null
        val pool = md.ranked(seed).map { it.second }.filter { it.id !in md.recent }.take(SPIN_FOR_ME_POOL)
        if (pool.isEmpty()) return null
        val weights = (pool.size downTo 1).toList()
        var r = fnv1a("spinForMe:$seed") % weights.sum().toULong()
        for ((m, w) in pool.zip(weights)) {
            if (r < w.toULong()) return SpinForMePick(m.id, m.categories.first(), pool.size)
            r -= w.toULong()
        }
        return null
    }

    // ---- Gap 3: episode ranking ----

    fun rankEpisodes(catalog: TasteCatalog, state: TasteState, nowDay: Long, limit: Int = EPISODE_LIMIT, decisions: TasteDecisions = TasteDecisions.DEFAULT): List<RankedEpisode> {
        val md = Model(catalog, state, nowDay, decisions)
        val best = LinkedHashMap<String, Pair<Double, String>>()
        for (m in md.movies) {
            if (md.personal[m.id]?.notInterested == true) continue
            val s = md.score(m, withRecent = false)
            for (e in m.episodeIds) {
                val cur = best[e]
                if (cur == null || s > cur.first || (s == cur.first && m.title < md.byId.getValue(cur.second).title)) best[e] = s to m.id
            }
        }
        return best.entries
            .sortedWith(compareByDescending<Map.Entry<String, Pair<Double, String>>> { it.value.first }.thenBy { md.episodeRank[it.key] ?: 1_000_000 })
            .take(limit)
            .map { RankedEpisode(it.key, it.value.first, listOf(Reason.WeCovered(it.value.second))) }
    }

    // ---- Gap 4: Movies-tab rows and the watch-before reminder (reminder ships in 1.3) ----

    /** The "Because you liked X" anchor: highest positive signal among 4+ star or loved movies (tie: title). */
    fun becauseYouLikedAnchor(md: Model): String? {
        if (!md.personalize) return null
        return md.sig.entries
            .filter { (mid, v) -> mid in md.byId && v > 0 && ((md.personal[mid]?.halfStars ?: 0) >= REWATCH_MIN_HALF_STARS || mid in md.loved) }
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { md.byId.getValue(it.key).title })
            .firstOrNull()?.key
    }

    fun rows(catalog: TasteCatalog, state: TasteState, nowDay: Long, seed: Int = 0, decisions: TasteDecisions = TasteDecisions.DEFAULT): List<MoviesRow> {
        val md = Model(catalog, state, nowDay, decisions)
        val out = ArrayList<MoviesRow>()
        if (!state.onboarded && !state.onboardingDismissed) {
            when (if (state.existingUser) decisions.onboardingExistingUsers else "sheet") {
                "card" -> out += MoviesRow.OnboardingCard
                "sheet" -> out += MoviesRow.OnboardingSheet
            }
        }
        out += MoviesRow.ForYou
        val anchor = becauseYouLikedAnchor(md)
        if (anchor != null && related(catalog, state, anchor, nowDay, seed, decisions = decisions).showRow) out += MoviesRow.BecauseYouLiked(anchor)
        if (md.personalize) {
            val wl = md.movies.count { md.personal[it.id]?.status == WatchState.WANT_TO_WATCH && availability(it, md.services).first == 1.0 }
            if (wl > 0) out += MoviesRow.WatchlistOnServices(wl)
        }
        out += MoviesRow.AllMovies
        return out
    }

    fun reminder(catalog: TasteCatalog, state: TasteState, nowDay: Long, upcoming: List<UpcomingEpisode>, seed: Int = 0, decisions: TasteDecisions = TasteDecisions.DEFAULT): ReminderPick? {
        val md = Model(catalog, state, nowDay, decisions)
        if (!state.remindersOn || !md.personalize) return null
        state.lastReminderDay?.let { if (nowDay - it < REMINDER_MIN_GAP_DAYS) return null }
        val top = md.ranked(seed).take(SPIN_FOR_ME_POOL).map { it.second.id }
        var best: Pair<Triple<Long, Int, Int>, ReminderPick>? = null
        for (u in upcoming) {
            val m = md.byId[u.movieId] ?: continue
            val e = md.personal[u.movieId] ?: TasteEntry()
            if (e.notInterested || e.status == WatchState.WATCHED || (e.halfStars ?: 0) != 0) continue
            if (u.episodeDay - nowDay !in REMINDER_LEAD_DAYS) continue
            val onList = e.status == WatchState.WANT_TO_WATCH
            if (!onList && m.id !in top) continue
            val key = Triple(u.episodeDay, if (onList) 0 else 1, top.indexOf(m.id).takeIf { it >= 0 } ?: 99)
            val b = best
            if (b == null || compareValuesBy(key, b.first, { it.first }, { it.second }, { it.third }) < 0) {
                best = key to ReminderPick(m.id, u.episodeDay, if (onList) "onWatchlist" else "forYou")
            }
        }
        return best?.second
    }

    // ---- Gap 5: reset ----

    /** Clears what only exists to tune taste (loved, kept spins, Not for me). The user's own records stay. */
    fun resetTaste(state: TasteState): TasteState = state.copy(
        lovedMovies = emptyList(),
        keptSpins = emptyList(),
        personal = LinkedHashMap<String, TasteEntry>().apply {
            for ((k, e) in state.personal) {
                val e2 = e.copy(notInterested = false)
                if (!e2.isEmpty) put(k, e2)
            }
        },
    )

    // ---- Gap 6: Letterboxd import ----

    fun normTitle(title: String): String {
        var t = title.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"')
        t = Normalizer.normalize(t, Normalizer.Form.NFKD)
        t = t.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() && Character.getType(it) != Character.COMBINING_SPACING_MARK.toInt() && Character.getType(it) != Character.ENCLOSING_MARK.toInt() }.lowercase()
        t = t.replace("&", " and ")
        t = t.replace("'", "").replace(Regex("[^a-z0-9 ]+"), " ")
        t = t.replace(Regex("\\s+"), " ").trim()
        if (t.startsWith("the ")) t = t.substring(4)
        return t
    }

    fun matchMovie(catalog: TasteCatalog, name: String, year: Int): String? {
        val key = normTitle(name)
        val same = catalog.movies.filter { normTitle(it.title) == key }
        val exact = same.filter { it.year == year }
        if (exact.size == 1) return exact[0].id
        val near = same.filter { abs(it.year - year) == 1 }
        return if (exact.isEmpty() && near.size == 1) near[0].id else null
    }

    /** Python `int(str)` for the CSV Year column (surrounding whitespace allowed). */
    private fun pyInt(s: String): Int = s.trim().toInt()

    /** Existing in-app data (Not for me included) always wins; the import only fills gaps. */
    fun letterboxdImport(catalog: TasteCatalog, state: TasteState, files: LetterboxdFiles): LetterboxdResult {
        val personal = LinkedHashMap(state.personal)
        var addedHalf = 0
        var addedWatched = 0
        var addedWant = 0
        val unmatched = ArrayList<LetterboxdUnmatched>()
        val skipped = ArrayList<LetterboxdSkipped>()
        fun get(mid: String) = personal.getOrPut(mid) { TasteEntry() }
        fun blocked(file: String, row: LetterboxdRow, mid: String): Boolean {
            if (personal[mid]?.notInterested == true) {
                skipped += LetterboxdSkipped(file, row.name, pyInt(row.year), mid, "notForMe")
                return true
            }
            return false
        }
        fun match(file: String, row: LetterboxdRow): String? {
            val mid = matchMovie(catalog, row.name, pyInt(row.year))
            if (mid == null) unmatched += LetterboxdUnmatched(file, row.name, pyInt(row.year))
            return mid
        }
        for (row in files.ratings) {
            val mid = match("ratings", row) ?: continue
            if (blocked("ratings", row, mid)) continue
            var e = get(mid)
            if ((e.halfStars ?: 0) == 0) {
                val hs = Math.rint(row.rating!!.trim().toDouble() * 2).toInt().coerceIn(1, 10)
                e = e.copy(halfStars = hs); addedHalf++
            }
            if (e.status != WatchState.WATCHED) { e = e.copy(status = WatchState.WATCHED); addedWatched++ }
            personal[mid] = e
        }
        for (row in files.watched) {
            val mid = match("watched", row) ?: continue
            if (blocked("watched", row, mid)) continue
            val e = get(mid)
            if (e.status != WatchState.WATCHED) { personal[mid] = e.copy(status = WatchState.WATCHED); addedWatched++ }
        }
        for (row in files.watchlist) {
            val mid = match("watchlist", row) ?: continue
            if (blocked("watchlist", row, mid)) continue
            val e = get(mid)
            if (e.status == null && (e.halfStars ?: 0) == 0) { personal[mid] = e.copy(status = WatchState.WANT_TO_WATCH); addedWant++ }
        }
        val cleaned = LinkedHashMap<String, TasteEntry>().apply { personal.forEach { (k, v) -> if (!v.isEmpty) put(k, v) } }
        return LetterboxdResult(cleaned, LetterboxdAdded(addedHalf, addedWatched, addedWant), unmatched, skipped)
    }

    // ---- Gap 7: Where to Watch rows and deal badges (no prices) ----

    private fun days(from: String, to: String): Long = ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to))

    fun offers(movie: TasteMovie, services: Collection<String>, today: String, offerLinks: Map<String, String>): Offers {
        val st = movie.streaming ?: TasteStreaming()
        val updated = st.updated
        val rows = ArrayList<Pair<String, String>>()
        val seen = HashSet<Pair<String, String>>()
        fun add(type: String, name: String) {
            val k = (if (type != "buy") type else "rent") to brandKey(name)
            if (seen.add(k)) rows += type to name
        }
        val svc = services.map(::brandKey).toSet()
        st.stream.filter { brandKey(it) in svc }.forEach { add("included", it) }
        st.free.filter { brandKey(it) in svc }.forEach { add("included", it) }
        st.free.filter { brandKey(it) !in svc }.forEach { add("free", it) }
        st.stream.filter { brandKey(it) !in svc }.forEach { add("stream", it) }
        st.rent.forEach { add("rent", it) }
        st.buy.forEach { add("buy", it) }
        val badge = mapOf("included" to "yourService", "free" to "freeWithAds", "rent" to "rentOrBuy", "buy" to "rentOrBuy")
        val out = rows.map { (type, name) ->
            OfferRow(
                type = type,
                provider = name,
                badge = if (updated != null) badge[type] else null,
                offerUrl = if (type == "stream") offerLinks[brandKey(name)] else null,
            )
        }
        return Offers(
            asOf = updated,
            showAsOf = updated != null && days(updated, today) > STALE_AFTER_DAYS,
            badgesHidden = updated == null,
            rows = out,
        )
    }

    // ---- Gap 8: optional on-device "why" sentence validator ----

    val WHY_EXTRA_BANNED = listOf(
        "\\$", "\\bprices?\\b", "\\bcosts?\\b", "\\brent(al|ing)?\\b", "\\bbuy\\b", "\\bsubscri(be|ption)\\b",
        "\\btrial\\b", "\\bdeals?\\b", "\\boffers?\\b", "https?://", "\\bwww\\.", "\\bsign ?up\\b",
    ).map { Regex(it) }

    private val ONE_SENTENCE = Regex("[.!?]\\s+\\S")
    private val ALL_CAPS = Regex("\\b[A-Z]{4,}\\b")
    private val NUMBER = Regex("\\d+s?")

    /** First failing rule wins: length, oneSentence, emoji, allCaps, bannedPhrase, money, provider, otherTitle, number. */
    fun validateWhy(text: String, ctx: WhyContext, bannedPatterns: List<String>): WhyCheck {
        val t = text.trim()
        if (t.isEmpty() || t.codePointCount(0, t.length) > WHY_MAX_CHARS) return WhyCheck(false, "length")
        if (ONE_SENTENCE.containsMatchIn(t)) return WhyCheck(false, "oneSentence")
        if (t.codePoints().anyMatch { it > 0xFFFF || it in 0x2600..0x27BF }) return WhyCheck(false, "emoji")
        if (ALL_CAPS.containsMatchIn(t)) return WhyCheck(false, "allCaps")
        val low = t.lowercase()
        if (bannedPatterns.any { Regex(it, setOf(RegexOption.IGNORE_CASE)).containsMatchIn(low) }) return WhyCheck(false, "bannedPhrase")
        if (WHY_EXTRA_BANNED.any { it.containsMatchIn(low) }) return WhyCheck(false, "money")
        for (p in ctx.providers) {
            if (Regex("\\b" + Regex.escape(p.lowercase()) + "\\b").containsMatchIn(low)) return WhyCheck(false, "provider")
        }
        val allowed = buildSet {
            add(ctx.movie.title.lowercase())
            ctx.anchor?.let { add(it.title.lowercase()) }
        }
        for (title in ctx.catalogTitles) {
            val tl = title.lowercase()
            if (tl in allowed || tl.length < 5) continue
            if (Regex("(?<![a-z0-9])" + Regex.escape(tl) + "(?![a-z0-9])").containsMatchIn(low)) return WhyCheck(false, "otherTitle")
        }
        val years = listOfNotNull(ctx.movie.year, ctx.anchor?.year).toSet()
        val okNums = years.map { "$it" }.toSet() + years.map { "${Math.floorDiv(it, 10) * 10}s" } + years.map { "${Math.floorMod(Math.floorDiv(it, 10), 10)}0s" }
        for (n in NUMBER.findAll(low)) if (n.value !in okNums) return WhyCheck(false, "number")
        return WhyCheck(true, null)
    }
}
