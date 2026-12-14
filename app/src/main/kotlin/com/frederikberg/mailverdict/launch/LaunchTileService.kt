package com.frederikberg.mailverdict.launch

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** A Quick Settings tile that opens the app on one [action] of [ExternalLaunch]. */
abstract class LaunchTileService(
    private val action: String,
) : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val intent = ExternalLaunch.intentFor(this, action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
            )
        } else {
            // The PendingIntent overload exists from Android 14 only; older versions have just this one.
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}

class NewMessageTileService : LaunchTileService(ExternalLaunch.ACTION_NEW_MESSAGE)

class OpenTicketsTileService : LaunchTileService(ExternalLaunch.ACTION_OPEN_TICKETS)

class NewAssistantChatTileService : LaunchTileService(ExternalLaunch.ACTION_NEW_ASSISTANT_CHAT)
