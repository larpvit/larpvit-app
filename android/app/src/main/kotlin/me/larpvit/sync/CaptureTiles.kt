package me.larpvit.sync

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import me.larpvit.LarpApp
import me.larpvit.MainActivity
import me.larpvit.data.captureTarget
import me.larpvit.data.weekOf
import me.larpvit.ui.Capture
import java.time.LocalDateTime

/**
 * The two quick settings tiles. Each opens the app on the class that's on (or just ended),
 * the camera or the point field already open; the tile's second line names that class.
 */
abstract class CaptureTile(private val action: String) : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val snapshot = (applicationContext as LarpApp).repo.state.value.snapshot
        val at = snapshot?.let { captureTarget(weekOf(it), LocalDateTime.now(), it.calendar) }
        tile.state = if (at != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = at?.name
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::open) else open()
    }

    private fun open() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}

class SnapTile : CaptureTile(Capture.Snap)

class PointTile : CaptureTile(Capture.Write)
