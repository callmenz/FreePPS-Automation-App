package me.freepps.tile.util

/** Debug CLI 所用的配置快照和日志读取。 */
object TaskTestSupport {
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

    fun readModuleConfig(): Result<ModuleConfig> = ModuleConfigExporter.readModuleSnapshot().map {
        ModuleConfig(it.tasksRaw, it.placesRaw, it.settingsRaw)
    }

    fun readRaw(path: String): Result<String> =
        RootUtils.readRootFileBase64(path)

    /** 与 App 日志页同一口径：优先当天/最新的按天文件，旧模块回落到 task_history.log。 */
    fun historyTail(lines: Int): Result<String> =
        ModuleConfigExporter.readHistory(lines)

    fun parseTasks(tasksRaw: String): List<TaskLine> =
        tasksRaw.lineSequence().mapNotNull { parseTask(it) }.toList()

    fun placeNames(placesRaw: String): Map<String, String> =
        placesRaw.lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 5)
            if (parts.size >= 2 && parts[0].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()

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
}
