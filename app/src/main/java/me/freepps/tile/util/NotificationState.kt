package me.freepps.tile.util

import android.content.Context
import android.content.Intent
import me.freepps.tile.data.AppPreferences

object NotificationState {
    const val NOTIFICATION_ID = 1

    const val ACTION_STATE_CHANGED = "me.freepps.tile.FREEPPS_STATE_CHANGED"
    const val ACTION_PREFERENCES_CHANGED = "me.freepps.tile.FREEPPS_NOTIFICATION_PREFERENCES_CHANGED"
    const val EXTRA_FREE_VALUE = "free_value"

    const val ACTION_REFRESH = "me.freepps.tile.FREEPPS_REFRESH_STATE"
    const val ACTION_ENABLE = "me.freepps.tile.FREEPPS_ENABLE_NOTIFICATION"
    const val ACTION_DISABLE = "me.freepps.tile.FREEPPS_DISABLE_NOTIFICATION"

    fun isEnabled(context: Context): Boolean = AppPreferences.loadNotificationEnabled(context)

    fun enabledIntent(context: Context): Intent =
        Intent(context, me.freepps.tile.RunFreePPSTileService::class.java).setAction(ACTION_ENABLE)

    fun disabledIntent(context: Context): Intent =
        Intent(context, me.freepps.tile.RunFreePPSTileService::class.java).setAction(ACTION_DISABLE)

    fun refreshIntent(context: Context): Intent =
        Intent(context, me.freepps.tile.RunFreePPSTileService::class.java).setAction(ACTION_REFRESH)

    fun broadcastPreferencesChanged(context: Context) {
        context.sendBroadcast(Intent(ACTION_PREFERENCES_CHANGED))
    }
}
