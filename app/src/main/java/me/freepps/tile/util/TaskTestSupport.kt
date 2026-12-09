package me.freepps.tile.util

import java.util.Calendar

/**
 * 任务 CLI 测试用的原始配置读写工具。
 *
 * 直接读写模块 task/place/settings 的原始字节，并通过 control.sh apply-all 回写，
 * 让 CLI 可以复用模块自身的任务引擎（SIGUSR1 触发 handle_time_tasks）。
 */
object TaskTestSupport {
    private const val DATA_DIR = "/data/adb/freepps"
    private const val TASK_CONFIG = "$DATA_DIR/task_config"
    private const val PLACE_CONFIG = "$DATA_DIR/place_config"
    private const val SETTINGS_CONFIG = "$DATA_DIR/settings_config"

    data class ModuleConfig(
        val tasks: String,
        val places: String,
        val settings: String,
    )

    data class TaskLine(
        val raw: String,
        val id: String,
        val enabled: String,
        val trigger: String,
        val days: String,
        val time: String,
        val placeId: String,
        val action: String,
        val name: String,
    )

    fun readModuleConfig(): Result<ModuleConfig> = runCatching {
        ModuleConfig(
            tasks = readRaw(TASK_CONFIG).getOrThrow(),
            places = readRaw(PLACE_CONFIG).getOrThrow(),
            settings = readRaw(SETTINGS_CONFIG).getOrThrow(),
        )
    }

    fun readRaw(path: String): Result<String> =
        RootUtils.readRootFileBase64(path)

    fun historyTail(lines: Int): Result<String> =
        RootUtils.readRootFileWithRotation("$DATA_DIR/task_history.log", lines)

    fun applyRawBundle(config: ModuleConfig): Result<String> {
        if (config.tasks.isEmpty() && config.places.isEmpty() && config.settings.isEmpty()) {
            return Result.failure(IllegalArgumentException("配置内容为空"))
        }
        val bundle = buildString {
            append(encodePayload("tasks", config.tasks))
            append(encodePayload("places", config.places))
            append(encodePayload("settings", config.settings))
        }
        return RootUtils.applyConfigBundle(bundle)
    }

    fun applyRawBundle(tasks: String, places: String, settings: String): Result<String> =
        applyRawBundle(ModuleConfig(tasks, places, settings))

    fun parseTasks(tasksRaw: String): List<TaskLine> =
        tasksRaw.lineSequence().mapNotNull { parseTask(it) }.toList()

    fun findTask(tasksRaw: String, id: String): TaskLine? =
        parseTasks(tasksRaw).firstOrNull { it.id == id }

    fun placeNames(placesRaw: String): Map<String, String> =
        placesRaw.lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 5)
            if (parts.size >= 2 && parts[0].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()

    fun todayDowAndHhMm(): Pair<String, String> {
        val calendar = Calendar.getInstance()
        val dow = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
        val hh = calendar.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
        val mm = calendar.get(Calendar.MINUTE).toString().padStart(2, '0')
        return dow.toString() to "$hh:$mm"
    }

    private fun parseTask(line: String): TaskLine? {
        val trimmed = line.trimEnd('\r')
        if (trimmed.isBlank()) return null
        val parts = trimmed.split('|', limit = 8)
        if (parts.size != 8) return null
        return TaskLine(
            raw = trimmed,
            id = parts[0],
            enabled = parts[1],
            trigger = parts[2],
            days = parts[3],
            time = parts[4],
            placeId = parts[5],
            action = parts[6],
            name = parts[7],
        )
    }

    private fun encodePayload(kind: String, body: String): String {
        val encoded = android.util.Base64.encodeToString(
            body.toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP,
        )
        return "$kind:$encoded\n"
    }
}
