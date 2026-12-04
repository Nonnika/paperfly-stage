package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** User-added system shortcut. It only opens the app's normal validated entry. */
class WorkbenchTileService : TileService() {
    override fun onStartListening() {
        qsTile?.let {
            it.label = "开放工作台"
            it.state = Tile.STATE_INACTIVE
            it.updateTile()
        }
    }

    // The Intent overload is required only on Android 11–13; Android 14+ always uses PendingIntent.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
