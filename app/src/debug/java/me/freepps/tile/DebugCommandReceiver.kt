package me.freepps.tile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.data.FakeFreePpsData
import me.freepps.tile.util.DebugCommandStore
import me.freepps.tile.util.ModuleConfigExporter
import me.freepps.tile.util.ModuleConfigSync
import me.freepps.tile.util.configSignature
import me.freepps.tile.util.NotificationAccess
import me.freepps.tile.util.NotificationState
import me.freepps.tile.util.PpsController
import me.freepps.tile.util.RootUtils
import me.freepps.tile.util.TaskTestSupport
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.measureTimeMillis

class DebugCommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val command = intent.getStringExtra(EXTRA_CMD)?.trim().orEmpty()
        if (command.isBlank()) return

        val pending = goAsync()
        val appContext = context.applicationContext
        val scope = debugScope
        scope.execute {
            val started = System.currentTimeMillis()
            if (!BUSY.compareAndSet(false, true)) {
                android.util.Log.w(TAG, "已有调试命令在运行")
                pending.finish()
                return@execute
            }
            try {
                if (!DebugCommandStore.begin(appContext, command)) {
                    DebugCommandStore.writeError(appContext, command, "OUTPUT_UNAVAILABLE", "结果目录不可用")
                    return@execute
                }
                withTimeout(25_000) {
                    executeCommand(appContext, intent, command)
                }
            } catch (e: Exception) {
                val code = if (e.message?.contains("timed out") == true) "TIMEOUT" else "EXCEPTION"
                DebugCommandStore.writeError(appContext, command, code, e.message ?: "命令执行失败")
            } finally {
                BUSY.set(false)
                val elapsed = System.currentTimeMillis() - started
                android.util.Log.i(TAG, "debug command $command completed in ${elapsed}ms")
                pending.finish()
            }
        }
    }

    private suspend fun executeCommand(
        context: Context,
        intent: Intent,
        command: String,
    ) {
        val args = intent.getStringExtra(EXTRA_ARG)?.trim().orEmpty()
        val args2 = intent.getStringExtra(EXTRA_ARG2)?.trim().orEmpty()

        when (command) {
            "help" -> writeOk(context, command, HELP_LINES)
            "version" -> writeOk(
                context,
                command,
                listOf(
                    "package=${context.packageName}",
                    "versionName=${versionName(context)}",
                    "versionCode=${versionCode(context)}",
                    "debugApi=2",
                ),
            )
            "state" -> commandState(context)
            "config" -> commandConfig(context)
            "wifi" -> commandWifi(context)
            "log" -> commandLog(context, args)
            "toggle" -> commandToggle(context)
            "set-state" -> commandSetState(context, args, args2)
            "sync-config" -> commandSyncConfig(context)
            "set-notification" -> commandSetNotification(context, args)
            "task-list" -> commandTaskList(context, args)
            "task-recheck" -> commandTaskRecheck(context)
            "task-run" -> commandTaskRun(context, args)
            else -> DebugCommandStore.writeError(context, command, "UNKNOWN_COMMAND", "未知命令: $command")
        }
    }

    private suspend fun commandState(context: Context) {
        val root = RootUtils.isRootAvailable()
        val state = PpsController.read()
        val moduleState = ModuleConfigExporter.readRuntimeState().getOrElse { "" }
            .lineSequence().firstOrNull { it.startsWith("last_manual_ts=") }.orEmpty()
        writeOk(
            context,
            "state",
            listOf(
                "state=${state.name}",
                "root=$root",
                "module_state=$moduleState",
            ),
        )
    }

    private fun commandConfig(context: Context) {
        val places = AppPreferences.loadPlaces(context, FakeFreePpsData.places())
        val tasks = AppPreferences.loadTasks(context, FakeFreePpsData.tasks())
        val array = JSONArray()
        tasks.items.take(20).forEach { task ->
            array.put(
                JSONObject().apply {
                    put("id", task.id)
                    put("name", task.name)
                    put("enabled", task.enabled)
                    put("trigger", task.trigger.name)
                    put("action", task.action.name)
                },
            )
        }
        writeOk(
            context,
            "config",
            listOf(
                "places=${places.items.size}",
                "tasks=${tasks.items.size}",
                "travelMode=${AppPreferences.loadTravelMode(context)}",
                "manualProtect=${AppPreferences.loadManualProtect(context)}",
                "placesCorrupted=${places.corrupted}",
                "tasksCorrupted=${tasks.corrupted}",
                "tasksSample=$array",
            ),
        )
    }

    private fun commandWifi(context: Context) {
        val result = RootUtils.getCurrentWifiInfo()
        val info = result.getOrElse {
            DebugCommandStore.writeError(context, "wifi", "WIFI_FAILED", it.message ?: "读取 WiFi 失败")
            return
        }
        writeOk(
            context,
            "wifi",
            listOf(
                "connected=${info.connected}",
                "ssid=${info.ssid}",
                "bssid=${info.bssid}",
                "state=${info.state}",
            ),
        )
    }

    private fun commandLog(context: Context, arg: String) {
        val lines = arg.toIntOrNull()?.coerceIn(1, 500) ?: 80
        val history = ModuleConfigExporter.readHistory(lines).getOrElse { "" }
        val events = ModuleConfigExporter.readEvents(lines).getOrElse { "" }
        writeOk(
            context,
            "log",
            buildList {
                add("--- task_history.log ($lines) ---")
                addAll(history.lineSequence().toList())
                add("--- wifi_events.log ($lines) ---")
                addAll(events.lineSequence().toList())
            },
        )
    }

    private suspend fun commandToggle(context: Context) {
        val result = PpsController.toggle()
        if (result.isFailure) {
            val message = result.exceptionOrNull()?.message ?: "切换失败"
            DebugCommandStore.writeError(context, "toggle", "TOGGLE_FAILED", message)
            return
        }
        PpsController.refreshTile(context)
        writeOk(
            context,
            "toggle",
            listOf(
                "result=${result.getOrThrow().name}",
                "state=${PpsController.read().name}",
            ),
        )
    }

    private suspend fun commandSetState(context: Context, action: String, mode: String) {
        val normalized = action.uppercase()
        if (normalized !in setOf("LOCK", "PAUSE", "TOGGLE")) {
            DebugCommandStore.writeError(context, "set-state", "INVALID_ACTION", "action 必须是 LOCK/PAUSE/TOGGLE")
            return
        }
        val normalizedMode = mode.ifBlank { "manual" }.lowercase()
        if (normalizedMode !in setOf("manual", "auto")) {
            DebugCommandStore.writeError(context, "set-state", "INVALID_MODE", "mode 必须是 manual/auto")
            return
        }
        val receipt = RootUtils.controlAction(normalized, normalizedMode).getOrElse {
            DebugCommandStore.writeError(context, "set-state", "ACTION_FAILED", it.message ?: "写入失败")
            return
        }
        PpsController.refreshTile(context)
        writeOk(
            context,
            "set-state",
            listOf(
                "receipt=$receipt",
                "state=${PpsController.read().name}",
            ),
        )
    }

    private suspend fun commandSyncConfig(context: Context) {
        if (!AppPreferences.isBootstrapDone(context) || AppPreferences.isBootstrapPending(context)) {
            DebugCommandStore.writeError(context, "sync-config", "CONFIG_NOT_READY", "请先在应用内完成配置导入")
            return
        }
        val places = AppPreferences.loadPlaces(context, FakeFreePpsData.places())
        val tasks = AppPreferences.loadTasks(context, FakeFreePpsData.tasks())
        if (places.corrupted || tasks.corrupted) {
            DebugCommandStore.writeError(
                context,
                "sync-config",
                "CONFIG_CORRUPTED",
                "本地配置损坏，拒绝同步",
            )
            return
        }
        if (!RootUtils.isRootAvailable()) {
            DebugCommandStore.writeError(context, "sync-config", "ROOT_UNAVAILABLE", "root 权限不可用")
            return
        }
        val travelMode = AppPreferences.loadTravelMode(context)
        val config = ModuleConfigSync.Config(
            configSignature(places.items, tasks.items, travelMode), places.items, tasks.items, travelMode,
        )
        fun isCurrent() = AppPreferences.isBootstrapDone(context) &&
            !AppPreferences.isBootstrapPending(context) && config.matchesStored(
                AppPreferences.loadPlaces(context, emptyList()),
                AppPreferences.loadTasks(context, emptyList()),
                AppPreferences.loadTravelMode(context),
            )
        var lastError: String? = null
        var applied = false
        for (attempt in 0 until 3) {
            val result = ModuleConfigExporter.export(
                context = context,
                places = config.places,
                tasks = config.tasks,
                travelMode = config.travelMode,
                isSnapshotCurrent = ::isCurrent,
            )
            if (result.isSuccess) {
                if (!result.getOrThrow().applied) {
                    DebugCommandStore.writeError(context, "sync-config", "CONFIG_CHANGED", "本地配置已变化，请重新同步")
                    return
                }
                applied = true
                break
            }
            val failure = result.exceptionOrNull()
            lastError = failure?.message ?: "同步失败"
            val retryable = (failure as? ModuleConfigExporter.ExportFailure)?.retryable ?: true
            if (!retryable || attempt == 2) break
            kotlinx.coroutines.delay(500)
        }
        if (!applied) {
            DebugCommandStore.writeError(context, "sync-config", "SYNC_FAILED", lastError ?: "同步失败")
            return
        }
        writeOk(context, "sync-config", listOf("result=applied"))
    }

    private fun commandSetNotification(context: Context, arg: String) {
        val enabled = when (arg.lowercase()) {
            "on" -> true
            "off" -> false
            else -> {
                DebugCommandStore.writeError(context, "set-notification", "INVALID_ARG", "arg 必须是 on/off")
                return
            }
        }
        if (enabled && NotificationState.access(context) != NotificationAccess.ALLOWED) {
            DebugCommandStore.writeError(context, "set-notification", "PERMISSION", "请在系统中允许应用及状态通知类别")
            return
        }
        NotificationState.setEnabled(context, enabled)
        writeOk(context, "set-notification", listOf("enabled=$enabled"))
    }

    private suspend fun commandTaskList(context: Context, arg: String) {
        val config = TaskTestSupport.readModuleConfig().getOrElse {
            DebugCommandStore.writeError(context, "task-list", "ROOT_READ_FAILED", it.message ?: "读取模块配置失败")
            return
        }
        val tasks = TaskTestSupport.parseTasks(config.tasks)
        val filtered = if (arg.isBlank()) tasks else tasks.filter { it.id == arg }
        if (arg.isNotBlank() && filtered.isEmpty()) {
            DebugCommandStore.writeError(context, "task-list", "TASK_NOT_FOUND", "任务不存在: $arg")
            return
        }
        val placeNames = TaskTestSupport.placeNames(config.places)
        val runtime = TaskTestSupport.readRaw("/data/adb/freepps/runtime_state").getOrDefault("")
        val currentPlace = runtime.lineSequence().firstOrNull { it.startsWith("current_place=") }.orEmpty()
        val currentSsid = runtime.lineSequence().firstOrNull { it.startsWith("current_ssid=") }.orEmpty()
        val settings = config.settings.lineSequence().associate { line ->
            val sep = line.indexOf('=')
            if (sep > 0) line.substring(0, sep).trim() to line.substring(sep + 1).trim() else "" to ""
        }
        val lines = mutableListOf<String>()
        lines += "count=${filtered.size}"
        lines += currentPlace
        lines += currentSsid
        lines += "travel_mode=${settings["travel_mode"].orEmpty()}"
        lines += "manual_protect=${settings["manual_protect"].orEmpty()}"
        filtered.forEachIndexed { index, task ->
            lines += "task[$index].id=${task.id}"
            lines += "task[$index].raw=${task.raw}"
            lines += "task[$index].enabled=${task.enabled}"
            lines += "task[$index].trigger=${task.trigger}"
            lines += "task[$index].days=${task.days}"
            lines += "task[$index].time=${task.time}"
            lines += "task[$index].placeId=${task.placeId}"
            lines += "task[$index].placeName=${placeNames[task.placeId].orEmpty()}"
            lines += "task[$index].action=${task.action}"
            lines += "task[$index].name=${task.name}"
        }
        writeOk(context, "task-list", lines)
    }

    private suspend fun commandTaskRecheck(context: Context) {
        val historyBefore = TaskTestSupport.historyTail(5000).getOrDefault("").lineSequence().count()
        val receipt = RootUtils.recheckModuleTasks().getOrElse {
            DebugCommandStore.writeError(context, "task-recheck", "RECHECK_FAILED", it.message ?: "重算失败")
            return
        }
        delay(1500)
        val historyAfter = TaskTestSupport.historyTail(5000).getOrDefault("")
        val allLines = historyAfter.lineSequence().toList()
        val newLines = allLines.drop(historyBefore.coerceAtMost(allLines.size))
        writeOk(
            context,
            "task-recheck",
            buildList {
                add("receipt=$receipt")
                add("historyBefore=$historyBefore")
                add("historyAfter=${allLines.size}")
                add("newLines=${newLines.size}")
                add("--- new task_history lines ---")
                addAll(newLines)
            },
        )
    }

    private suspend fun commandTaskRun(context: Context, arg: String) {
        val before = PpsController.read()
        val receipt = RootUtils.testModuleTask(arg).getOrElse {
            DebugCommandStore.writeError(context, "task-run", "TASK_FAILED", it.message ?: "任务测试失败")
            return
        }
        PpsController.refreshTile(context)
        writeOk(context, "task-run", listOf(
            "taskId=$arg",
            "receipt=$receipt",
            "before=${before.name}",
            "after=${PpsController.read().name}",
        ))
    }

    private fun writeOk(context: Context, command: String, lines: List<String>) {
        DebugCommandStore.writeResult(
            context = context,
            command = command,
            lines = lines,
            success = true,
            durationMs = 0,
        )
    }

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    private fun versionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }.getOrDefault(0L)

    private fun CoroutineScope.execute(block: suspend CoroutineScope.() -> Unit) {
        launch(block = block)
    }

    companion object {
        const val ACTION = "me.freepps.tile.DEBUG_COMMAND"
        const val EXTRA_CMD = "cmd"
        const val EXTRA_ARG = "arg"
        const val EXTRA_ARG2 = "arg2"
        private const val TAG = "DebugCommand"
        private val BUSY = AtomicBoolean(false)
        private val debugScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val HELP_LINES = listOf(
            "help | 显示本帮助",
            "version | 显示 App 与调试接口版本",
            "state | 显示 PPS 状态与 root 可用性",
            "config | 显示地点/任务/设置摘要",
            "wifi | 显示当前 WiFi 信息",
            "log [lines] | 显示模块日志尾部（1..500）",
            "toggle | 切换 PPS 状态",
            "set-state <LOCK|PAUSE|TOGGLE> [manual|auto] | 明确写入状态",
            "sync-config | 将 App 配置同步到模块",
            "set-notification <on|off> | 开关通知",
            "task-list [id] | 查看模块完整任务配置",
            "task-recheck | 请求时间任务重算",
            "task-run <id> | 测试指定任务的 PPS 动作（会真实改变状态）",
            "调试接收器要求调用者拥有 android.permission.DUMP 权限",
        )
    }
}
