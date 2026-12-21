package me.freepps.tile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.util.NotificationState
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.RootStatus
import me.freepps.tile.util.RootUtils
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

class RunFreePPSTileService : TileService() {

    private data class ModuleState(
        val free: String,
        val disabled: Boolean,
        val missing: Boolean = false,
        val readFailed: Boolean = false,
        val readFailedMessage: String? = null,
    )

    private val prefsFileName = "tile_prefs"
    private val tileStateKey = "tile_state"
    private val tileTimeKey = "tile_time"
    private val missingMark = "__FREEPPS_MODULE_MISSING__"

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var cachedState: Pair<Long, ModuleState>? = null

    private val controlScript = "/data/adb/modules/FreePPS/control.sh"

    override fun onStartListening() {
        super.onStartListening()
        // 面板打开只做一次后台读取，2 秒内重复打开直接复用缓存
        refreshAsync(useCache = true)
    }

    override fun onClick() {
        // 必须快速返回：读取/写入/回读都在后台线程完成
        toggleAsync()
    }

    private fun refreshAsync(useCache: Boolean = false, stopId: Int = -1) {
        ioExecutor.execute {
            val state = if (useCache) readModuleStateCached() else readModuleState()
            mainHandler.post {
                applyState(state, showToast = false)
                if (stopId >= 0) stopSelf(stopId)
            }
        }
    }

    private fun toggleAsync(stopId: Int = -1) {
        ioExecutor.execute {
            val result = runCatching {
                // 读取、翻转、回读与手动保护时间由模块唯一入口完成
                RootUtils.runRootCommand(
                    "sh $controlScript action TOGGLE manual",
                    timeoutSeconds = 10,
                ).getOrThrow().trim()
            }
            mainHandler.post {
                result.onSuccess { receipt ->
                    val written = when {
                        receipt.startsWith("OK|TOGGLE|1|") -> "1"
                        receipt.startsWith("OK|TOGGLE|0|") -> "0"
                        else -> ""
                    }
                    if (written.isNotEmpty()) {
                        val state = ModuleState(written, disabled = false)
                        cachedState = System.currentTimeMillis() to state
                        applyState(state, showToast = true)
                    } else if (receipt.startsWith("ERR|disabled")) {
                        showToast(getString(R.string.pps_module_disabled))
                    } else if (receipt.startsWith("ERR|module_missing")) {
                        showToast(getString(R.string.pps_module_missing))
                    } else {
                        showToast(getString(R.string.pps_toggle_failed))
                    }
                }.onFailure { e ->
                    Log.e("toggle", "Failed to toggle FreePPS", e)
                    val rootError = e as? RootUtils.RootAccessException
                    if (rootError != null) {
                        // 不再统一提示“请检查 Root 授权”：直接说明是未安装 su / 被拒绝 / 等待授权超时
                        saveRootStatus(rootError.status)
                        showToast(rootError.message ?: rootError.status.message)
                    } else {
                        showToast(getString(R.string.pps_toggle_failed))
                    }
                }
                if (stopId >= 0) stopSelf(stopId)
            }
        }
    }

    private fun applyState(state: ModuleState, showToast: Boolean) {
        val locked = !state.missing && !state.disabled && !state.readFailed && state.free == "1"
        val message = when {
            state.missing -> getString(R.string.pps_module_missing)
            state.disabled -> getString(R.string.pps_module_disabled)
            state.readFailed -> state.readFailedMessage ?: getString(R.string.pps_state_unavailable)
            locked -> getString(R.string.pps_locked)
            else -> getString(R.string.pps_paused)
        }
        val tileState = if (locked) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE

        // 持久化、广播与通知都不依赖 qsTile：冷启动（SystemUI 未绑定）时也必须生效
        saveTileState(tileState, getCurrentTime())
        saveStatusMessage(message)
        if (!state.readFailed) {
            val cached = when {
                state.missing -> PpsState.MODULE_MISSING
                state.disabled -> PpsState.DISABLED
                locked -> PpsState.LOCKED
                else -> PpsState.PAUSED
            }
            AppPreferences.saveCachedPpsState(this, cached)
        }
        broadcastStateChanged(state)
        if (showToast) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
        if (NotificationState.isEnabled(this)) {
            updateNotification(message)
        }

        // 磁贴更新单独捕获异常；NPE 不得影响上面的通知/广播/持久化
        try {
            qsTile?.let { tile ->
                tile.state = tileState
                tile.updateTile()
            }
        } catch (e: Exception) {
            Log.e("applyFreeValue", "Failed to apply tile state", e)
        }
    }

