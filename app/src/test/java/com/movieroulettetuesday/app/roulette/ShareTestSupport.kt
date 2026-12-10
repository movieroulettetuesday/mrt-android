package com.movieroulettetuesday.app.roulette

/**
 * `FileProvider` keeps its parsed paths in a static map keyed by authority. Robolectric gives every test a
 * new cache directory, so a stale map from an earlier test would reject the new one. Real devices have one
 * cache directory for the life of the process, so only tests need this reset.
 */
fun resetFileProviderCache() {
    val f = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
    f.isAccessible = true
    (f.get(null) as MutableMap<*, *>).clear()
}
