package me.freepps.tile.util

import android.content.Context
import android.util.Log
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel

/**
 * 将 App 的地点/任务/设置导出为模块可读取的配置文件，并在首次启动时导入模块配置。
 * 格式见模块 module/FORMAT.md。
 */
object ModuleConfigExporter {
    private const val MODULE_DIR = "/data/adb/modules/FreePPS"
    private const val DATA_DIR = "/data/adb/freepps"
    private const val MAX_TASKS = 500
    private const val MAX_PLACES = 500
    private const val MAX_PAYLOAD_CHARS = 400_000

    private val BSSID_REGEX = Regex("""([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}""")
    private val TIME_REGEX = Regex("""([01][0-9]|2[0-3]):[0-5][0-9]""")
    private val exportLock = Any()

    class ExportFailure(message: String, val retryable: Boolean = true) : Exception(message)

    data class ExportOutcome(
        val applied: Boolean,
        val taskCount: Int = 0,
        val placeCount: Int = 0,
    )

    data class ModuleSnapshot(
        val tasksRaw: String,
        val placesRaw: String,
        val settingsRaw: String,
        val version: Long? = null,
    ) {
        internal val syncStamp: String by lazy { calculateSyncStamp() }

        val hasContent: Boolean
            get() = tasksRaw.isNotBlank() || placesRaw.isNotBlank() || settingsRaw.isNotBlank()
    }

    data class ImportedConfig(
        val places: List<PlaceUiModel>,
        val tasks: List<TaskUiModel>,
        val travelMode: Boolean?,
        val manualProtect: Int?,
        val warnings: List<String>,
    )

    /**
     * 导出前读取模块现有配置，用于保留 manual_protect 与自动收集的 BSSID。
     * 模块缺失或读取失败时保留未完成的首次导入。旧模块缺少单个配置文件时该项为空。
     */
    fun readModuleSnapshot(): Result<ModuleSnapshot> {
        val response = RootUtils.readConfigSnapshot().getOrElse { return Result.failure(it) }
        if (response != null) {
            return runCatching {
                val fields = mutableMapOf<String, String>()
                response.lineSequence().forEach { line ->
                    val separator = line.indexOf(':')
                    require(separator > 0) { "模块快照格式错误" }
                    val name = line.substring(0, separator)
                    require(fields.put(name, line.substring(separator + 1)) == null) { "模块快照字段重复" }
                }
                fun decode(name: String): String {
                    val value = fields.getValue(name)
                    return String(android.util.Base64.decode(value, android.util.Base64.NO_WRAP), Charsets.UTF_8)
                }
                val version = fields.getValue("version").toLong()
                require(version >= 0) { "无效的模块配置版本" }
                ModuleSnapshot(decode("tasks"), decode("places"), decode("settings"), version)
            }
        }

        val tasks = RootUtils.readRootFileBase64("$DATA_DIR/task_config").getOrElse {
            return Result.failure(IllegalStateException("读取模块任务配置失败：${it.message}"))
        }
        val places = RootUtils.readRootFileBase64("$DATA_DIR/place_config").getOrElse {
            return Result.failure(IllegalStateException("读取模块地点配置失败：${it.message}"))
        }
        val settings = RootUtils.readRootFileBase64("$DATA_DIR/settings_config").getOrElse {
            return Result.failure(IllegalStateException("读取模块设置失败：${it.message}"))
        }
        return Result.success(ModuleSnapshot(tasks, places, settings))
    }