    private fun readModuleState(): ModuleState {
        val result = RootUtils.runRootCommand(
            "if [ -f $controlScript ]; then sh $controlScript state; else echo $missingMark; fi",
            timeoutSeconds = 6,
        )
        if (result.isFailure) {
            val failure = result.exceptionOrNull()
            Log.e("readModuleState", "Failed to read module state", failure)
            val rootError = failure as? RootUtils.RootAccessException
            if (rootError != null) saveRootStatus(rootError.status)
            return ModuleState(
                free = "",
                disabled = false,
                readFailed = true,
                readFailedMessage = rootError?.message,
            )
        }
        val output = result.getOrDefault("").trim()
        if (output.contains(missingMark)) {
            return ModuleState(free = "", disabled = true, missing = true)
        }
        val free = Regex("""(?m)^free=([01])""").find(output)?.groupValues?.get(1)
        val disabled = Regex("""(?m)^disabled=1""").containsMatchIn(output)
        if (free == null) {
            // free=unknown / 输出不完整：视为读取失败，绝不能当成“已暂停”并广播 free=0
            return ModuleState(free = "", disabled = disabled, readFailed = true)
        }
        return ModuleState(free = free, disabled = disabled)
    }

    private fun readModuleStateCached(): ModuleState {
        val cached = cachedState
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.first < 2000) {
            return cached.second
        }
        val state = readModuleState()
        cachedState = now to state
        return state
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            intent?.let {
                when (it.action) {
                    "me.freepps.tile.FREEPPS_RUN_SCRIPT" -> refreshAsync(stopId = startId)
                    "me.freepps.tile.FREEPPS_UPDATE" -> toggleAsync(stopId = startId)
                    "me.freepps.tile.FREEPPS_ON" -> toggleAsync(stopId = startId)
                    NotificationState.ACTION_REFRESH -> refreshAsync(stopId = startId)
                    NotificationState.ACTION_ENABLE -> refreshAsync(stopId = startId)
                    NotificationState.ACTION_DISABLE -> {
                        NotificationState.setEnabled(this, false)
                        stopSelf(startId)
                    }
                    else -> {
                        Log.w("OnStartCommand", "Unknown action: ${it.action}")
                        stopSelf(startId)
                    }
                }
            } ?: run {
                Log.w("OnStartCommand", "Intent was null")
                stopSelf(startId)
            }

