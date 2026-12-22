package sk.tiktoklive.reader2026.tile

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import sk.tiktoklive.reader2026.MainActivity

/** Dlaždica v rýchlych nastaveniach: otvorí čítačku. */
class LiveTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            label = "CitajNahlas LIVE"
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }
    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        startActivityAndCollapse(pi)
    }
}
