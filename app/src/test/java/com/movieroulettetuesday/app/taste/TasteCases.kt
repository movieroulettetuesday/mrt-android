package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.shared.SharedVectors
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.fail

/**
 * Loader for the pinned shared taste-model cases (repo `shared/personalization/`, hash-checked by
 * verifySharedContract against mrt-shared). Decoding ignores unknown keys (the fixture and the embedded
 * ranking catalog carry fields a v1 decoder doesn't know). Comparison: equal JSON, numbers within 1e-6.
 */
object TasteCases {
    const val TOLERANCE = 1e-6

    fun dir(): File = File(SharedVectors.root(), "personalization")

    fun file(name: String): JsonObject = Json.parseToJsonElement(File(dir(), name).readText()).jsonObject

    val fixtureJson: JsonObject by lazy { file("fixture.json") }

    /** The defaults every untagged case was built with. */
    fun decisionsOf(envelope: JsonObject): TasteDecisions {
        val d = envelope["decisions"]!!.jsonObject
        return TasteDecisions(d.s("onboardingExistingUsers")!!, d.b("rewatchDefault")!!, d.b("includeOffCatalog")!!)
    }

    /** Untagged cases run with [defaults]; a tagged case runs with its own switches applied (ports keep the same switch). */
    fun decisionsFor(case: JsonObject, defaults: TasteDecisions): TasteDecisions {
        val d = case["decisions"]?.jsonObject ?: return defaults
        return TasteDecisions(
            d.s("onboardingExistingUsers") ?: defaults.onboardingExistingUsers,
            d.b("rewatchDefault") ?: defaults.rewatchDefault,
            d.b("includeOffCatalog") ?: defaults.includeOffCatalog,
        )
    }

