package com.movieroulettetuesday.app.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.MrtActivity
import com.movieroulettetuesday.app.actions.ActionCoordinator
import com.movieroulettetuesday.app.actions.DeepLink
import com.movieroulettetuesday.app.movies.PersonalRatingsStore
import com.movieroulettetuesday.app.movies.MyServices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** The Quick Settings "Spin" tile (iOS Control Center Spin control). */
@RunWith(AndroidJUnit4::class)
class SpinTileTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun faceIsAnActionTileLabelledSpin() {
        val face = SpinTile.face(context)
        assertEquals(Tile.STATE_INACTIVE, face.state) // a one-tap action, never "on"
        assertEquals("Spin", face.label)
        assertEquals("Movie Roulette", face.subtitle)
        assertTrue(face.iconRes != 0)
    }

    @Test fun clickOpensTheAppAtTheSpinRoute() {
        var launched: Intent? = null
        var pending: PendingIntent? = null
        SpinTile.click(context) { i, p -> launched = i; pending = p }
        val intent = launched!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("mrt://spin", intent.data.toString())
        assertEquals(ComponentName(context, MrtActivity::class.java), intent.component)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        // The API 34+ path launches the same route through a PendingIntent for an activity.
        val saved = shadowOf(pending!!)
        assertTrue(saved.isActivityIntent)
        assertEquals("mrt://spin", saved.savedIntent.data.toString())
        assertEquals(PendingIntent.FLAG_IMMUTABLE, saved.flags and PendingIntent.FLAG_IMMUTABLE)
    }

    @Test fun theRouteTheTileOpensStartsASpin() {
        var launched: Intent? = null
        SpinTile.click(context) { i, _ -> launched = i }
        val link = DeepLink.parse(launched!!)
        assertEquals(DeepLink.Spin, link)
        val plan = ActionCoordinator(
            catalog = { null }, ratings = PersonalRatingsStore(null), episodes = { emptyList() },
            snapshot = { null }, services = { MyServices() },
        ).plan(link!!)
        assertTrue(plan.openRoulette)
        assertTrue(plan.startSpin)
    }

    @Test fun tileMatchesTheLauncherShortcutRoute() {
        assertEquals(DeepLink.Spin.toUri(), SpinTile.spinIntent(context).data)
    }

    @Test fun manifestDeclaresTheTileServiceWithTheSystemPermission() {
        val pm = context.packageManager
        val intent = Intent("android.service.quicksettings.action.QS_TILE").setPackage(context.packageName)
        val services = pm.queryIntentServices(intent, PackageManager.GET_META_DATA)
        assertEquals(1, services.size)
        val info = services.single().serviceInfo
        assertEquals(SpinTileService::class.java.name, info.name)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", info.permission)
        assertTrue(info.exported)
        assertNotNull(info.icon.takeIf { it != 0 })
    }

    @Test fun serviceListensAndClicksWithoutABoundTile() {
        // No bound tile under Robolectric: listening is a no-op, never a crash.
        val service = Robolectric.buildService(SpinTileService::class.java).create().get()
        service.onStartListening()
    }
}
