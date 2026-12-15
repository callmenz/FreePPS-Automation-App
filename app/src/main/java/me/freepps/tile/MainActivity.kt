package me.freepps.tile

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import me.freepps.tile.ui.FreePPSApp
import me.freepps.tile.util.NotificationAccess
import me.freepps.tile.util.NotificationState

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { finishNotificationRequest() }

    private val notificationSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { finishNotificationRequest() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            FreePPSApp(
                enableNotification = ::enableNotification,
                openNotificationSettings = ::openNotificationSettings,
            )
        }
    }

    private fun enableNotification() {
        when (NotificationState.access(this)) {
            NotificationAccess.ALLOWED -> NotificationState.setEnabled(this, true)
            NotificationAccess.PERMISSION_REQUIRED ->
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            NotificationAccess.APP_BLOCKED, NotificationAccess.CHANNEL_BLOCKED -> openNotificationSettings()
        }
    }

    private fun openNotificationSettings() {
        notificationSettingsLauncher.launch(NotificationState.settingsIntent(this))
    }

    private fun finishNotificationRequest() {
        if (NotificationState.access(this) == NotificationAccess.ALLOWED) {
            NotificationState.setEnabled(this, true)
        } else {
            NotificationState.broadcastPreferencesChanged(this)
        }
    }
}
