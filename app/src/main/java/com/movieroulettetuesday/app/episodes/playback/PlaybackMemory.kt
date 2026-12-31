package com.movieroulettetuesday.app.episodes.playback

import com.movieroulettetuesday.app.data.KeyValueStore
import org.json.JSONObject

/** The playback speeds offered in the full player (1×, 1.25×, 1.5×, 2×). */
enum class PlaybackSpeed(val rate: Float, val label: String) {
    X1(1f, "1×"),
    X125(1.25f, "1.25×"),
    X15(1.5f, "1.5×"),
    X2(2f, "2×");

    companion object {
        /** The offered speed closest to [rate]; unknown or missing values fall back to 1×. */
        fun nearest(rate: Float?): PlaybackSpeed {
            if (rate == null || rate.isNaN() || rate <= 0f) return X1
            return entries.minByOrNull { kotlin.math.abs(it.rate - rate) } ?: X1
        }

        fun fromStored(raw: String?): PlaybackSpeed = nearest(raw?.toFloatOrNull())
    }
}

/**
 * 1.4: remembers the chosen playback speed and each episode's resume position on this device
 * (the app's private "mrt" preferences). Positions are one JSON object of guid → milliseconds.
 */
class PlaybackMemory(private val store: KeyValueStore) {
    fun speed(): PlaybackSpeed = PlaybackSpeed.fromStored(store.getString(SPEED_KEY))

    fun setSpeed(speed: PlaybackSpeed) = store.putString(SPEED_KEY, speed.rate.toString())

    fun position(guid: String): Long? = read()[guid]?.takeIf { it > 0 }

    fun savePosition(guid: String, positionMs: Long) {
        val map = read()
        if (positionMs <= 0) map.remove(guid) else map[guid] = positionMs
        write(map)
    }

    fun clearPosition(guid: String) {
        val map = read()
        if (map.remove(guid) != null) write(map)
    }

    private fun read(): MutableMap<String, Long> {
        val raw = store.getString(POSITIONS_KEY) ?: return LinkedHashMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return LinkedHashMap()
        val out = LinkedHashMap<String, Long>()
        obj.keys().forEach { k -> obj.optLong(k, 0L).takeIf { it > 0 }?.let { out[k] = it } }
        return out
    }

    private fun write(map: Map<String, Long>) {
        if (map.isEmpty()) {
            store.putString(POSITIONS_KEY, null)
            return
        }
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        store.putString(POSITIONS_KEY, obj.toString())
    }

    companion object {
        const val SPEED_KEY = "playback.speed"
        const val POSITIONS_KEY = "playback.positions"

        /** Minimum change in playback position between throttled writes while playing. */
        const val SAVE_INTERVAL_MS = 5_000L
        const val FINISHED_FRACTION = 0.95
        const val FINISHED_TAIL_MS = 30_000L

        /**
         * True when [positionMs] counts as finished: at or past 95% of [durationMs], or within the
         * last 30 s. Unknown duration (0) is never finished by position.
         */
        fun isFinished(positionMs: Long, durationMs: Long): Boolean {
            if (durationMs <= 0) return false
            if (positionMs >= durationMs * FINISHED_FRACTION) return true
            return durationMs - positionMs <= FINISHED_TAIL_MS
        }
    }
}
