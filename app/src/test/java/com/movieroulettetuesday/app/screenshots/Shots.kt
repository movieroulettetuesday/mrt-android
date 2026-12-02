package com.movieroulettetuesday.app.screenshots

import android.app.Activity
import android.graphics.Bitmap
import java.io.File
import org.junit.Assert.assertTrue

/** Robolectric (native graphics) PNGs of 1.2 screens, written to app/build/outputs/screenshots/1.2/ (kept out of git). */
object Shots {
    fun save(activity: Activity, name: String) {
        val root = activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val dir = File("build/outputs/screenshots/1.2").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name has pixels", bmp.width > 100 && bmp.height > 100)
    }
}
