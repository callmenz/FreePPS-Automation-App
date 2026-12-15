package me.freepps.tile.util

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import me.freepps.tile.data.AppPreferences

enum class NotificationAccess { ALLOWED, PERMISSION_REQUIRED, APP_BLOCKED, CHANNEL_BLOCKED }

object NotificationState {
    const val NOTIFICATION_ID = 1
    const val CHANNEL_ID = "freepps_status_channel"

    const val ACTION_STATE_CHANGED = "me.freepps.tile.FREEPPS_STATE_CHANGED"
    const val ACTION_PREFERENCES_CHANGED = "me.freepps.tile.FREEPPS_NOTIFICATION_PREFERENCES_CHANGED"

    // 状态广播携带完整模块状态，避免只凭 free 值把 DISABLED/MISSING 误判为暂停。
    const val EXTRA_FREE_VALUE = "free_value"
    const val EXTRA_DISABLED = "disabled"
    const val EXTRA_MISSING = "missing"
    const val EXTRA_READ_FAILED = "read_failed"
    const val EXTRA_STATE = "state"

    const val STATE_LOCKED = "LOCKED"
    const val STATE_PAUSED = "PAUSED"
    const val STATE_DISABLED = "DISABLED"
    const val STATE_MODULE_MISSING = "MODULE_MISSING"
    const val STATE_READ_FAILED = "READ_FAILED"
    const val STATE_UNKNOWN = "UNKNOWN"

    const val ACTION_REFRESH = "me.freepps.tile.FREEPPS_REFRESH_STATE"
    const val ACTION_ENABLE = "me.freepps.tile.FREEPPS_ENABLE_NOTIFICATION"
    const val ACTION_DISABLE = "me.freepps.tile.FREEPPS_DISABLE_NOTIFICATION"

    fun isEnabled(context: Context): Boolean = AppPreferences.loadNotificationEnabled(context)

    fun access(context: Context): NotificationAccess {
        val manager = context.getSystemService(NotificationManager::class.java)
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val appEnabled = manager.areNotificationsEnabled()
        return classifyAccess(permissionGranted, appEnabled, manager.getNotificationChannel(CHANNEL_ID)?.importance)
    }

    internal fun classifyAccess(
        permissionGranted: Boolean,
        appEnabled: Boolean,
        channelImportance: Int?,
    ): NotificationAccess = when {
        !permissionGranted -> NotificationAccess.PERMISSION_REQUIRED
        !appEnabled -> NotificationAccess.APP_BLOCKED
        channelImportance == NotificationManager.IMPORTANCE_NONE -> NotificationAccess.CHANNEL_BLOCKED
        else -> NotificationAccess.ALLOWED
    }

    fun settingsIntent(context: Context): Intent {
        val intent = if (access(context) == NotificationAccess.CHANNEL_BLOCKED) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        return intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        AppPreferences.saveNotificationEnabled(context, enabled)
        if (enabled) {
            context.startService(enabledIntent(context))
        } else {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
        broadcastPreferencesChanged(context)
    }

    fun enabledIntent(context: Context): Intent =
        Intent(context, me.freepps.tile.RunFreePPSTileService::class.java).setAction(ACTION_ENABLE)

    fun refreshIntent(context: Context): Intent =
        Intent(context, me.freepps.tile.RunFreePPSTileService::class.java).setAction(ACTION_REFRESH)

    fun broadcastPreferencesChanged(context: Context) {
        context.sendBroadcast(
            Intent(ACTION_PREFERENCES_CHANGED).setPackage(context.packageName)
        )
    }
}