    /**
     * 解析模块配置。非法行丢弃并记录 warning，不抛出异常。
     */
    fun importSnapshot(snapshot: ModuleSnapshot): ImportedConfig {
        val warnings = mutableListOf<String>()

        val places = mutableListOf<PlaceUiModel>()
        val usedPlaceIds = mutableSetOf<String>()
        snapshot.placesRaw.lineSequence().forEachIndexed { index, rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) return@forEachIndexed
            if (line.count { it == '|' } != 4) {
                warnings += "地点第 ${index + 1} 行字段数量不正确，已跳过"
                return@forEachIndexed
            }
            val parts = line.split('|', limit = 5)
            if (parts.size != 5) {
                warnings += "地点第 ${index + 1} 行格式不正确，已跳过"
                return@forEachIndexed
            }
            val id = sanitizeId(parts[0])
            if (id.isBlank()) {
                warnings += "地点第 ${index + 1} 行缺少 id，已跳过"
                return@forEachIndexed
            }
            if (id in usedPlaceIds) {
                warnings += "地点 id「$id」重复，已跳过后续行"
                return@forEachIndexed
            }
            val ssid = decodeField(parts[2])
            if (ssid.isBlank()) {
                warnings += "地点「$id」缺少 SSID，已跳过"
                return@forEachIndexed
            }
            val bssids = parseBssids(parts[3])
            if (parts[3].isNotBlank() && bssids.size != parts[3].split(',').count { it.isNotBlank() }) {
                warnings += "地点「$id」包含无效 BSSID，已丢弃无效项"
            }
            val bssidCheck = when (parts[4].trim()) {
                "1" -> true
                "0" -> false
                else -> {
                    warnings += "地点「$id」的 bssidCheck 无效，已跳过"
                    return@forEachIndexed
                }
            }
            if (bssidCheck && bssids.isEmpty()) {
                warnings += "地点「$id」启用 BSSID 校验但没有 BSSID，需要重新连接该 WiFi 或关闭校验"
            }
            usedPlaceIds += id
            places += PlaceUiModel(
                id = id,
                name = parts[1],
                ssid = ssid,
                bssids = bssids,
                bssidCheck = bssidCheck,
            )
        }

