package me.freepps.tile.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 模块用户日志的两类来源。 */
enum class LogKind(val baseName: String) {
    TASK_HISTORY("task_history"),
    WIFI_EVENTS("wifi_events"),
}

data class DayCounts(val taskCount: Int, val wifiCount: Int) {
    val total: Int get() = taskCount + wifiCount

    companion object {
        val EMPTY = DayCounts(0, 0)
    }
}

data class RawLogLine(val raw: String, val time: LocalDateTime?)

data class DayLogs(
    val date: LocalDate,
    val taskLines: List<RawLogLine> = emptyList(),
    val wifiLines: List<RawLogLine> = emptyList(),
) {
    val counts: DayCounts get() = DayCounts(taskLines.size, wifiLines.size)
}

/**
 * 日志文件契约：模块按本地日期写 `task_history-YYYY-MM-DD.log` / `wifi_events-YYYY-MM-DD.log`，
 * 旧版模块仍写 `*.log` 与 `*.log.1`。App 只读最近 7 个本地日期，并兼容旧文件。
 */
object LogPaths {
    const val KEEP_DAYS = 7
    const val DATA_DIR = "/data/adb/freepps"

    private val DATE_ONLY = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val DAILY_NAME = Regex("""^(task_history|wifi_events)-(\d{4}-\d{2}-\d{2})\.log$""")
    private val DATE_TIME_PREFIX = Regex("""^(\d{4}-\d{2}-\d{2}) (\d{2}):(\d{2}):(\d{2})""")
    private val TIME_ONLY_PREFIX = Regex("""^(\d{2}):(\d{2}):(\d{2})""")
    private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun fileFor(kind: LogKind, date: LocalDate): String =
        "$DATA_DIR/${kind.baseName}-$date.log"

    /** 旧版 256 KiB 轮转文件，只读兼容，不再写入。 */
    fun legacyFiles(kind: LogKind): List<String> = listOf(
        "$DATA_DIR/${kind.baseName}.log.1",
        "$DATA_DIR/${kind.baseName}.log",
    )

    fun cutoff(today: LocalDate): LocalDate = today.minusDays((KEEP_DAYS - 1).toLong())

    /** 由早到晚的 7 个日期。 */
    fun window(today: LocalDate): List<LocalDate> =
        (KEEP_DAYS - 1 downTo 0).map { today.minusDays(it.toLong()) }

    fun parseDate(raw: String): LocalDate? {
        if (!DATE_ONLY.matches(raw)) return null
        return runCatching { LocalDate.parse(raw) }.getOrNull()
    }

    /** 从按天文件名（可含目录）解析日期；旧文件名返回 null。 */
    fun parseDateFromName(name: String): LocalDate? {
        val base = name.substringAfterLast('/')
        val match = DAILY_NAME.matchEntire(base) ?: return null
        return parseDate(match.groupValues[2])
    }

    /** 解析行首完整时间戳；失败返回 null，由调用方回落到来源文件日期。 */
    fun parseTime(raw: String): LocalDateTime? {
        val match = DATE_TIME_PREFIX.find(raw) ?: return null
        val text = "${match.groupValues[1]} ${match.groupValues[2]}:" +
            "${match.groupValues[3]}:${match.groupValues[4]}"
        return runCatching { LocalDateTime.parse(text, DATE_TIME_FORMAT) }.getOrNull()
    }

    /** 旧日志或测试数据可能只有 `HH:mm:ss`，用于回落到来源文件日期。 */
    fun parseTimeOfDay(raw: String): LocalTime? {
        val match = TIME_ONLY_PREFIX.find(raw) ?: return null
        return runCatching {
            LocalTime.of(
                match.groupValues[1].toInt(),
                match.groupValues[2].toInt(),
                match.groupValues[3].toInt(),
            )
        }.getOrNull()
    }

    /** 卡片时间显示：只保留 HH:mm:ss；无法解析时返回 null。 */
    fun formatClock(raw: String): String? = parseTime(raw)?.toLocalTime()?.format(CLOCK_FORMAT)

    fun formatDateTime(value: LocalDateTime): String = value.format(DATE_TIME_FORMAT)

    /** 导出文件名：单日 `FreePPS-logs-YYYY-MM-DD.txt`，多日 `首日_末日`。 */
    fun exportFileName(dates: Collection<LocalDate>): String {
        val ordered = dates.distinct().sorted()
        require(ordered.isNotEmpty()) { "未选择导出日期" }
        return if (ordered.size == 1) {
            "FreePPS-logs-${ordered.first()}.txt"
        } else {
            "FreePPS-logs-${ordered.first()}_${ordered.last()}.txt"
        }
    }

    /** 只接受 App 自己生成的固定目录路径，避免把外部输入拼进 shell。 */
    fun isSafePath(path: String): Boolean =
        path.startsWith("$DATA_DIR/") &&
            !path.contains('\'') &&
            !path.contains('\n') &&
            !path.contains('\r')
}

