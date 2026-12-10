package com.movieroulettetuesday.app.taste

import com.movieroulettetuesday.app.data.AtomicFile
import com.movieroulettetuesday.app.data.CorruptFileQuarantine
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The 1.2 taste state that isn't a rating or watch status (those stay in PersonalRatingsStore).
 * Stored on the device only (filesDir/personalization.json); nothing is sent anywhere.
 */
@Serializable
data class Personalization(
    val version: Int = 1,
    /** "Personalize for me". Off keeps everything; turning it back on restores it. */
    val personalize: Boolean = true,
    /** Onboarding "pick 3 movies you love" (+1.0 each, never recommended back). */
    val lovedMovies: List<String> = emptyList(),
    /** Not for me, oldest first. */
    val notForMe: List<String> = emptyList(),
    /** Revealed picks the user didn't re-spin (MRT App, Dec 1): movie id + reveal day (epoch day). */
    val keptSpins: List<Kept> = emptyList(),
    val onboarded: Boolean = false,
    val onboardingDismissed: Boolean = false,
    /** Set once on the first 1.2 launch; null until then. Never recomputed. */
    val existingUser: Boolean? = null,
    /** 1.3 Spin options (gear on Roulette). Remembered until the user turns them off. */
    val spinOptions: SpinOptions = SpinOptions(),
) {
    @Serializable
    data class Kept(val movieId: String, val day: Long)

    fun isHidden(movieId: String) = movieId in notForMe
}

class PersonalizationStore(private val file: File?, private val clock: () -> Long = System::currentTimeMillis) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Personalization> = _state.asStateFlow()
    val value: Personalization get() = _state.value

    private fun load(): Personalization {
        val f = file ?: return Personalization()
        if (!f.isFile) return Personalization()
        return runCatching { json.decodeFromString(Personalization.serializer(), f.readText()) }.getOrElse {
            CorruptFileQuarantine.quarantine(f, clock())
            Personalization()
        }
    }

    @Synchronized
    fun update(f: (Personalization) -> Personalization) {
        val next = f(_state.value)
        if (next == _state.value) return
        _state.value = next
        file?.let { runCatching { AtomicFile.write(it, json.encodeToString(Personalization.serializer(), next).toByteArray()) } }
    }

    /** First 1.2 launch only: records whether this install already had data. Later calls do nothing. */
    fun markExistingUserOnce(hasData: () -> Boolean) {
        if (_state.value.existingUser != null) return
        update { it.copy(existingUser = hasData()) }
    }

    fun setSpinOptions(options: SpinOptions) = update { it.copy(spinOptions = options) }
    fun setPersonalize(on: Boolean) = update { it.copy(personalize = on) }
    fun hide(movieId: String) = update { if (movieId in it.notForMe) it else it.copy(notForMe = it.notForMe + movieId) }
    fun showAgain(movieId: String) = update { it.copy(notForMe = it.notForMe - movieId) }
    fun setLoved(ids: List<String>) = update { it.copy(lovedMovies = ids.distinct()) }

    /** Onboarding finished (with or without picks): loved movies, then onboarded. */
    fun finishOnboarding(loved: List<String>) = update { it.copy(lovedMovies = loved.distinct(), onboarded = true) }
    fun dismissOnboarding() = update { it.copy(onboardingDismissed = true) }

    fun recordKept(movieId: String, day: Long) = update { it.copy(keptSpins = (it.keptSpins + Personalization.Kept(movieId, day)).takeLast(MAX_KEPT)) }

    /** Reset My Taste (shared `reset_taste`): loved, kept spins and Not for me go; ratings, watchlist, services, flags stay. */
    fun resetTaste() = update { it.copy(lovedMovies = emptyList(), keptSpins = emptyList(), notForMe = emptyList()) }

    companion object {
        const val FILE_NAME = "personalization.json"
        const val MAX_KEPT = 200
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