        val tasks = mutableListOf<TaskUiModel>()
        val usedTaskIds = mutableSetOf<Long>()
        snapshot.tasksRaw.lineSequence().forEachIndexed { index, rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) return@forEachIndexed
            if (line.count { it == '|' } != 7) {
                warnings += "任务第 ${index + 1} 行字段数量不正确，已跳过"
                return@forEachIndexed
            }
            val parts = line.split('|', limit = 8)
            if (parts.size != 8) {
                warnings += "任务第 ${index + 1} 行格式不正确，已跳过"
                return@forEachIndexed
            }
            if (parts[0].isBlank()) {
                warnings += "任务第 ${index + 1} 行缺少 id，已跳过"
                return@forEachIndexed
            }
            val enabled = when (parts[1].trim()) {
                "1" -> true
                "0" -> false
                else -> {
                    warnings += "任务第 ${index + 1} 行 enabled 无效，已跳过"
                    return@forEachIndexed
                }
            }
            val trigger = when (parts[2].trim()) {
                "TIME" -> TaskTrigger.TIME
                "WIFI_CONNECT" -> TaskTrigger.WIFI_CONNECT
                "WIFI_DISCONNECT" -> TaskTrigger.WIFI_DISCONNECT
                else -> {
                    warnings += "任务第 ${index + 1} 行 trigger 无效，已跳过"
                    return@forEachIndexed
                }
            }
            val days = mutableSetOf<Int>()
            if (parts[3].isNotBlank()) {
                for (token in parts[3].split(',')) {
                    val day = token.trim().toIntOrNull()
                    if (day == null || day !in 1..7) {
                        warnings += "任务第 ${index + 1} 行星期无效，已跳过"
                        return@forEachIndexed
                    }
                    days += day
                }
            }
            val rawTime = parts[4].trim()
            val time = when {
                trigger == TaskTrigger.TIME -> {
                    if (!TIME_REGEX.matches(rawTime)) {
                        warnings += "任务第 ${index + 1} 行时间无效，已跳过"
                        return@forEachIndexed
                    }
                    rawTime
                }
                else -> ""
            }
            val action = when (parts[6].trim()) {
                "LOCK" -> TaskAction.LOCK
                "PAUSE" -> TaskAction.PAUSE
                else -> {
                    warnings += "任务第 ${index + 1} 行 action 无效，已跳过"
                    return@forEachIndexed
                }
            }
            var placeId = sanitizeId(parts[5]).ifBlank { null }
            var effectiveEnabled = enabled
            if (trigger != TaskTrigger.TIME) {
                if (placeId == null || placeId !in usedPlaceIds) {
                    if (enabled) {
                        warnings += "任务「${parts[7]}」缺少有效地点，已停用"
                    }
                    effectiveEnabled = false
                    placeId = null
                }
            } else if (placeId != null && placeId !in usedPlaceIds) {
                warnings += "任务「${parts[7]}」引用了不存在的地点，已改为不限定地点"
                placeId = null
            }
            tasks += TaskUiModel(
                id = allocateTaskId(parts[0], usedTaskIds),
                name = parts[7],
                enabled = effectiveEnabled,
                trigger = trigger,
                days = days,
                time = time,
                placeId = placeId,
                action = action,
            )
        }

        var travelMode: Boolean? = null
        var manualProtect: Int? = null
        snapshot.settingsRaw.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) return@forEach
            val separator = line.indexOf('=')
            if (separator <= 0) {
                warnings += "设置行格式不正确，已跳过：$line"
                return@forEach
            }
            val key = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            when (key) {
                "travel_mode" -> when (value) {
                    "1" -> travelMode = true
                    "0" -> travelMode = false
                    else -> warnings += "travel_mode 值无效，已跳过"
                }
                "manual_protect" -> {
                    val parsed = value.toIntOrNull()
                    if (parsed == null || parsed !in 0..86_400) {
                        warnings += "manual_protect 值无效，已跳过"
                    } else {
                        manualProtect = parsed
                    }
                }
                else -> warnings += "未知设置项「$key」，已跳过"
            }
        }

        warnings.forEach { Log.w("ModuleConfigImport", it) }
        return ImportedConfig(
            places = places.distinctBy { it.id },
            tasks = tasks.distinctBy { it.id },
            travelMode = travelMode,
            manualProtect = manualProtect,
            warnings = warnings,
        )
    }

    internal fun buildSnapshot(
        places: List<PlaceUiModel>,
        tasks: List<TaskUiModel>,
        travelMode: Boolean,
        manualProtect: Int,
        modulePlaces: List<ModulePlace>,
    ): ModuleSnapshot {
        val exportedPlaceIds = mutableSetOf<String>()
        val placeBody = buildString {
            places.forEach { place ->
                val id = sanitizeId(place.id)
                if (id.isBlank()) {
                    throw ExportFailure("存在缺少 id 的地点，无法同步", retryable = false)
                }
                if (!exportedPlaceIds.add(id)) {
                    throw ExportFailure("地点 id「$id」重复，无法同步", retryable = false)
                }
                if (place.ssid.isBlank()) {
                    throw ExportFailure("地点「${place.name.ifBlank { id }}」缺少 SSID，无法同步", false)
                }
                val unionBssids = unionBssids(id, place, modulePlaces)
                if (place.bssidCheck && unionBssids.isEmpty()) {
                    throw ExportFailure(
                        "地点「${place.name.ifBlank { id }}」启用 BSSID 校验但没有 BSSID，" +
                            "请重新连接该 WiFi 或关闭 BSSID 校验",
                        retryable = false,
                    )
                }
                append(id).append('|')
                    .append(sanitizeText(place.name)).append('|')
                    // SSID 使用与模块一致的百分号编码，避免 | 与换行破坏行协议
                    .append(encodeSsid(place.ssid)).append('|')
                    .append(unionBssids.joinToString(",")).append('|')
                    .append(if (place.bssidCheck) 1 else 0).append('\n')
            }
        }

        val taskBody = buildString {
            tasks.forEach { task ->
                val placeId = task.placeId?.let(::sanitizeId)?.ifBlank { null }
                if (task.trigger != TaskTrigger.TIME && placeId == null) {
                    // 删除地点后遗留的停用任务：模块会接受该行，但 App 主动跳过，避免无意义数据
                    if (!task.enabled) return@forEach
                    throw ExportFailure(
                        "任务「${task.name}」已启用但未选择地点，请先选择地点或停用该任务",
                        retryable = false,
                    )
                }
                if (task.trigger != TaskTrigger.TIME && task.enabled &&
                    placeId !in exportedPlaceIds
                ) {
                    throw ExportFailure(
                        "任务「${task.name}」引用了已删除的地点，请重新选择地点",
                        retryable = false,
                    )
                }
                if (task.trigger == TaskTrigger.TIME && !TIME_REGEX.matches(task.time)) {
                    throw ExportFailure(
                        "任务「${task.name}」的时间格式无效，请重新设置时间",
                        retryable = false,
                    )
                }
                // TIME 任务的失效地点直接清空，避免导出悬空引用
                val effectivePlaceId = when {
                    task.trigger == TaskTrigger.TIME -> placeId?.takeIf { it in exportedPlaceIds }
                    else -> placeId
                }
                val trigger = when (task.trigger) {
                    TaskTrigger.TIME -> "TIME"
                    TaskTrigger.WIFI_CONNECT -> "WIFI_CONNECT"
                    TaskTrigger.WIFI_DISCONNECT -> "WIFI_DISCONNECT"
                }
                val action = when (task.action) {
                    TaskAction.LOCK -> "LOCK"
                    TaskAction.PAUSE -> "PAUSE"
                }
                val days = task.days.filter { it in 1..7 }.sorted().joinToString(",")
                val time = if (task.trigger == TaskTrigger.TIME) task.time else ""
                append(task.id).append('|')
                    .append(if (task.enabled) 1 else 0).append('|')
                    .append(trigger).append('|')
                    .append(days).append('|')
                    .append(time).append('|')
                    .append(effectivePlaceId.orEmpty()).append('|')
                    .append(action).append('|')
                    .append(sanitizeText(task.name)).append('\n')
            }
        }

        if (exportedPlaceIds.size > MAX_PLACES) {
            throw ExportFailure("地点数量超过模块上限（$MAX_PLACES）", retryable = false)
        }
        val taskCount = taskBody.count { it == '\n' }
        if (taskCount > MAX_TASKS) {
            throw ExportFailure("任务数量超过模块上限（$MAX_TASKS）", retryable = false)
        }

        val settingsBody = buildString {
            append("travel_mode=").append(if (travelMode) 1 else 0).append('\n')
            append("manual_protect=").append(manualProtect).append('\n')
        }
        return ModuleSnapshot(taskBody, placeBody, settingsBody)
    }

    /**
     * 导出并应用配置。串行执行；应用前通过 [isSnapshotCurrent] 检查快照是否仍是最新，
     * 旧快照直接返回 applied=false，避免旧配置后落盘覆盖新配置。
     */
    fun export(
        context: Context,
        places: List<PlaceUiModel>,
        tasks: List<TaskUiModel>,
        travelMode: Boolean,
        isSnapshotCurrent: () -> Boolean,
    ): Result<ExportOutcome> = runCatching {
        synchronized(exportLock) {
            if (!isSnapshotCurrent()) {
                return@synchronized ExportOutcome(applied = false)
            }

            val moduleSnapshot = readModuleSnapshot().getOrElse { error ->
                throw ExportFailure(error.message ?: "读取模块配置失败", retryable = true)
            }
            val modulePlaces = parseModulePlaces(moduleSnapshot.placesRaw)
            val moduleSettings = parseModuleSettings(moduleSnapshot.settingsRaw)
            val manualProtect = moduleSettings.manualProtect
                ?: AppPreferences.loadManualProtect(context)

            if (!isSnapshotCurrent()) return@synchronized ExportOutcome(applied = false)
            val desired = buildSnapshot(places, tasks, travelMode, manualProtect, modulePlaces)
            val base = AppPreferences.moduleBase(context)
                ?: AppPreferences.loadLastExportedKey(context)?.let(::legacyModuleBase)
            val guard = ConfigSyncGuard(base, AppPreferences.moduleAttempt(context))
            val needsWrite = guard.needsWrite(moduleSnapshot, desired)
            val target = desired.syncStamp
            if (needsWrite) {
                val bundle = buildString {
                    append(encodePayload("tasks", desired.tasksRaw))
                    append(encodePayload("places", desired.placesRaw))
                    append(encodePayload("settings", desired.settingsRaw))
                }
                if (!isSnapshotCurrent()) return@synchronized ExportOutcome(applied = false)
                guard.verifyLegacySnapshot(moduleSnapshot, ::readModuleSnapshot)
                // 即使进程在 apply-all 提交后退出，也能区分自己的写入与其他端的修改。
                if (!AppPreferences.prepareModuleWrite(context, moduleSnapshot.syncStamp, target)) {
                    throw ExportFailure("无法记录待提交的模块配置，已取消同步", retryable = false)
                }
                if (!isSnapshotCurrent()) {
                    AppPreferences.rejectModuleWrite(context)
                    return@synchronized ExportOutcome(applied = false)
                }
                val result = RootUtils.applyConfigBundle(bundle, moduleSnapshot.version)
                val receipt = result.getOrElse { it.message ?: "提交配置失败" }.trim()
                if (result.isFailure || !receipt.startsWith("OK|apply|")) {
                    // 明确拒绝时本次没有提交。超时等不确定结果保留目标签名，供下次读回核对。
                    if (receipt.startsWith("ERR|")) AppPreferences.rejectModuleWrite(context)
                    throw applyFailure(receipt)
                }
            }
            // 读回内容一致时也确认本地状态，不重复提交或唤醒调度器。
            if (!AppPreferences.confirmModuleSnapshot(context, target, manualProtect)) {
                throw ExportFailure("无法保存模块配置的确认记录", retryable = false)
            }
            ExportOutcome(
                applied = true,
                taskCount = desired.tasksRaw.count { it == '\n' },
                placeCount = places.size,
            )
        }
    }

    private fun encodePayload(kind: String, body: String): String {
        val encoded = base64(body)
        if (encoded.length > MAX_PAYLOAD_CHARS) {
            throw ExportFailure("$kind 配置超过模块大小限制（400KB）", retryable = false)
        }
        return "$kind:$encoded\n"
    }

    internal fun unionBssids(id: String, place: PlaceUiModel, modulePlaces: List<ModulePlace>): List<String> {
        // 相同 SSID 可能属于不同地点。只合并同一地点、同一网络的历史观测。
        val fromModule = modulePlaces
            .filter { it.id == id && it.ssid == place.ssid }
            .flatMap { it.bssids }
        return (place.bssids + fromModule)
            .map { it.trim() }
            .filter { BSSID_REGEX.matches(it) }
            .distinctBy { it.lowercase() }
    }

    internal data class ModulePlace(
        val id: String,
        val ssid: String,
        val bssids: List<String>,
    )

    private fun parseModulePlaces(raw: String): List<ModulePlace> =
        raw.lineSequence().mapNotNull { line ->
            val trimmed = line.trimEnd('\r')
            if (trimmed.isBlank() || trimmed.count { it == '|' } != 4) return@mapNotNull null
            val parts = trimmed.split('|', limit = 5)
            if (parts.size != 5) return@mapNotNull null
            val id = sanitizeId(parts[0])
            if (id.isBlank()) return@mapNotNull null
            ModulePlace(
                id = id,
                ssid = decodeField(parts[2]),
                bssids = parseBssids(parts[3]),
            )
        }.toList()

    private data class ModuleSettings(val manualProtect: Int?)

    private fun parseModuleSettings(raw: String): ModuleSettings {
        var manualProtect: Int? = null
        raw.lineSequence().forEach { line ->
            val separator = line.indexOf('=')
            if (separator <= 0) return@forEach
            if (line.substring(0, separator).trim() != "manual_protect") return@forEach
            val value = line.substring(separator + 1).trim().toIntOrNull() ?: return@forEach
            if (value in 0..86_400) manualProtect = value
        }
        return ModuleSettings(manualProtect)
    }

    // su 的非零退出会把同一条 ERR 回执放进异常消息，和正常输出共用分类。
    internal fun applyFailure(receipt: String): ExportFailure {
        val code = receipt.removePrefix("ERR|").substringBefore('|')
        val retryable = !receipt.startsWith("ERR|") || code in setOf(
            "config_changed", "lock_timeout", "read_failed", "write_failed",
        )
        return ExportFailure(readableReceipt(receipt), retryable)
    }

    private fun readableReceipt(receipt: String): String = when {
        receipt == "ERR|config_changed" -> "模块配置版本已变化，请核对后重试"
        receipt == "ERR|read_failed" -> "模块读取配置失败，请稍后重试"
        receipt == "ERR|lock_unavailable" -> "模块配置锁不可用，请检查模块环境"
        receipt.isBlank() -> "模块未返回结果"
        receipt.startsWith("ERR|config_invalid|tasks") -> "模块拒绝了任务配置（字段或数量不合法）"
        receipt.startsWith("ERR|config_invalid|places") -> "模块拒绝了地点配置（字段或 BSSID 不合法）"
        receipt.startsWith("ERR|config_invalid|settings") -> "模块拒绝了设置配置"
        receipt.startsWith("ERR|payload_too_large") -> "配置超过模块大小限制"
        receipt.startsWith("ERR|lock_timeout") -> "模块配置锁超时，请稍后重试"
        receipt.startsWith("ERR|write_failed") -> "模块写入配置失败，请检查存储状态"
        receipt.startsWith("ERR|missing_kind") -> "配置内容不完整，已取消同步"
        receipt.startsWith("ERR|disabled") -> "模块已被管理器禁用"
        receipt.startsWith("ERR|state_unknown") -> "模块状态未知，请稍后重试"
        else -> "模块拒绝配置：$receipt"
    }

    private fun base64(value: String): String =
        android.util.Base64.encodeToString(
            value.toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP,
        )

    /** 与模块 wifi_events.sh 的 decode_ssid 对应：%25/%7C/%0A/%0D。 */
    internal fun encodeSsid(value: String): String = value
        .replace("%", "%25")
        .replace("|", "%7C")
        .replace("\r", "%0D")
        .replace("\n", "%0A")

    /** 解码顺序必须与模块一致：先 %0A/%0D/%7C，最后 %25。 */
    internal fun decodeField(value: String): String = value
        .replace("%0A", "\n")
        .replace("%0D", "\r")
        .replace("%7C", "|")
        .replace("%25", "%")

    /** 地点 id / 任务 placeId 统一清洗：去掉行协议分隔符与控制换行。 */
    internal fun sanitizeId(value: String): String = value
        .replace('|', '_')
        .replace("\r", "")
        .replace("\n", "")
        .trim()

    /** 名称等文本字段：不允许 | 与控制字符破坏模块行协议。 */
    internal fun sanitizeText(value: String): String = buildString {
        value.forEach { ch ->
            when {
                ch == '|' -> append('_')
                ch == '\r' || ch == '\n' -> append(' ')
                ch.code < 0x20 || ch.code == 0x7f -> Unit
                else -> append(ch)
            }
        }
    }

    private fun parseBssids(raw: String): List<String> = raw.split(',')
        .map { it.trim() }
        .filter { BSSID_REGEX.matches(it) }
        .distinctBy { it.lowercase() }

    private fun allocateTaskId(raw: String, used: MutableSet<Long>): Long {
        val direct = raw.trim().toLongOrNull()
        if (direct != null && direct > 0 && used.add(direct)) return direct
        var candidate = raw.hashCode().toLong() and 0x7fffffffL
        if (candidate == 0L) candidate = 1L
        while (!used.add(candidate)) {
            candidate = if (candidate == Long.MAX_VALUE) 1L else candidate + 1L
        }
        return candidate
    }

    fun readHistory(maxLines: Int = 300): Result<String> =
        readNewestDaily("task_history", "$DATA_DIR/task_history.log", maxLines)

    fun readEvents(maxLines: Int = 300): Result<String> =
        readNewestDaily("wifi_events", "$DATA_DIR/wifi_events.log", maxLines)

    /**
     * 优先读最新的按天日志（task_history-YYYY-MM-DD.log），没有按天文件时回落到旧格式。
     * 旧格式按 `.log.1` → `.log` 顺序合并后取末尾，和 App 日志页的兼容读取一致。
     * 模块切到按天写入后，调试命令仍能读到当天记录。
     */
    private fun readNewestDaily(base: String, legacyPath: String, maxLines: Int): Result<String> {
        val lines = maxLines.coerceIn(1, 5000)
        return RootUtils.runRootCommand(
            command = "last=; for f in $DATA_DIR/$base-[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9].log; " +
                "do [ -e \"\$f\" ] && last=\"\$f\"; done; " +
                "if [ -n \"\$last\" ]; then tail -n $lines \"\$last\"; " +
                "else for f in '$legacyPath.1' '$legacyPath'; do [ -e \"\$f\" ] && cat \"\$f\"; done " +
                "| tail -n $lines; fi; true",
            timeoutSeconds = 8,
        )
    }

    fun readRuntimeState(): Result<String> = RootUtils.runRootCommand(
        command = "if [ -e $DATA_DIR/runtime_state ]; then cat $DATA_DIR/runtime_state || exit 1; fi; " +
            "if [ -e $DATA_DIR/.last_manual_ts ]; then " +
            "ts=\$(cat $DATA_DIR/.last_manual_ts) || exit 1; echo \"last_manual_ts=\$ts\"; fi",
        timeoutSeconds = 6,
    )

    enum class ListenerStatus { RUNNING, DISABLED, STOPPED, MODULE_MISSING, ROOT_UNAVAILABLE }

    // 管理器禁用时监听进程会停泊，单靠 PID 存活不能判定正在监听。
    internal const val LISTENER_STATUS_COMMAND =
        "if [ ! -f $MODULE_DIR/module.prop ]; then echo missing; " +
            "elif [ -f $MODULE_DIR/disable ] || [ -f $MODULE_DIR/remove ]; then echo disabled; " +
            "elif [ -f $MODULE_DIR/wifi_events.disabled ]; then echo stopped; " +
            "elif [ -f $MODULE_DIR/wifi_events.pid ]; then " +
            "pid=\$(cat $MODULE_DIR/wifi_events.pid) || exit 1; " +
            "case \"\$pid\" in ''|*[!0-9]*|0|1) echo stale; exit 0;; esac; " +
            "if kill -0 \"\$pid\" 2>/dev/null; then " +
            "[ -r \"/proc/\$pid/cmdline\" ] || exit 1; " +
            "if tr '\\000' '\\n' < \"/proc/\$pid/cmdline\" | grep -Fqx '$MODULE_DIR/wifi_events.sh'; " +
            "then echo running; else echo stale; fi; " +
            "else echo stopped; fi; " +
            "else echo stopped; fi"

    fun readListenerStatus(): Result<ListenerStatus> = listenerStatus(
        RootUtils.runRootCommand(LISTENER_STATUS_COMMAND, timeoutSeconds = 6),
        RootUtils::isRootAvailable,
    )

    internal fun listenerStatus(result: Result<String>, hasRoot: () -> Boolean): Result<ListenerStatus> =
        result.mapCatching {
            when (it) {
                "running" -> ListenerStatus.RUNNING
                "disabled" -> ListenerStatus.DISABLED
                "stale", "stopped" -> ListenerStatus.STOPPED
                "missing" -> ListenerStatus.MODULE_MISSING
                else -> error("无法识别监听状态")
            }
        }.recoverCatching { error ->
            if (hasRoot()) throw error
            ListenerStatus.ROOT_UNAVAILABLE
        }
}