internal data class LogSource(
    val path: String,
    val kind: LogKind,
    val date: LocalDate?,
)

/**
 * 读取/导出/删除按天日志。root 执行函数可注入，单元测试不需要真实 su。
 */
class ModuleLogStore(
    private val executeRoot: (command: String, timeoutSeconds: Long) -> Result<String> = { command, timeout ->
        RootUtils.runRootCommand(command, timeout)
    },
) {
    /**
     * 一次 root 命令读取 7 天窗口内的按天文件与旧文件。
     * 归组优先行首日期，失败回落来源文件日期；窗口外行丢弃。
     */
    fun load(today: LocalDate = LocalDate.now()): Result<Map<LocalDate, DayLogs>> = runCatching {
        val cutoff = LogPaths.cutoff(today)
        val sources = sourcesForWindow(today)
        val output = executeRoot(buildReadCommand(sources.map { it.path }), 20).getOrThrow()
        parseLogOutput(output, sources, cutoff, today)
    }

    /** 删除所选日期（整天、两类日志）；旧文件用 awk 过滤后临时文件原子替换。 */
    fun deleteDays(
        dates: Collection<LocalDate>,
        today: LocalDate = LocalDate.now(),
    ): Result<String> = runCatching {
        val ordered = dates.distinct().sorted()
        require(ordered.isNotEmpty()) { "未选择要删除的日期" }
        val cutoff = LogPaths.cutoff(today)
        require(ordered.all { it in cutoff..today }) { "只能删除最近 7 天的日志" }
        executeRoot(buildDeleteScript(ordered), 30).getOrThrow()
    }

    /** 兜底清理文件名日期早于 cutoff 的按天文件；旧版 `.log/.1` 不动。 */
    fun prune(cutoff: LocalDate): Result<Unit> =
        executeRoot(buildPruneCommand(cutoff), 15).map { }

    /** 单日导出：标题 + 生成时间 + 两段原始行。 */
    fun buildExport(
        date: LocalDate,
        logs: DayLogs?,
        generatedAt: LocalDateTime = LocalDateTime.now(),
    ): String = buildString {
        append("FreePPS 日志 ").append(date).append('\n')
        append("生成时间：").append(LogPaths.formatDateTime(generatedAt)).append('\n')
        appendExportSections(this, logs)
    }.trimEnd() + "\n"

    /** 多日导出：按日期升序分段，段内仍按两类日志组织。 */
    fun buildExport(
        dates: Collection<LocalDate>,
        logsByDay: Map<LocalDate, DayLogs>,
        generatedAt: LocalDateTime = LocalDateTime.now(),
    ): String {
        val ordered = dates.distinct().sorted()
        require(ordered.isNotEmpty()) { "未选择导出日期" }
        if (ordered.size == 1) {
            return buildExport(ordered.first(), logsByDay[ordered.first()], generatedAt)
        }
        return buildString {
            append("FreePPS 日志 ").append(ordered.first()).append(" 至 ").append(ordered.last()).append('\n')
            append("生成时间：").append(LogPaths.formatDateTime(generatedAt)).append('\n')
            ordered.forEach { date ->
                append("\n===== ").append(date).append(" =====\n")
                appendExportSections(this, logsByDay[date])
            }
        }.trimEnd() + "\n"
    }

    internal fun sourcesForWindow(today: LocalDate): List<LogSource> = buildList {
        // 旧文件整体早于按天文件，先读旧文件以保持同一天内的自然时间顺序。
        LogKind.entries.forEach { kind ->
            LogPaths.legacyFiles(kind).forEach { path -> add(LogSource(path, kind, null)) }
        }
        LogPaths.window(today).forEach { date ->
            LogKind.entries.forEach { kind -> add(LogSource(LogPaths.fileFor(kind, date), kind, date)) }
        }
    }

    internal fun buildReadCommand(paths: List<String>): String {
        require(paths.isNotEmpty())
        require(paths.all(LogPaths::isSafePath))
        return buildString {
            append("for f in")
            paths.forEach { append(" '").append(it).append('\'') }
            // cat 后补一个换行，避免文件末行无换行时与下一条 @@ 标记粘连。
            // cat 的诊断信息不混入日志内容；读取失败仍通过退出码上报。
            append("; do if [ -f \"\$f\" ]; then echo \"@@\$f\"; cat \"\$f\" 2>/dev/null || exit 1; echo; fi; done")
        }
    }

    internal fun buildDeleteScript(dates: List<LocalDate>): String {
        val ordered = dates.distinct().sorted()
        require(ordered.isNotEmpty())
        val joined = ordered.joinToString(" ")
        return buildString {
            append("set -eu\n")
            append("umask 077\n")
            append("DATES='").append(joined).append("'\n")
            // 先校验全部日期，避免参数异常时删到一半才退出。
            append("for d in \$DATES; do\n")
            append("  case \"\$d\" in [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]) ;; ")
            append("*) echo 'ERR|invalid_date' >&2; exit 2 ;; esac\n")
            append("done\n")
            LogKind.entries.forEach { kind ->
                ordered.forEach { date ->
                    append("rm -f '").append(LogPaths.fileFor(kind, date)).append("'\n")
                }
            }
            append("for f in")
            LogKind.entries.forEach { kind ->
                LogPaths.legacyFiles(kind).forEach { append(" '").append(it).append('\'') }
            }
            append("; do\n")
            append("  [ -f \"\$f\" ] || continue\n")
            append("  tmp=\"\$f.tmp.\$\$\"\n")
            append("  awk -v items=\"\$DATES\" 'BEGIN { n=split(items,a,\" \"); for (i=1;i<=n;i++) drop[a[i]]=1 } ")
            append("{ if (!(substr(\$0,1,10) in drop)) print }' \"\$f\" > \"\$tmp\" || { rm -f \"\$tmp\"; exit 1; }\n")
            append("  if [ -s \"\$tmp\" ]; then mv -f \"\$tmp\" \"\$f\" || exit 1; ")
            append("else rm -f \"\$tmp\"; rm -f \"\$f\" || exit 1; fi\n")
            append("done\n")
            append("exit 0\n")
        }
    }

    internal fun buildPruneCommand(cutoff: LocalDate): String = buildString {
        append("find ").append(LogPaths.DATA_DIR)
        append(" -maxdepth 1 -type f \\( -name 'task_history-*.log' -o -name 'wifi_events-*.log' \\)")
        append(" -print 2>/dev/null | while IFS= read -r f; do ")
        append("base=\${f##*/}; d=\${base#task_history-}; d=\${d#wifi_events-}; d=\${d%.log}; ")
        append("case \"\$d\" in [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]) ;; *) continue ;; esac; ")
        append("[ \"\$d\" \\< '").append(cutoff).append("' ] && rm -f \"\$f\"; ")
        append("done; true")
    }

    private fun appendExportSections(builder: StringBuilder, logs: DayLogs?) {
        builder.append('\n')
        builder.append("[执行历史] ").append(logs?.taskLines?.size ?: 0).append(" 条\n")
        val tasks = logs?.taskLines.orEmpty()
        if (tasks.isEmpty()) builder.append("无记录\n") else tasks.forEach { builder.append(it.raw).append('\n') }
        builder.append('\n')
        builder.append("[WiFi 事件] ").append(logs?.wifiLines?.size ?: 0).append(" 条\n")
        val events = logs?.wifiLines.orEmpty()
        if (events.isEmpty()) builder.append("无记录\n") else events.forEach { builder.append(it.raw).append('\n') }
    }

    companion object {
        private val LINE_TIME_ORDER = Comparator<RawLogLine> { a, b ->
            val left = a.time
            val right = b.time
            when {
                left == null && right == null -> 0
                left == null -> 1
                right == null -> -1
                else -> left.compareTo(right)
            }
        }

        /** 解析一次 root 读取输出；输出格式为 `@@路径` 分隔的若干文件内容。 */
        internal fun parseLogOutput(
            output: String,
            sources: List<LogSource>,
            cutoff: LocalDate,
            today: LocalDate,
        ): Map<LocalDate, DayLogs> {
            val sourceByPath = sources.associateBy { it.path }
            val grouped = LinkedHashMap<LocalDate, MutableDayLogs>()
            var current: LogSource? = null

            output.lineSequence().forEach { rawLine ->
                val line = rawLine.trimEnd('\r')
                if (line.startsWith("@@")) {
                    current = sourceByPath[line.removePrefix("@@").trim()]
                    return@forEach
                }
                if (line.isBlank()) return@forEach
                val source = current ?: return@forEach

                val parsedTime = LogPaths.parseTime(line)
                val date = parsedTime?.toLocalDate() ?: source.date ?: return@forEach
                // 行首日期解析成功但超出窗口时直接丢弃，不再回落到文件日期。
                if (date.isBefore(cutoff) || date.isAfter(today)) return@forEach

                val time = parsedTime ?: source.date?.let { sourceDate ->
                    LogPaths.parseTimeOfDay(line)?.let { LocalDateTime.of(sourceDate, it) }
                }
                val target = grouped.getOrPut(date) { MutableDayLogs() }
                val entry = RawLogLine(line, time)
                when (source.kind) {
                    LogKind.TASK_HISTORY -> target.tasks += entry
                    LogKind.WIFI_EVENTS -> target.events += entry
                }
            }

            return grouped.mapValues { (date, value) ->
                DayLogs(
                    date = date,
                    taskLines = value.tasks.sortedWith(LINE_TIME_ORDER),
                    wifiLines = value.events.sortedWith(LINE_TIME_ORDER),
                )
            }
        }

        private class MutableDayLogs {
            val tasks = mutableListOf<RawLogLine>()
            val events = mutableListOf<RawLogLine>()
        }
    }
}