            super.onStartCommand(intent, flags, startId)
        } catch (e: Exception) {
            Log.e("OnStartCommandError", "Failed to process onStartCommand", e)
            super.onStartCommand(intent, flags, startId)
        }
    }

    /** 磁贴侧检测到的 Root 失败原因同步给首页缓存，下次打开 App 首帧就能显示对应提示。 */
    private fun saveRootStatus(status: RootStatus) {
        runCatching { AppPreferences.saveCachedRootStatus(this, status) }
            .onFailure { Log.e("saveRootStatus", "Failed to cache root status", it) }
    }

    private fun saveStatusMessage(message: String) {
        try {
            val sharedPreferences = getSharedPreferences(prefsFileName, Context.MODE_PRIVATE)
            sharedPreferences.edit().putString("last_toast_message", message).apply()
        } catch (e: Exception) {
            Log.e("saveStatusMessage", "Error saving status message", e)
        }
    }

    private fun showToast(message: String) {
        try {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            val sharedPreferences = getSharedPreferences(prefsFileName, Context.MODE_PRIVATE)
            sharedPreferences.edit().putString("last_toast_message", message).apply()
        } catch (e: Exception) {
            Log.e("ShowToastError", "Failed to show toast message: $message", e)
        }
    }

    private fun saveTileState(state: Int, time: String) {
        try {
            val sharedPreferences = getSharedPreferences(prefsFileName, Context.MODE_PRIVATE)
            sharedPreferences.edit().putInt(tileStateKey, state).putString(tileTimeKey, time).apply()
        } catch (e: Exception) {
            Log.e("SaveTileStateError", "Failed to save tile state", e)
        }
    }

    private fun getCurrentTime(): String {
        return try {
            val sdf = SimpleDateFormat("dd MMM | HH:mm:ss", Locale.getDefault())
            sdf.format(Date())
        } catch (e: Exception) {
            Log.e("GetCurrentTimeError", "Failed to get current time", e)
            "N/A"
        }
    }

    private fun broadcastStateChanged(state: ModuleState) {
        val stateName = when {
            state.missing -> NotificationState.STATE_MODULE_MISSING
            state.disabled -> NotificationState.STATE_DISABLED
            state.readFailed -> NotificationState.STATE_READ_FAILED
            state.free == "1" -> NotificationState.STATE_LOCKED
            state.free == "0" -> NotificationState.STATE_PAUSED
            else -> NotificationState.STATE_UNKNOWN
        }
        val intent = Intent(NotificationState.ACTION_STATE_CHANGED)
            .setPackage(packageName)
            .putExtra(NotificationState.EXTRA_FREE_VALUE, state.free)
            .putExtra(NotificationState.EXTRA_DISABLED, state.disabled)
            .putExtra(NotificationState.EXTRA_MISSING, state.missing)
            .putExtra(NotificationState.EXTRA_READ_FAILED, state.readFailed)
            .putExtra(NotificationState.EXTRA_STATE, stateName)
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (notificationManager.getNotificationChannel(NotificationState.CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        NotificationState.CHANNEL_ID,
                        getString(R.string.freepps_status),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = getString(R.string.notification_channel_description)
                    }
                    notificationManager.createNotificationChannel(channel)
                }
            }
        } catch (e: Exception) {
            Log.e("CreateNotificationError", "Failed to create notification channel", e)
        }
    }

    private fun updateNotification(lastToastMessage: String) {
        try {
            createNotificationChannel()

            val notificationIntent = Intent(this, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val onIntent = Intent(this, RunFreePPSTileService::class.java).apply {
                action = "me.freepps.tile.FREEPPS_ON"
            }
            val onPendingIntent = PendingIntent.getService(this, 2, onIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            // 刷新/关闭直接走 getService，避免从广播接收器后台 startService 被系统拒绝
            val refreshIntent = Intent(this, RunFreePPSTileService::class.java).apply {
                action = NotificationState.ACTION_REFRESH
            }
            val refreshPendingIntent = PendingIntent.getService(this, 4, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val closeIntent = Intent(this, RunFreePPSTileService::class.java).apply {
                action = NotificationState.ACTION_DISABLE
            }
            val closePendingIntent = PendingIntent.getService(this, 3, closeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val notification = NotificationCompat.Builder(this, NotificationState.CHANNEL_ID)
                .setContentTitle(getString(R.string.freepps_status))
                .setContentText(lastToastMessage)
                // 单色图标由系统着色，避免 Service 无法判断状态栏明暗时选错图标
                .setSmallIcon(R.drawable.ic_tile_icon)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingIntent)
                .addAction(R.drawable.ic_on, getString(R.string.toggle), onPendingIntent)
                .addAction(0, getString(R.string.refresh), refreshPendingIntent)
                .addAction(0, getString(R.string.close_notification), closePendingIntent)
                .setOngoing(true)
                .build()

            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(NotificationState.NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.e("updateNotification", "Error updating notification", e)
        }
    }

}

class NotificationClickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            when (intent.action) {
                "me.freepps.tile.FREEPPS_NOTIFICATION_CLICKED" -> {
                    Log.d("NotificationClickReceiver", "Notification clicked")
                }
                "me.freepps.tile.FREEPPS_REFRESH" -> {
                    Log.d("NotificationClickReceiver", "Refresh notification clicked")
                    val refreshIntent = NotificationState.refreshIntent(context)
                    context.startService(refreshIntent)
                }
                "me.freepps.tile.FREEPPS_CLOSE_NOTIFICATION" -> {
                    Log.d("NotificationClickReceiver", "Close notification clicked")
                    NotificationState.setEnabled(context, false)
                }
            }
        } catch (e: Exception) {
            Log.e("NotificationClickReceiver", "Error handling notification click", e)
        }
    }
}
