package me.freepps.tile.data

import android.content.Context
import android.util.Log
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.model.ThemeMode
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.RootStatus
import me.freepps.tile.util.UpdateTarget
import org.json.JSONArray
import org.json.JSONObject

object AppPreferences {
    private const val FILE = "settings_prefs"
    private const val PLACES_FILE = "places_prefs"
    private const val KEY_PLACES = "places"
    private const val TASKS_FILE = "tasks_prefs"
    private const val KEY_TASKS = "tasks"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_TRAVEL = "travel_mode"
    private const val KEY_NOTIFICATION_ENABLED = "notification_enabled"
    private const val KEY_LAST_EXPORTED = "last_exported_key"
    private const val KEY_EXPORT_IN_FLIGHT = "config_export_in_flight"
    private const val KEY_MODULE_BASE = "module_config_base"
    private const val KEY_MODULE_ATTEMPT = "module_config_attempt"
    private const val KEY_BOOTSTRAP_DONE = "config_bootstrap_done"
    private const val KEY_BOOTSTRAP_PENDING = "config_bootstrap_pending"
    private const val KEY_TRAVEL_PENDING = "config_travel_pending"
    private const val KEY_MANUAL_PROTECT = "manual_protect_seconds"
    private const val KEY_PLACES_BACKUP = "places_corrupt_backup"
    private const val KEY_TASKS_BACKUP = "tasks_corrupt_backup"
    private const val KEY_CACHED_PPS_STATE = "cached_pps_state"
    private const val KEY_CACHED_PPS_STATE_AT = "cached_pps_state_at"
    private const val KEY_CACHED_ROOT_STATUS = "cached_root_status"
    private const val KEY_CACHED_ROOT_AT = "cached_root_at"
    private const val KEY_AUTO_UPDATE_CHECK_DAY = "auto_update_check_day"
    private const val KEY_IGNORED_APP_UPDATE = "ignored_app_update_tag"
    private const val KEY_IGNORED_MODULE_UPDATE = "ignored_module_update_tag"

    private const val CACHED_PPS_STATE_TTL_MS = 24L * 60 * 60 * 1000
    private const val CACHED_ROOT_TTL_MS = 5L * 60 * 1000

    private val updateCheckLock = Any()

    private const val DEFAULT_MANUAL_PROTECT = 60

    private val BSSID_REGEX = Regex("""([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}""")
    private val TIME_REGEX = Regex("""([01][0-9]|2[0-3]):[0-5][0-9]""")

    // 旧版示例数据（升级时丢弃，避免示例地点/任务参与真实调度）
    private val SAMPLE_PLACES = setOf("home" to "MyHome", "office" to "CorpWiFi")
    private val SAMPLE_TASK_NAMES = setOf("工作日早上开启", "晚上在家关闭", "到家自动开启", "离开公司关闭")

    private fun isSamplePlace(id: String, ssid: String) = (id to ssid) in SAMPLE_PLACES
    private fun isSampleTask(id: Long, name: String) = id in 1L..4L && name in SAMPLE_TASK_NAMES

    /** 读取结果：corrupted=true 表示原始数据无法解析，调用方应避免立即覆盖。 */
    data class LoadResult<T>(val items: List<T>, val corrupted: Boolean = false)

    fun loadNotificationEnabled(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIFICATION_ENABLED, false)

