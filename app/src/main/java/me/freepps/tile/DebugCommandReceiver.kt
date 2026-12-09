package me.freepps.tile

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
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
            try {
                if (!BUSY.compareAndSet(false, true)) {
                    DebugCommandStore.writeError(appContext, command, "BUSY", "命令正在执行")
                    return@execute
                }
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
        val suppliedToken = intent.getStringExtra(EXTRA_TOKEN)

        // token 命令用于让 shell 获取 token，不要求 token 本身。
        // 接收器仅在 debug 构建启用；release 构建完全不可用。
        if (command == "token") {
            val token = DebugCommandStore.getOrCreateToken(context)
                .getOrElse {
                    DebugCommandStore.writeError(context, command, "TOKEN_FAILED", it.message ?: "token 生成失败")
                    return
                }
            writeOk(context, command, listOf("token=$token"))
            return
        }

        if (!DebugCommandStore.validateToken(context, suppliedToken)) {
            DebugCommandStore.writeError(context, command, "INVALID_TOKEN", "token 无效或缺失")
            return
        }

        when (command) {
            "help" -> writeOk(context, command, HELP_LINES)
            "version" -> writeOk(
                context,
                command,
                listOf(
                    "package=${context.packageName}",
                    "versionName=${versionName(context)}",
                    "versionCode=${versionCode(context)}",
                    "debugApi=1",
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
        var lastError: String? = null
        var applied = false
        for (attempt in 0 until 3) {
            val result = ModuleConfigExporter.export(
                context = context,
                places = places.items,
                tasks = tasks.items,
                travelMode = AppPreferences.loadTravelMode(context),
                isSnapshotCurrent = { true },
            )
            if (result.isSuccess && result.getOrThrow().applied) {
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
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            DebugCommandStore.writeError(context, "set-notification", "PERMISSION", "缺少通知权限")
            return
        }
        val intent = if (enabled) NotificationState.enabledIntent(context) else NotificationState.disabledIntent(context)
        context.startService(intent)
        AppPreferences.saveNotificationEnabled(context, enabled)
        NotificationState.broadcastPreferencesChanged(context)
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
        val config = TaskTestSupport.readModuleConfig().getOrElse {
            DebugCommandStore.writeError(context, "task-recheck", "ROOT_READ_FAILED", it.message ?: "读取模块配置失败")
            return
        }
        val historyBefore = TaskTestSupport.historyTail(5000).getOrDefault("").lineSequence().count()
        val receipt = TaskTestSupport.applyRawBundle(config).getOrElse {
            DebugCommandStore.writeError(context, "task-recheck", "APPLY_FAILED", it.message ?: "回写配置失败")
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
        if (arg.isBlank()) {
            DebugCommandStore.writeError(context, "task-run", "INVALID_ARG", "缺少任务 id")
            return
        }
        val config = TaskTestSupport.readModuleConfig().getOrElse {
            DebugCommandStore.writeError(context, "task-run", "ROOT_READ_FAILED", it.message ?: "读取模块配置失败")
            return
        }
        val task = TaskTestSupport.findTask(config.tasks, arg)
        if (task == null) {
            DebugCommandStore.writeError(context, "task-run", "TASK_NOT_FOUND", "任务不存在: $arg")
            return
        }
        val beforeFree = RootUtils.runRootCommand("cat /data/adb/freepps/free 2>/dev/null || true", 6)
            .getOrDefault("").trim()
        val (dow, hhMm) = TaskTestSupport.todayDowAndHhMm()
        val tempId = "__cli_test_${System.currentTimeMillis()}__"
        val tempName = "CLI测试-${task.name.ifBlank { arg }}"
        val tempTask = "$tempId|1|TIME|$dow|$hhMm||${task.action}|$tempName\n"
        val historyBefore = TaskTestSupport.historyTail(5000).getOrDefault("").lineSequence().count()

        val applyResult = TaskTestSupport.applyRawBundle(tempTask, config.places, config.settings)
        if (applyResult.isFailure) {
            DebugCommandStore.writeError(
                context,
                "task-run",
                "APPLY_FAILED",
                applyResult.exceptionOrNull()?.message ?: "临时配置写入失败",
            )
            return
        }
        delay(2000)
        val afterFree = RootUtils.runRootCommand("cat /data/adb/freepps/free 2>/dev/null || true", 6)
            .getOrDefault("").trim()
        val historyAfter = TaskTestSupport.historyTail(5000).getOrDefault("")
        val allLines = historyAfter.lineSequence().toList()
        val newLines = allLines.drop(historyBefore.coerceAtMost(allLines.size)).filter { it.contains(tempName) }

        val restoreResult = TaskTestSupport.applyRawBundle(config)
        val restored = restoreResult.isSuccess

        val lines = mutableListOf<String>()
        lines += "originalTask=${task.raw}"
        lines += "tempTask=${tempTask.trim()}"
        lines += "beforeFree=$beforeFree"
        lines += "afterFree=$afterFree"
        lines += "restored=$restored"
        lines += "newLines=${newLines.size}"
        lines += "--- new task_history lines ---"
        lines += newLines
        if (!restored) {
            lines += "restoreError=${restoreResult.exceptionOrNull()?.message ?: "未知错误"}"
        }
        writeOk(context, "task-run", lines)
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
        const val EXTRA_TOKEN = "token"
        private const val TAG = "DebugCommand"
        private val BUSY = AtomicBoolean(false)
        private val debugScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val HELP_LINES = listOf(
            "token | 获取当前安装 token（仅 debug 构建）",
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
            "task-recheck | 原样回写配置触发时间任务重算",
            "task-run <id> | 用临时任务测试指定任务的执行（会真实改变 PPS 状态）",
            "调用方式: am broadcast -n <pkg>/.DebugCommandReceiver -a $ACTION --es cmd <command> [--es token <token>]",
        )
    }
}
