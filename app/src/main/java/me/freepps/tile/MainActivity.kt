package me.freepps.tile

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.ui.FreePPSApp
import me.freepps.tile.util.NotificationState

class MainActivity : ComponentActivity() {

    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                AppPreferences.saveNotificationEnabled(this, true)
                startService(NotificationState.enabledIntent(this))
            }
            NotificationState.broadcastPreferencesChanged(this)
        }

        setContent {
            FreePPSApp(
                requestNotificationPermission = { requestNotificationPermission() },
            )
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            AppPreferences.saveNotificationEnabled(this, true)
            startService(NotificationState.enabledIntent(this))
            NotificationState.broadcastPreferencesChanged(this)
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