    fun saveNotificationEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NOTIFICATION_ENABLED, enabled).apply()
    }

    // ---- 首页状态首帧缓存：冷启动先显示上次确认的状态，后台再校验 ----

    fun loadCachedPpsState(
        context: Context,
        maxAgeMs: Long = CACHED_PPS_STATE_TTL_MS,
    ): PpsState? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val name = prefs.getString(KEY_CACHED_PPS_STATE, null) ?: return null
        val at = prefs.getLong(KEY_CACHED_PPS_STATE_AT, 0L)
        if (at <= 0L || System.currentTimeMillis() - at > maxAgeMs) return null
        val state = runCatching { PpsState.valueOf(name) }.getOrNull() ?: return null
        return state.takeUnless { it == PpsState.CHECKING }
    }

    fun saveCachedPpsState(context: Context, state: PpsState) {
        // 只缓存稳定可复用结果；ROOT_UNAVAILABLE/UNKNOWN 属瞬时或未知态，避免下次打开误闪红卡。
        if (state != PpsState.LOCKED &&
            state != PpsState.PAUSED &&
            state != PpsState.DISABLED &&
            state != PpsState.MODULE_MISSING
        ) return
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_PPS_STATE, state.name)
            .putLong(KEY_CACHED_PPS_STATE_AT, System.currentTimeMillis())
            .apply()
    }

    /** 读取上次的 Root 检测结论（含失败原因），仅用于冷启动首帧，5 分钟后过期。 */
    fun loadCachedRootStatus(
        context: Context,
        maxAgeMs: Long = CACHED_ROOT_TTL_MS,
    ): RootStatus? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val name = prefs.getString(KEY_CACHED_ROOT_STATUS, null) ?: return null
        val at = prefs.getLong(KEY_CACHED_ROOT_AT, 0L)
        if (at <= 0L || System.currentTimeMillis() - at > maxAgeMs) return null
        return runCatching { RootStatus.valueOf(name) }.getOrNull()
    }

    fun saveCachedRootStatus(context: Context, status: RootStatus) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_ROOT_STATUS, status.name)
            .putLong(KEY_CACHED_ROOT_AT, System.currentTimeMillis())
            .apply()
    }

    /** Claims the automatic update check for a local-calendar day before network work begins. */
    fun claimAutomaticUpdateCheck(context: Context, localDay: String): Boolean =
        synchronized(updateCheckLock) {
            val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val lastDay = prefs.getString(KEY_AUTO_UPDATE_CHECK_DAY, null)
            if (!shouldClaimAutomaticUpdateCheck(lastDay, localDay)) return@synchronized false
            prefs.edit().putString(KEY_AUTO_UPDATE_CHECK_DAY, localDay).commit()
        }

    fun loadIgnoredUpdateTag(context: Context, target: UpdateTarget): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(ignoredUpdateKey(target), null)

    fun saveIgnoredUpdateTag(context: Context, target: UpdateTarget, tag: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(ignoredUpdateKey(target), tag).apply()
    }

    private fun ignoredUpdateKey(target: UpdateTarget): String = when (target) {
        UpdateTarget.APP -> KEY_IGNORED_APP_UPDATE
        UpdateTarget.MODULE -> KEY_IGNORED_MODULE_UPDATE
    }

    internal fun shouldClaimAutomaticUpdateCheck(lastDay: String?, localDay: String): Boolean =
        localDay.isNotBlank() && lastDay != localDay

    // ---- 配置同步元数据 ----

    fun hasLocalConfig(context: Context): Boolean =
        context.getSharedPreferences(PLACES_FILE, Context.MODE_PRIVATE).contains(KEY_PLACES) ||
            context.getSharedPreferences(TASKS_FILE, Context.MODE_PRIVATE).contains(KEY_TASKS)

    fun isBootstrapDone(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_BOOTSTRAP_DONE, false)

    fun markBootstrapDone(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BOOTSTRAP_DONE, true)
            .putBoolean(KEY_BOOTSTRAP_PENDING, false)
            .remove(KEY_TRAVEL_PENDING)
            .apply()
    }

    fun isBootstrapPending(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_BOOTSTRAP_PENDING, false)

    fun setBootstrapPending(context: Context, pending: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_BOOTSTRAP_PENDING, pending).apply()
    }

    fun loadLastExportedKey(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY_LAST_EXPORTED, null)

    fun saveLastExportedKey(context: Context, key: String, moduleBase: String? = null) {
        val editor = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST_EXPORTED, key)
        if (moduleBase != null) editor.putString(KEY_MODULE_BASE, moduleBase).remove(KEY_MODULE_ATTEMPT)
        editor.apply()
    }

    internal fun moduleBase(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_MODULE_BASE, null)

    internal fun moduleAttempt(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_MODULE_ATTEMPT, null)

    // 只在核对通过后推进基线。写入前持久化两端的内容签名，版本号可能因自动收集而跳变。
    internal fun prepareModuleWrite(context: Context, base: String, target: String): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODULE_BASE, base).putString(KEY_MODULE_ATTEMPT, target).commit()

    internal fun rejectModuleWrite(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY_MODULE_ATTEMPT).commit()
    }

    internal fun confirmModuleSnapshot(context: Context, target: String, manualProtect: Int): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODULE_BASE, target).remove(KEY_MODULE_ATTEMPT)
            .putInt(KEY_MANUAL_PROTECT, manualProtect.coerceIn(0, 86_400)).commit()

    fun hasUnconfirmedExport(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_EXPORT_IN_FLIGHT, false)

    fun beginConfigExport(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_EXPORT_IN_FLIGHT, true).commit()

    fun confirmConfigExport(context: Context, key: String): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST_EXPORTED, key).remove(KEY_EXPORT_IN_FLIGHT).commit()

    fun loadManualProtect(context: Context): Int =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getInt(KEY_MANUAL_PROTECT, DEFAULT_MANUAL_PROTECT)
            .coerceIn(0, 86_400)

    fun saveManualProtect(context: Context, seconds: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putInt(KEY_MANUAL_PROTECT, seconds.coerceIn(0, 86_400)).apply()
    }

    /**
     * 地点配置。首次安装返回空列表；持久化数据逐条校验，损坏的记录直接丢弃。
     * 使用 JSON 保存，SSID/名称可包含 |、换行等任意字符。
     */
    fun loadPlaces(context: Context, defaults: List<PlaceUiModel>): LoadResult<PlaceUiModel> {
        val prefs = context.getSharedPreferences(PLACES_FILE, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PLACES, null) ?: return LoadResult(defaults)
        if (raw.isBlank()) return LoadResult(emptyList())

        val parsed = runCatching { parseJsonPlaces(raw) }.getOrNull()
        if (parsed != null) return LoadResult(parsed)

        val legacy = loadLegacyPlaces(raw)
        if (legacy != null) return LoadResult(legacy)

        Log.e("AppPreferences", "places data is corrupted; keep a backup")
        prefs.edit().putString(KEY_PLACES_BACKUP, raw).apply()
        return LoadResult(emptyList(), corrupted = true)
    }

    private fun parseJsonPlaces(raw: String): List<PlaceUiModel> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.stringValue("id") ?: return@mapNotNull null
            val ssid = obj.stringValue("ssid") ?: return@mapNotNull null
            if (isSamplePlace(id, ssid)) return@mapNotNull null

            val bssidArray = obj.optJSONArray("bssids")
            val bssids = buildList {
                if (bssidArray != null) {
                    for (i in 0 until bssidArray.length()) {
                        val value = bssidArray.optString(i).trim()
                        if (BSSID_REGEX.matches(value)) add(value)
                    }
                }
            }.distinctBy { it.lowercase() }

            PlaceUiModel(
                id = id,
                name = obj.stringValue("name").orEmpty(),
                ssid = ssid,
                bssids = bssids,
                bssidCheck = obj.looseBoolean("bssidCheck", default = true),
            )
        }.distinctBy { it.id }
    }

    fun savePlaces(context: Context, places: List<PlaceUiModel>) {
        val array = JSONArray()
        places.forEach { place ->
            array.put(
                JSONObject().apply {
                    put("id", place.id)
                    put("name", place.name)
                    put("ssid", place.ssid)
                    put("bssids", JSONArray(place.bssids))
                    put("bssidCheck", place.bssidCheck)
                }
            )
        }
        context.getSharedPreferences(PLACES_FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_PLACES, array.toString()).apply()
    }

    /**
     * 自动任务配置。首次安装返回空列表；逐条校验，未知枚举/非法时间/非法星期直接丢弃。
     */
    fun loadTasks(context: Context, defaults: List<TaskUiModel>): LoadResult<TaskUiModel> {
        val prefs = context.getSharedPreferences(TASKS_FILE, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TASKS, null) ?: return LoadResult(defaults)
        if (raw.isBlank()) return LoadResult(emptyList())

        val parsed = runCatching { parseJsonTasks(raw) }.getOrNull()
        if (parsed != null) return LoadResult(parsed)

        val legacy = loadLegacyTasks(raw)
        if (legacy != null) return LoadResult(legacy)

        Log.e("AppPreferences", "tasks data is corrupted; keep a backup")
        prefs.edit().putString(KEY_TASKS_BACKUP, raw).apply()
        return LoadResult(emptyList(), corrupted = true)
    }

    private fun parseJsonTasks(raw: String): List<TaskUiModel> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            if (obj.isNull("id")) return@mapNotNull null
            val id = obj.optLong("id", -1L)
            if (id <= 0L) return@mapNotNull null
            val taskName = obj.stringValue("name").orEmpty()
            if (isSampleTask(id, taskName)) return@mapNotNull null

            val enabled = when (val rawEnabled = obj.opt("enabled")) {
                is Boolean -> rawEnabled
                else -> return@mapNotNull null
            }
            val trigger = runCatching { TaskTrigger.valueOf(obj.stringValue("trigger").orEmpty()) }
                .getOrNull() ?: return@mapNotNull null

            // 缺失/为 null/类型错误都不再默认“每天”，直接丢弃该任务
            val dayArray = obj.optJSONArray("days") ?: return@mapNotNull null
            val days = mutableSetOf<Int>()
            for (i in 0 until dayArray.length()) {
                val day = dayArray.optInt(i, -1)
                if (day !in 1..7) return@mapNotNull null
                days.add(day)
            }

            val rawTime = obj.stringValue("time").orEmpty()
            val time = when {
                rawTime.isEmpty() -> ""
                TIME_REGEX.matches(rawTime) -> rawTime
                trigger == TaskTrigger.TIME -> return@mapNotNull null
                else -> ""
            }
            if (trigger == TaskTrigger.TIME && time.isEmpty()) return@mapNotNull null

            val placeId = if (obj.isNull("placeId")) null
            else obj.optString("placeId").ifBlank { null }
            // 删除地点后保留“已停用且无地点”的任务，导出时跳过，避免模块拒绝整份配置；
            // 历史上被错误启用的无地点任务自动降级为停用，而不是静默丢弃。
            val effectiveEnabled = if (trigger != TaskTrigger.TIME && placeId == null) false else enabled

            val action = runCatching { TaskAction.valueOf(obj.stringValue("action").orEmpty()) }
                .getOrNull() ?: return@mapNotNull null

            TaskUiModel(
                id = id,
                name = taskName,
                enabled = effectiveEnabled,
                trigger = trigger,
                days = days,
                time = time,
                placeId = placeId,
                action = action,
            )
        }.distinctBy { it.id }
    }

    fun saveTasks(context: Context, tasks: List<TaskUiModel>) {
        val array = JSONArray()
        tasks.forEach { task ->
            array.put(
                JSONObject().apply {
                    put("id", task.id)
                    put("name", task.name)
                    put("enabled", task.enabled)
                    put("trigger", task.trigger.name)
                    put("days", JSONArray(task.days.sorted()))
                    put("time", task.time)
                    put("placeId", task.placeId ?: JSONObject.NULL)
                    put("action", task.action.name)
                }
            )
        }
        context.getSharedPreferences(TASKS_FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_TASKS, array.toString()).apply()
    }

    // 兼容上一版使用控制字符分隔的持久化格式；读取成功后下次保存会写成 JSON。
    // 返回 null 表示既不是 JSON 也不是可识别的旧格式，调用方应保留原文。
    private fun loadLegacyPlaces(raw: String): List<PlaceUiModel>? {
        if (!raw.contains('\u0001')) return null
        return runCatching {
            raw.split("\u0001")
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    val parts = line.split("\u0002")
                    if (parts.size < 5) return@mapNotNull null
                    val id = parts[0]
                    val ssid = parts[2]
                    if (id.isBlank() || ssid.isBlank()) return@mapNotNull null
                    if (isSamplePlace(id, ssid)) return@mapNotNull null
                    PlaceUiModel(
                        id = id,
                        name = parts[1],
                        ssid = ssid,
                        bssids = if (parts[3].isBlank()) emptyList()
                        else parts[3].split(",")
                            .map { it.trim() }
                            .filter { BSSID_REGEX.matches(it) }
                            .distinctBy { it.lowercase() },
                        bssidCheck = parseLooseBoolean(parts[4], default = true),
                    )
                }
                .distinctBy { it.id }
        }.getOrNull()
    }

    private fun loadLegacyTasks(raw: String): List<TaskUiModel>? {
        if (!raw.contains('\u0001')) return null
        return runCatching {
            raw.split("\u0001")
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    val parts = line.split("\u0002")
                    if (parts.size < 8) return@mapNotNull null

                    val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                    if (isSampleTask(id, parts[1])) return@mapNotNull null
                    val enabled = when (parts[2]) {
                        "1" -> true
                        "0" -> false
                        else -> return@mapNotNull null
                    }
                    val trigger = runCatching { TaskTrigger.valueOf(parts[3]) }
                        .getOrNull() ?: return@mapNotNull null
                    val days = mutableSetOf<Int>()
                    if (parts[4].isNotBlank()) {
                        for (token in parts[4].split(",")) {
                            val day = token.trim().toIntOrNull() ?: return@mapNotNull null
                            if (day !in 1..7) return@mapNotNull null
                            days.add(day)
                        }
                    }
                    val rawTime = parts[5].trim()
                    val time = when {
                        rawTime.isEmpty() -> ""
                        TIME_REGEX.matches(rawTime) -> rawTime
                        trigger == TaskTrigger.TIME -> return@mapNotNull null
                        else -> ""
                    }
                    if (trigger == TaskTrigger.TIME && time.isEmpty()) return@mapNotNull null
                    val placeId = parts[6].ifBlank { null }
                    val effectiveEnabled =
                        if (trigger != TaskTrigger.TIME && placeId == null) false else enabled
                    val action = runCatching { TaskAction.valueOf(parts[7]) }
                        .getOrNull() ?: return@mapNotNull null

                    TaskUiModel(
                        id = id,
                        name = parts[1],
                        enabled = effectiveEnabled,
                        trigger = trigger,
                        days = days,
                        time = time,
                        placeId = placeId,
                        action = action,
                    )
                }
                .distinctBy { it.id }
        }.getOrNull()
    }

    private fun JSONObject.stringValue(key: String): String? =
        if (isNull(key)) null else optString(key).ifBlank { null }

    private fun JSONObject.looseBoolean(key: String, default: Boolean): Boolean =
        when (val value = opt(key)) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> parseLooseBoolean(value, default)
            else -> default
        }

    private fun parseLooseBoolean(value: String, default: Boolean): Boolean =
        when (value.trim().lowercase()) {
            "1", "true", "yes" -> true
            "0", "false", "no" -> false
            else -> default
        }

    fun loadThemeMode(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY_THEME, ThemeMode.SYSTEM.name)
        return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME, mode.name).apply()
    }

    fun loadTravelMode(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_TRAVEL, false)

    fun loadPendingTravelMode(context: Context): Boolean? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return if (prefs.contains(KEY_TRAVEL_PENDING)) prefs.getBoolean(KEY_TRAVEL_PENDING, false) else null
    }

    fun saveTravelMode(context: Context, enabled: Boolean, pendingImport: Boolean = false) {
        val editor = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_TRAVEL, enabled)
        if (pendingImport) {
            editor.putBoolean(KEY_BOOTSTRAP_PENDING, true).putBoolean(KEY_TRAVEL_PENDING, enabled)
        }
        editor.apply()
    }
}
