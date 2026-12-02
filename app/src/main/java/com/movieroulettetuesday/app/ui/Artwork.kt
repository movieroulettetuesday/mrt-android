package com.movieroulettetuesday.app.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.movieroulettetuesday.app.net.Http
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Small dependency-free artwork loader (iOS ArtworkLoader): memory LRU + disk cache under
 * cacheDir/artwork, HTTPS only, tries the candidate URLs best-first. Disabled under tests.
 */
object ArtworkLoader {
    @Volatile var diskDir: File? = null
    @Volatile var enabled: Boolean = true
    private val memory = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** Bitmaps are kept per decode size, so a list tile never holds a hero-sized bitmap. */
    fun cached(url: String, maxPx: Int): ImageBitmap? = memory.get(memoryKey(url, maxPx))

    private fun memoryKey(url: String, maxPx: Int) = "$maxPx|$url"

    /** Disk cache cap: trimmed oldest-first (by last use) to [DISK_TRIM_TO] once over [DISK_MAX]. */
    const val DISK_MAX = 64L * 1024 * 1024
    const val DISK_TRIM_TO = 48L * 1024 * 1024

    /** One download per URL at a time: rows sharing the show artwork wait for the same fetch. */
    private val inFlight = HashMap<String, CompletableDeferred<ByteArray?>>()

    /**
     * Transport step: `http://` becomes `https://` (same host and path; TLS or nothing, never a
     * cleartext fallback), then duplicates are dropped, since an upgraded URL can equal a later
     * candidate. A host without TLS just fails over to the next candidate, as on iOS (ATS).
     */
    fun transportURLs(urls: List<String>): List<String> =
        urls.mapNotNull { u ->
            when {
                u.startsWith("https://", ignoreCase = true) -> u
                u.startsWith("http://", ignoreCase = true) -> "https://" + u.substring(7)
                else -> null
            }
        }.distinct()

    suspend fun load(urls: List<String>, maxPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        for (url in transportURLs(urls)) {
            val key = memoryKey(url, maxPx)
            memory.get(key)?.let { return@withContext it }
            val bytes = fetchBytes(url) ?: continue
            val bmp = decode(bytes, maxPx) ?: continue
            memory.put(key, bmp)
            return@withContext bmp
        }
        null
    }

    private suspend fun fetchBytes(url: String): ByteArray? {
        runCatching { readDisk(url) }.getOrNull()?.let { return it }
        var owner = false
        val pending = synchronized(inFlight) {
            inFlight[url] ?: CompletableDeferred<ByteArray?>().also { inFlight[url] = it; owner = true }
        }
        if (!owner) return pending.await()
        val bytes = try {
            runCatching { Http.get(url, 15_000, accept = "image/*").also { writeDisk(url, it) } }.getOrNull()
        } finally {
            synchronized(inFlight) { inFlight.remove(url) }
        }
        pending.complete(bytes)
        return bytes
    }

    private fun decode(bytes: ByteArray, maxPx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }

    private fun key(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun readDisk(url: String): ByteArray? =
        diskDir?.let { File(it, key(url)) }?.takeIf { it.isFile }?.let { f ->
            f.setLastModified(System.currentTimeMillis()) // last use, for trimming
            f.readBytes()
        }

    private fun writeDisk(url: String, bytes: ByteArray) {
        val dir = diskDir ?: return
        runCatching { dir.mkdirs(); File(dir, key(url)).writeBytes(bytes); trimDisk(dir) }
    }

    /** Deletes least recently used files until the folder is at most [trimTo] bytes, once it passes [max]. */
    internal fun trimDisk(dir: File, max: Long = DISK_MAX, trimTo: Long = DISK_TRIM_TO) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= max) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= trimTo) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }
}

@Composable
fun ArtworkImage(
    urls: List<String>,
    size: Dp,
    placeholder: ImageVector,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = size / 6,
    contentDescription: String? = null,
) {
    val shape = RoundedCornerShape(cornerRadius)
    // Decode at the tile's own pixel size (was a fixed 600 px for every tile).
    val maxPx = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val image by produceState(initialValue = urls.firstNotNullOfOrNull { ArtworkLoader.cached(it, maxPx) }, urls, maxPx) {
        if (value == null) value = ArtworkLoader.load(urls, maxPx = maxPx)
    }
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val img = image
        if (img != null) {
            Image(img, contentDescription, Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Icon(placeholder, contentDescription, Modifier.size(size / 2.5f).testTag("artwork-placeholder"),
                tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}
