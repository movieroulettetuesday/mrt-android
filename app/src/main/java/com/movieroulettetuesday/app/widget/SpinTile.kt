package com.movieroulettetuesday.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.actions.DeepLink

/**
 * What the Quick Settings "Spin" tile shows and does. Android stand-in for the iOS 18 Control Center
 * "Spin" control: a one-tap action (never on/off) that opens the app and spins the wheel. Like the
 * iOS control, it cannot animate the spin itself, so it opens the app; the tile runs the same
 * `mrt://spin` route as the launcher shortcut and the "Spin Movie Roulette" Assistant phrase.
 */
object SpinTile {
    /** The tile never toggles: it is always the inactive "press me" look. */
    const val STATE = Tile.STATE_INACTIVE

    data class Face(val state: Int, val label: String, val subtitle: String, val iconRes: Int)

    fun face(context: Context): Face = Face(
        state = STATE,
        label = context.getString(R.string.tile_spin_label),
        subtitle = context.getString(R.string.tile_spin_subtitle),
        iconRes = R.drawable.ic_tile_spin,
    )

    /** The route the tile opens: `mrt://spin` into the single activity. */
    fun spinIntent(context: Context): Intent = DeepLink.Spin.intent(context)

    /** API 34+ requires a [PendingIntent] to start an activity from a tile. */
    fun spinPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(context, REQUEST_CODE, spinIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Tap: hands the spin route to [launch] (the service collapses the shade and starts it). */
    fun click(context: Context, launch: (intent: Intent, pending: PendingIntent) -> Unit) {
        launch(spinIntent(context), spinPendingIntent(context))
    }

    private const val REQUEST_CODE = 0x5b1
}

class SpinTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val face = SpinTile.face(this)
        tile.state = face.state
        tile.label = face.label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = face.subtitle
        tile.icon = Icon.createWithResource(this, face.iconRes)
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        // Opening an activity needs an unlocked device; the system asks first, then runs this.
        if (isLocked) unlockAndRun { launch() } else launch()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launch() = SpinTile.click(this) { intent, pending ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