    /** Non-ranking files reference fixture.json by sha256; check it is the pinned one. */
    fun checkFixtureRef(envelope: JsonObject) {
        val ref = envelope["fixture"]!!.jsonObject
        assertEquals("fixture.json", ref.s("file"))
        val hash = MessageDigest.getInstance("SHA-256").digest(File(dir(), "fixture.json").readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("fixture sha256", ref.s("sha256"), hash)
    }

    // ---- decoding (unknown keys ignored) ----

    fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
    fun JsonObject.b(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
    fun JsonObject.i(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
    fun JsonObject.l(k: String): Long? = (this[k] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.names(k: String): List<String> =
        (this[k] as? JsonArray)?.map { el -> (el as? JsonObject)?.s("name") ?: el.jsonPrimitive.content }.orEmpty()
    private fun JsonObject.strs(k: String): List<String> = (this[k] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()

    fun movie(o: JsonObject) = TasteMovie(
        id = o.s("id")!!,
        title = o.s("title")!!,
        year = o.i("year")!!,
        genre = o.s("genre")!!,
        categories = o.strs("categories"),
        episodeIds = o.strs("episodeIds"),
        isInfamous = o.b("isInfamous") ?: false,
        streaming = (o["streaming"] as? JsonObject)?.let { st ->
            TasteStreaming(st.s("updated"), st.names("stream"), st.names("free"), st.names("rent"), st.names("buy"))
        },
        related = (o["related"] as? JsonArray)?.map { r -> r.jsonObject.let { RelatedRef(it.s("movieId"), it.i("tmdbId")) } }.orEmpty(),
    )

    fun catalog(o: JsonObject) = TasteCatalog(
        movies = o["movies"]!!.jsonArray.map { movie(it.jsonObject) },
        episodeOrder = o.strs("episodeOrder"),
        offCatalog = (o["offCatalog"] as? JsonObject)?.mapValues { (_, v) ->
            v.jsonObject.let { OffCatalogMovie(it.i("tmdbId")!!, it.s("title")!!, it.i("year")!!, it.s("genre")!!) }
        }.orEmpty(),
    )

    val fixture: TasteCatalog by lazy { catalog(fixtureJson) }

    val offerLinks: Map<String, String> by lazy {
        fixtureJson["offerLinks"]!!.jsonObject.filterKeys { !it.startsWith("_") }.mapValues { it.value.jsonPrimitive.content }
    }

    fun entry(o: JsonObject) = TasteEntry(o.i("halfStars"), o.s("status"), o.b("notInterested") ?: false)

    fun state(o: JsonObject) = TasteState(
        personal = LinkedHashMap<String, TasteEntry>().apply {
            (o["personal"] as? JsonObject)?.forEach { (k, v) -> put(k, entry(v.jsonObject)) }
        },
        keptSpins = (o["keptSpins"] as? JsonArray)?.map { it.jsonObject.let { k -> KeptSpin(k.s("movieId")!!, k.l("day")!!) } }.orEmpty(),
        lovedMovies = o.strs("lovedMovies"),
        services = o.strs("services"),
        recentSpins = (o["recentSpins"] as? JsonArray)?.map { it.jsonObject.s("movieId")!! }.orEmpty(),
        personalize = o.b("personalize") ?: true,
        rewatch = o.b("rewatch"),
        onboarded = o.b("onboarded") ?: false,
        onboardingDismissed = o.b("onboardingDismissed") ?: false,
        existingUser = o.b("existingUser") ?: false,
        remindersOn = o.b("remindersOn") ?: true,
        lastReminderDay = o.l("lastReminderDay"),
    )

    fun lbRows(o: JsonObject, k: String): List<LetterboxdRow> =
        (o[k] as? JsonArray)?.map { it.jsonObject.let { r -> LetterboxdRow(r.s("Name")!!, r.s("Year")!!, r.s("Rating")) } }.orEmpty()

    // ---- encoding the Kotlin outputs as the reference's JSON ----

    fun reason(r: Reason): JsonObject = buildJsonObject {
        when (r) {
            Reason.OnWatchlist -> put("kind", "onWatchlist")
            Reason.NotOnShowYet -> put("kind", "notOnShowYet")
            is Reason.BecauseYouLiked -> { put("kind", "becauseYouLiked"); put("movieId", r.movieId) }
            is Reason.OnYourServices -> { put("kind", "onYourServices"); put("provider", r.provider) }
            is Reason.FreeOn -> { put("kind", "freeOn"); put("provider", r.provider) }
            is Reason.FromEpisode -> { put("kind", "fromEpisode"); put("episodeId", r.episodeId) }
            is Reason.SameCategory -> { put("kind", "sameCategory"); put("categoryId", r.categoryId) }
            is Reason.SameGenre -> { put("kind", "sameGenre"); put("genre", r.genre) }
            is Reason.SameDecade -> { put("kind", "sameDecade"); put("decade", r.decade) }
            is Reason.RecommendedWith -> { put("kind", "recommendedWith"); put("movieId", r.movieId) }
            is Reason.WeCovered -> { put("kind", "weCovered"); put("movieId", r.movieId) }
        }
    }

    private fun reasons(rs: List<Reason>) = JsonArray(rs.map(::reason))

    fun ranked(list: List<RankedMovie>) = JsonArray(list.map { buildJsonObject { put("movieId", it.movieId); put("score", it.score); put("reasons", reasons(it.reasons)) } })

    fun related(r: RelatedResult) = buildJsonObject {
        put("items", JsonArray(r.items.map { i ->
            buildJsonObject {
                i.movieId?.let { put("movieId", it) }
                i.tmdbId?.let { put("tmdbId", it) }
                i.title?.let { put("title", it) }
                i.year?.let { put("year", it) }
                put("score", i.score)
                put("reasons", reasons(i.reasons))
            }
        }))
        put("showRow", r.showRow)
    }

    fun episodes(list: List<RankedEpisode>) = JsonArray(list.map { buildJsonObject { put("episodeId", it.episodeId); put("score", it.score); put("reasons", reasons(it.reasons)) } })

    fun rows(list: List<MoviesRow>) = JsonArray(list.map { r ->
        buildJsonObject {
            when (r) {
                MoviesRow.OnboardingSheet -> put("row", "onboardingSheet")
                MoviesRow.OnboardingCard -> put("row", "onboardingCard")
                MoviesRow.ForYou -> put("row", "forYou")
                MoviesRow.AllMovies -> put("row", "allMovies")
                is MoviesRow.BecauseYouLiked -> { put("row", "becauseYouLiked"); put("movieId", r.movieId) }
                is MoviesRow.WatchlistOnServices -> { put("row", "watchlistOnServices"); put("count", r.count) }
            }
        }
    })

    fun reminder(r: ReminderPick?): JsonElement = r?.let { buildJsonObject { put("movieId", it.movieId); put("episodeDay", it.episodeDay); put("because", it.because) } } ?: JsonNull

    fun spin(r: SpinForMePick?): JsonElement = r?.let { buildJsonObject { put("movieId", it.movieId); put("categoryId", it.categoryId); put("poolSize", it.poolSize) } } ?: JsonNull

    fun entryJson(e: TasteEntry) = buildJsonObject {
        e.halfStars?.takeIf { it != 0 }?.let { put("halfStars", it) }
        e.status?.let { put("status", it) }
        if (e.notInterested) put("notInterested", true)
    }

    fun personalJson(p: Map<String, TasteEntry>) = JsonObject(p.mapValues { entryJson(it.value) })

    fun letterboxd(r: LetterboxdResult) = buildJsonObject {
        put("personal", personalJson(r.personal))
        put("added", buildJsonObject { put("halfStars", r.added.halfStars); put("watched", r.added.watched); put("wantToWatch", r.added.wantToWatch) })
        put("unmatched", JsonArray(r.unmatched.map { buildJsonObject { put("file", it.file); put("Name", it.name); put("Year", it.year) } }))
        put("skipped", JsonArray(r.skipped.map { buildJsonObject { put("file", it.file); put("Name", it.name); put("Year", it.year); put("movieId", it.movieId); put("reason", it.reason) } }))
    }

    fun offers(o: Offers) = buildJsonObject {
        put("asOf", o.asOf?.let(::JsonPrimitive) ?: JsonNull)
        put("showAsOf", o.showAsOf)
        put("badgesHidden", o.badgesHidden)
        put("rows", JsonArray(o.rows.map { r ->
            buildJsonObject {
                put("type", r.type); put("provider", r.provider)
                put("badge", r.badge?.let(::JsonPrimitive) ?: JsonNull)
                r.offerUrl?.let { put("offerUrl", it) }
            }
        }))
    }

    fun why(w: WhyCheck) = buildJsonObject { put("ok", w.ok); put("rule", w.rule?.let(::JsonPrimitive) ?: JsonNull) }

    // ---- comparison ----

    /** Equal JSON (object key order ignored, array order kept), numbers within [TOLERANCE]. */
    fun assertJsonEquals(case: String, expected: JsonElement, actual: JsonElement) {
        val diff = diff("$", expected, actual)
        if (diff != null) fail("$case: $diff\n expected=$expected\n   actual=$actual")
    }

    private fun diff(path: String, e: JsonElement, a: JsonElement): String? = when {
        e is JsonNull || a is JsonNull -> if (e is JsonNull && a is JsonNull) null else "$path: $e != $a"
        e is JsonObject && a is JsonObject ->
            if (e.keys != a.keys) "$path keys ${e.keys} != ${a.keys}" else e.keys.firstNotNullOfOrNull { diff("$path.$it", e.getValue(it), a.getValue(it)) }
        e is JsonArray && a is JsonArray ->
            if (e.size != a.size) "$path size ${e.size} != ${a.size}" else e.indices.firstNotNullOfOrNull { diff("$path[$it]", e[it], a[it]) }
        e is JsonPrimitive && a is JsonPrimitive -> {
            val en = if (e.isString) null else e.doubleOrNull
            val an = if (a.isString) null else a.doubleOrNull
            when {
                en != null && an != null -> if (kotlin.math.abs(en - an) <= TOLERANCE) null else "$path: $en != $an"
                e.isString == a.isString && e.content == a.content -> null
                else -> "$path: $e != $a"
            }
        }
        else -> "$path: type ${e::class.simpleName} != ${a::class.simpleName}"
    }

    fun cases(envelope: JsonObject, key: String = "cases"): List<JsonObject> = envelope[key]!!.jsonArray.map { it.jsonObject }
}
