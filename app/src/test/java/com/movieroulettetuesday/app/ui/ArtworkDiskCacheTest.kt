package com.movieroulettetuesday.app.ui

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkDiskCacheTest {
    private fun dirWith(vararg sizes: Int): Pair<File, List<File>> {
        val dir = Files.createTempDirectory("artwork").toFile()
        val files = sizes.mapIndexed { i, n ->
            File(dir, "f$i").apply { writeBytes(ByteArray(n)); setLastModified(1_000_000L + i * 1_000L) }
        }
        return dir to files
    }

    @Test fun underTheCapNothingIsDeleted() {
        val (dir, files) = dirWith(10, 10, 10)
        ArtworkLoader.trimDisk(dir, max = 30, trimTo = 15)
        assertTrue(files.all { it.exists() })
    }

    @Test fun overTheCapOldestGoFirstUntilTrimTarget() {
        val (dir, files) = dirWith(10, 10, 10, 10)
        ArtworkLoader.trimDisk(dir, max = 30, trimTo = 20)
        assertFalse(files[0].exists())
        assertFalse(files[1].exists())
        assertTrue(files[2].exists())
        assertTrue(files[3].exists())
        assertEquals(20L, dir.listFiles()!!.sumOf { it.length() })
    }

    @Test fun recentlyUsedFileSurvives() {
        val (dir, files) = dirWith(10, 10, 10, 10)
        files[0].setLastModified(9_000_000L) // read most recently
        ArtworkLoader.trimDisk(dir, max = 30, trimTo = 20)
        assertTrue(files[0].exists())
        assertFalse(files[1].exists())
        assertFalse(files[2].exists())
    }
}
