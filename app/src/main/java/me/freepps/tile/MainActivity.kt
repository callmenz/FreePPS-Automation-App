package me.freepps.tile

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.ui.FreePPSApp
import me.freepps.tile.util.NotificationState

class MainActivity : ComponentActivity() {

    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private var pendingNotificationEnable = false
    private var notificationEnabledRequested = false
    private var notificationPreferenceReceiver: android.content.BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        notificationEnabledRequested = AppPreferences.loadNotificationEnabled(this)

        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            pendingNotificationEnable = false
            if (granted) {
                notificationEnabledRequested = true
                AppPreferences.saveNotificationEnabled(this, true)
                startService(NotificationState.enabledIntent(this))
            }
            NotificationState.broadcastPreferencesChanged(this)
        }

        setContent {
            FreePPSApp(
                requestNotificationPermission = { requestNotificationPermission() },
                notificationEnabledRequested = notificationEnabledRequested,
            )
        }

        notificationPreferenceReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                pendingNotificationEnable = false
                notificationEnabledRequested = AppPreferences.loadNotificationEnabled(context)
            }
        }
        ContextCompat.registerReceiver(
            this,
            notificationPreferenceReceiver,
            IntentFilter(NotificationState.ACTION_PREFERENCES_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onDestroy() {
        notificationPreferenceReceiver?.let { runCatching { unregisterReceiver(it) } }
        super.onDestroy()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            notificationEnabledRequested = true
            AppPreferences.saveNotificationEnabled(this, true)
            startService(NotificationState.enabledIntent(this))
            NotificationState.broadcastPreferencesChanged(this)
            return
        }
        pendingNotificationEnable = true
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
