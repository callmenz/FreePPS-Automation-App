package me.freepps.tile.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.data.AppPreferences
import me.freepps.tile.data.FakeFreePpsData
import me.freepps.tile.icon.AppIcons
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.model.ThemeMode
import me.freepps.tile.model.WifiConnectionInfo
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.UndoBar
import me.freepps.tile.ui.screen.HomeScreen
import me.freepps.tile.ui.screen.ModuleLogScreen
import me.freepps.tile.ui.screen.PlacesScreen
import me.freepps.tile.ui.screen.SettingsScreen
import me.freepps.tile.ui.screen.TaskEditorScreen
import me.freepps.tile.ui.screen.TasksScreen
import me.freepps.tile.ui.theme.FreePPSTheme
import me.freepps.tile.util.ModuleConfigExporter
import me.freepps.tile.util.NotificationState
import me.freepps.tile.util.PlaceMatcher
import me.freepps.tile.util.PpsController
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.RootUtils
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import me.freepps.tile.ui.component.AppDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private data class DeletedTask(val task: TaskUiModel, val index: Int)

/** 长度前缀签名：避免字段内容包含分隔符时产生碰撞。 */
private fun lengthPrefixed(parts: List<String>): String = buildString {
    parts.forEach { part ->
        append(part.length).append(':').append(part)
    }
}

private fun placesSignature(places: List<PlaceUiModel>): String =
    lengthPrefixed(places.map { place ->
        lengthPrefixed(
            listOf(
                place.id,
                place.name,
                place.ssid,
                place.bssids.joinToString(","),
                place.bssidCheck.toString(),
            )
        )
    })

private fun tasksSignature(tasks: List<TaskUiModel>): String =
    lengthPrefixed(tasks.map { task ->
        lengthPrefixed(
            listOf(
                task.id.toString(),
                task.name,
                task.enabled.toString(),
                task.trigger.name,
                task.days.sorted().joinToString(","),
                task.time,
                task.placeId.orEmpty(),
                task.action.name,
            )
        )
    })

private fun configSignature(
    places: List<PlaceUiModel>,
    tasks: List<TaskUiModel>,
    travelMode: Boolean,
): String = lengthPrefixed(
    listOf(placesSignature(places), tasksSignature(tasks), travelMode.toString())
)

@Composable
fun FreePPSApp(
    requestNotificationPermission: () -> Unit = {},
) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(AppPreferences.loadThemeMode(context)) }

    FreePPSTheme(mode = themeMode) {
        var selectedTab by rememberSaveable { mutableIntStateOf(0) }
        var showAbout by remember { mutableStateOf(false) }
        var showModuleLog by remember { mutableStateOf(false) }
        var editorVisible by remember { mutableStateOf(false) }
        var editingTask by remember { mutableStateOf<TaskUiModel?>(null) }
        var deletedTask by remember { mutableStateOf<DeletedTask?>(null) }

        val defaultPlaces = FakeFreePpsData.places()
        val defaultTasks = FakeFreePpsData.tasks()
        val placesLoad = remember { AppPreferences.loadPlaces(context, defaultPlaces) }
        val tasksLoad = remember { AppPreferences.loadTasks(context, defaultTasks) }
        val hadLocalConfig = remember { AppPreferences.hasLocalConfig(context) }
        val bootstrapDone = remember { AppPreferences.isBootstrapDone(context) }
        val bootstrapPending = remember { AppPreferences.isBootstrapPending(context) }
        // 已有本地配置的旧版本升级：保持“修改后导出”行为，不导入模块配置。
        // 首次启动或首次启动期间用户先改过配置（pending）：读取模块配置并合并。
        val shouldBootstrap = remember {
            // 本地 places/tasks 键不存在时一律先读模块；已有本地数据且没有 pending 时保持旧行为
            !hadLocalConfig || (!bootstrapDone && bootstrapPending)
        }

        val tasks = remember {
            mutableStateListOf<TaskUiModel>().apply { addAll(tasksLoad.items) }
        }
        val places = remember {
            mutableStateListOf<PlaceUiModel>().apply { addAll(placesLoad.items) }
        }
        var travelMode by remember { mutableStateOf(AppPreferences.loadTravelMode(context)) }
        var travelModeTouched by remember { mutableStateOf(false) }

        // root 检查 + 模块配置导入完成前禁止导出，避免用空配置覆盖模块
        var configReady by remember { mutableStateOf(false) }
        var placesPersistenceEnabled by remember {
            mutableStateOf(hadLocalConfig && !placesLoad.corrupted)
        }
        var tasksPersistenceEnabled by remember {
            mutableStateOf(hadLocalConfig && !tasksLoad.corrupted)
        }
        var userTouchedConfig by remember { mutableStateOf(false) }
        var lastExportedKey by remember { mutableStateOf(AppPreferences.loadLastExportedKey(context)) }

        val latestExportKeyRef = remember { AtomicReference<String?>(null) }
        val exportGeneration = remember { AtomicInteger(0) }

        val placesKey = placesSignature(places)
        val tasksKey = tasksSignature(tasks)
        val exportKey = lengthPrefixed(listOf(placesKey, tasksKey, travelMode.toString()))
        // 某类本地数据损坏且尚未被用户重写时暂停导出，避免把空/残缺数据写回模块
        val exportReady = configReady &&
            (!placesLoad.corrupted || placesPersistenceEnabled) &&
            (!tasksLoad.corrupted || tasksPersistenceEnabled)
        SideEffect { latestExportKeyRef.set(exportKey) }

        fun markConfigTouched() {
            userTouchedConfig = true
            if (shouldBootstrap && !configReady) {
                // 记录“首次启动导入尚未完成”，下次启动仍会尝试读取模块配置并合并
                AppPreferences.setBootstrapPending(context, true)
            }
        }

        LaunchedEffect(Unit) {
            if (placesLoad.corrupted) {
                Toast.makeText(
                    context,
                    "地点数据损坏，已备份原数据；修改后将重新保存",
                    Toast.LENGTH_LONG,
                ).show()
            }
            if (tasksLoad.corrupted) {
                Toast.makeText(
                    context,
                    "任务数据损坏，已备份原数据；修改后将重新保存",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        // 已有本地配置：不导入模块配置，只建立导出基线，避免启动时把本地数据当成“新修改”
        LaunchedEffect(Unit) {
            if (shouldBootstrap) return@LaunchedEffect
            if (lastExportedKey == null) {
                val baseline = configSignature(places.toList(), tasks.toList(), travelMode)
                lastExportedKey = baseline
                AppPreferences.saveLastExportedKey(context, baseline)
            }
            AppPreferences.markBootstrapDone(context)
            configReady = true
        }

        LaunchedEffect(placesKey, placesPersistenceEnabled) {
            if (placesPersistenceEnabled) {
                AppPreferences.savePlaces(context, places.toList())
            }
        }
        LaunchedEffect(tasksKey, tasksPersistenceEnabled) {
            if (tasksPersistenceEnabled) {
                AppPreferences.saveTasks(context, tasks.toList())
            }
        }

        var rootAvailable by remember { mutableStateOf<Boolean?>(null) }
        var notificationGranted by remember { mutableStateOf(false) }
        var notificationEnabled by remember {
            mutableStateOf(AppPreferences.loadNotificationEnabled(context))
        }
        var notificationMessage by remember { mutableStateOf<String?>(null) }
        var permissionCheckKey by remember { mutableIntStateOf(0) }
        var showRootDialog by remember { mutableStateOf(false) }

        var ppsState by remember { mutableStateOf(PpsState.UNKNOWN) }
        var ppsBusy by remember { mutableStateOf(false) }
        var ppsError by remember { mutableStateOf<String?>(null) }
        var lastTileState by remember { mutableIntStateOf(-1) }
        var currentWifi by remember { mutableStateOf(WifiConnectionInfo()) }
        var wifiLoading by remember { mutableStateOf(false) }
        var wifiError by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()

        // 首次启动/清数据：读取模块配置并导入，失败则保持 configReady=false，下次 resume 重试
        LaunchedEffect(permissionCheckKey) {
            if (!shouldBootstrap || configReady) return@LaunchedEffect
            val result = withContext(Dispatchers.IO) { ModuleConfigExporter.readModuleSnapshot() }
            result.onSuccess { snapshot ->
                // 并发/取消重试时，前一次导入已完成就不再覆盖当前状态
                if (configReady) return@onSuccess
                val imported = ModuleConfigExporter.importSnapshot(snapshot)
                if (userTouchedConfig || hadLocalConfig) {
                    // 已有本地配置或用户在读取完成前已修改：保留本地数据，与模块配置按 id 合并
                    val localPlaces = places.toList()
                    val localTasks = tasks.toList()
                    val mergedPlaces = imported.places + localPlaces.filter { local ->
                        imported.places.none {
                            ModuleConfigExporter.sanitizeId(it.id) ==
                                ModuleConfigExporter.sanitizeId(local.id)
                        }
                    }
                    val mergedTasks = imported.tasks + localTasks.filter { local ->
                        imported.tasks.none { it.id == local.id }
                    }
                    val baseline = configSignature(
                        imported.places,
                        imported.tasks,
                        imported.travelMode ?: travelMode,
                    )
                    places.clear()
                    places.addAll(mergedPlaces)
                    tasks.clear()
                    tasks.addAll(mergedTasks)
                    if (!travelModeTouched) {
                        imported.travelMode?.let {
                            travelMode = it
                            AppPreferences.saveTravelMode(context, it)
                        }
                    }
                    imported.manualProtect?.let { AppPreferences.saveManualProtect(context, it) }
                    placesPersistenceEnabled = true
                    tasksPersistenceEnabled = true
                    AppPreferences.savePlaces(context, mergedPlaces)
                    AppPreferences.saveTasks(context, mergedTasks)
                    lastExportedKey = baseline
                    AppPreferences.saveLastExportedKey(context, baseline)
                    AppPreferences.markBootstrapDone(context)
                    configReady = true
                    Toast.makeText(
                        context,
                        "已合并本地修改与模块配置，正在同步",
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    places.clear()
                    places.addAll(imported.places)
                    tasks.clear()
                    tasks.addAll(imported.tasks)
                    imported.travelMode?.let {
                        travelMode = it
                        AppPreferences.saveTravelMode(context, it)
                    }
                    imported.manualProtect?.let { AppPreferences.saveManualProtect(context, it) }
                    placesPersistenceEnabled = true
                    tasksPersistenceEnabled = true
                    AppPreferences.savePlaces(context, imported.places)
                    AppPreferences.saveTasks(context, imported.tasks)
                    val baseline = configSignature(
                        imported.places,
                        imported.tasks,
                        imported.travelMode ?: travelMode,
                    )
                    lastExportedKey = baseline
                    AppPreferences.saveLastExportedKey(context, baseline)
                    AppPreferences.markBootstrapDone(context)
                    configReady = true
                    if (imported.warnings.isNotEmpty()) {
                        Toast.makeText(
                            context,
                            "已导入模块配置；${imported.warnings.size} 条无效记录已跳过",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }.onFailure { error ->
                // 不自动导出空配置；保留本地修改，下次 resume 或授权后重试读取
                Toast.makeText(
                    context,
                    "无法读取模块配置，暂不同步：${error.message ?: "未知错误"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        // 配置变更后导出给模块（地点 / 任务 / 出差模式）；Root 授权后重试一次
        LaunchedEffect(placesKey, tasksKey, travelMode, rootAvailable, exportReady) {
            if (!exportReady) return@LaunchedEffect
            // root 检查未完成或不可用时禁止导出
            if (rootAvailable != true) return@LaunchedEffect
            if (exportKey == lastExportedKey) return@LaunchedEffect
            // 连续编辑时合并为一次写入
            delay(400)
            val key = exportKey
            val generation = exportGeneration.incrementAndGet()
            val placeSnapshot = places.toList()
            val taskSnapshot = tasks.toList()
            val travelSnapshot = travelMode
            var applied = false
            var errorMessage: String? = null

            for (attempt in 0 until 3) {
                val result = withContext(Dispatchers.IO) {
                    ModuleConfigExporter.export(
                        context = context,
                        places = placeSnapshot,
                        tasks = taskSnapshot,
                        travelMode = travelSnapshot,
                        isSnapshotCurrent = { latestExportKeyRef.get() == key },
                    )
                }
                if (result.isSuccess) {
                    applied = result.getOrThrow().applied
                    errorMessage = null
                    break
                }
                val failure = result.exceptionOrNull()
                errorMessage = failure?.message ?: "未知错误"
                val retryable = (failure as? ModuleConfigExporter.ExportFailure)?.retryable ?: true
                if (!retryable || attempt == 2) break
                delay(700)
            }

            if (applied && generation == exportGeneration.get()) {
                lastExportedKey = key
                AppPreferences.saveLastExportedKey(context, key)
            } else if (errorMessage != null && generation == exportGeneration.get()) {
                // 模块未安装时首页已有提示，不再重复弹窗
                if (!errorMessage.contains("No such file") && !errorMessage.contains("not found")) {
                    Toast.makeText(
                        context,
                        "配置同步失败：$errorMessage",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    permissionCheckKey++
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        fun togglePps() {
            if (ppsBusy) return
            scope.launch {
                ppsBusy = true
                ppsError = null
                PpsController.toggle()
                    .onSuccess {
                        ppsState = it
                        PpsController.refreshTile(context)
                    }
                    .onFailure {
                        ppsError = it.message ?: "切换 PPS 失败"
                        ppsState = PpsController.read()
                    }
                ppsBusy = false
            }
        }

        LaunchedEffect(permissionCheckKey) {
            notificationGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            val hasRoot = withContext(Dispatchers.IO) { RootUtils.isRootAvailable() }
            rootAvailable = hasRoot
            val tileState = context.getSharedPreferences("tile_prefs", Context.MODE_PRIVATE)
                .getInt("tile_state", -1)
            if (lastTileState >= 0 && tileState != lastTileState) {
                ppsError = null
            }
            lastTileState = tileState
            ppsState = PpsController.read()
            // resume 只读偏好，避免通知开关在关闭后被旧参数重新打开
            notificationEnabled = AppPreferences.loadNotificationEnabled(context)
            showRootDialog = false
        }

        DisposableEffect(Unit) {
            val stateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val free = intent.getStringExtra(NotificationState.EXTRA_FREE_VALUE)
                    val disabled = intent.getBooleanExtra(NotificationState.EXTRA_DISABLED, false)
                    val missing = intent.getBooleanExtra(NotificationState.EXTRA_MISSING, false)
                    val readFailed =
                        intent.getBooleanExtra(NotificationState.EXTRA_READ_FAILED, false)
                    val stateName = intent.getStringExtra(NotificationState.EXTRA_STATE)
                    ppsState = when {
                        missing || stateName == NotificationState.STATE_MODULE_MISSING ->
                            PpsState.MODULE_MISSING
                        disabled || stateName == NotificationState.STATE_DISABLED ->
                            PpsState.DISABLED
                        stateName == NotificationState.STATE_LOCKED -> PpsState.LOCKED
                        stateName == NotificationState.STATE_PAUSED -> PpsState.PAUSED
                        readFailed || stateName == NotificationState.STATE_READ_FAILED ||
                            stateName == NotificationState.STATE_UNKNOWN -> PpsState.UNKNOWN
                        free == "1" -> PpsState.LOCKED
                        free == "0" -> PpsState.PAUSED
                        else -> PpsState.UNKNOWN
                    }
                    ppsError = null
                    // 通知开关可能在通知面板里被关闭
                    notificationEnabled = AppPreferences.loadNotificationEnabled(context)
                }
            }
            val prefsReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    notificationEnabled = AppPreferences.loadNotificationEnabled(context)
                    if (notificationEnabled) notificationMessage = null
                }
            }
            ContextCompat.registerReceiver(
                context,
                stateReceiver,
                IntentFilter(NotificationState.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            ContextCompat.registerReceiver(
                context,
                prefsReceiver,
                IntentFilter(NotificationState.ACTION_PREFERENCES_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            onDispose {
                context.unregisterReceiver(stateReceiver)
                context.unregisterReceiver(prefsReceiver)
            }
        }

        fun toggleNotification(enabled: Boolean) {
            if (enabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationMessage = "开启通知需要授予通知权限"
                    requestNotificationPermission()
                    return
                }
                notificationEnabled = true
                notificationMessage = null
                context.startService(NotificationState.enabledIntent(context))
            } else {
                notificationEnabled = false
                notificationMessage = null
                context.startService(NotificationState.disabledIntent(context))
            }
            AppPreferences.saveNotificationEnabled(context, enabled)
            NotificationState.broadcastPreferencesChanged(context)
        }

        fun refreshWifiInfo() {
            if (wifiLoading) return
            wifiLoading = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { RootUtils.getCurrentWifiInfo() }
                result.onSuccess { info ->
                    currentWifi = info
                    wifiError = null
                    // 关闭 BSSID 校验的地点：仅按 SSID 匹配，并自动收集新 BSSID
                    if (placesPersistenceEnabled) {
                        places.replaceAll { place ->
                            PlaceMatcher.collectBssidIfNeeded(place, info) ?: place
                        }
                    }
                }.onFailure { error ->
                    wifiError = error.message ?: "读取 WiFi 信息失败"
                }
                wifiLoading = false
            }
        }

        LaunchedEffect(Unit) { refreshWifiInfo() }

        // 打开 App 期间切换 WiFi 时刷新当前连接信息
        DisposableEffect(Unit) {
            val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { refreshWifiInfo() }
                }

                override fun onLost(network: Network) {
                    scope.launch { refreshWifiInfo() }
                }
            }
            val registered = runCatching {
                connectivityManager?.registerDefaultNetworkCallback(callback)
            }.isSuccess
            onDispose {
                if (registered) {
                    try {
                        connectivityManager?.unregisterNetworkCallback(callback)
                    } catch (_: Exception) {
                        // 系统可能已自行注销回调
                    }
                }
            }
        }

        LaunchedEffect(deletedTask) {
            if (deletedTask != null) {
                delay(4000)
                deletedTask = null
            }
        }

        BackHandler(enabled = editorVisible || showAbout || showModuleLog || selectedTab != 0) {
            when {
                editorVisible -> editorVisible = false
                showModuleLog -> showModuleLog = false
                showAbout -> showAbout = false
                selectedTab != 0 -> selectedTab = 0
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    AppTopBar(
                        tab = selectedTab,
                        onAddTask = {
                            editingTask = null
                            editorVisible = true
                        },
                    )
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = AppIcons.Home,
                            label = "首页",
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = AppIcons.Clock,
                            label = "任务",
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = AppIcons.Wifi,
                            label = "地点",
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = AppIcons.Settings,
                            label = "设置",
                        )
                    }
                },
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    when (selectedTab) {
                        0 -> HomeScreen(
                            ppsState = ppsState,
                            ppsBusy = ppsBusy,
                            ppsError = ppsError,
                            rootAvailable = rootAvailable,
                            notificationGranted = notificationGranted,
                            onTogglePps = { togglePps() },
                            onRefresh = { permissionCheckKey++ },
                        )

                        1 -> TasksScreen(
                            tasks = tasks,
                            places = places,
                            onToggle = { task, enabled ->
                                val needsPlace = task.trigger != TaskTrigger.TIME &&
                                    (task.placeId.isNullOrBlank() ||
                                        places.none { it.id == task.placeId })
                                if (enabled && needsPlace) {
                                    Toast.makeText(
                                        context,
                                        "该任务需要先选择有效地点",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    markConfigTouched()
                                    tasksPersistenceEnabled = true
                                    val index = tasks.indexOfFirst { it.id == task.id }
                                    if (index >= 0) {
                                        tasks[index] = tasks[index].copy(enabled = enabled)
                                    }
                                }
                            },
                            onDelete = { task, index ->
                                markConfigTouched()
                                tasksPersistenceEnabled = true
                                val realIndex = tasks.indexOfFirst { it.id == task.id }
                                if (realIndex >= 0) {
                                    tasks.removeAt(realIndex)
                                    deletedTask = DeletedTask(task, realIndex)
                                }
                            },
                            onEdit = { task ->
                                editingTask = task
                                editorVisible = true
                            },
                            onAdd = {
                                editingTask = null
                                editorVisible = true
                            },
                        )

                        2 -> PlacesScreen(
                            places = places,
                            currentWifi = currentWifi,
                            wifiLoading = wifiLoading,
                            wifiError = wifiError,
                            onRefreshWifi = { refreshWifiInfo() },
                            onAdd = {
                                markConfigTouched()
                                placesPersistenceEnabled = true
                                places.add(it)
                            },
                            onUpdate = { updated ->
                                markConfigTouched()
                                placesPersistenceEnabled = true
                                val index = places.indexOfFirst { it.id == updated.id }
                                if (index >= 0) places[index] = updated
                            },
                            onDelete = { place ->
                                markConfigTouched()
                                placesPersistenceEnabled = true
                                tasksPersistenceEnabled = true
                                places.removeAll { it.id == place.id }
                                tasks.replaceAll {
                                    if (it.placeId == place.id) {
                                        it.copy(placeId = null, enabled = false)
                                    } else {
                                        it
                                    }
                                }
                            },
                        )

                        3 -> SettingsScreen(
                            themeMode = themeMode,
                            onThemeModeChange = {
                                themeMode = it
                                AppPreferences.saveThemeMode(context, it)
                            },
                            travelMode = travelMode,
                            onTravelModeChange = {
                                markConfigTouched()
                                travelModeTouched = true
                                travelMode = it
                                AppPreferences.saveTravelMode(context, it)
                            },
                            notificationEnabled = notificationEnabled,
                            notificationGranted = notificationGranted,
                            notificationMessage = notificationMessage,
                            onNotificationEnabledChange = { toggleNotification(it) },
                            onModuleLog = { showModuleLog = true },
                            onAbout = { showAbout = true },
                        )
                    }

                    deletedTask?.let { deleted ->
                        UndoBar(
                            message = "已删除「${deleted.task.name}」",
                            onUndo = {
                                markConfigTouched()
                                tasksPersistenceEnabled = true
                                val insertIndex = deleted.index.coerceIn(0, tasks.size)
                                tasks.add(
                                    insertIndex,
                                    deleted.task.copy(id = System.nanoTime()),
                                )
                                deletedTask = null
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = editorVisible,
                enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(280)) +
                    fadeIn(animationSpec = tween(280)),
                exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(280)) +
                    fadeOut(animationSpec = tween(280)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface),
                ) {
                    TaskEditorScreen(
                        initial = editingTask,
                        places = places,
                        onSave = { saved ->
                            markConfigTouched()
                            tasksPersistenceEnabled = true
                            val index = tasks.indexOfFirst { it.id == saved.id }
                            if (index >= 0) tasks[index] = saved else tasks.add(saved)
                            editorVisible = false
                        },
                        onBack = { editorVisible = false },
                    )
                }
            }

            AnimatedVisibility(
                visible = showAbout,
                enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(280)) +
                    fadeIn(animationSpec = tween(280)),
                exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(280)) +
                    fadeOut(animationSpec = tween(280)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface),
                ) {
                    me.freepps.tile.ui.AboutScreen(onBack = { showAbout = false })
                }
            }

            AnimatedVisibility(
                visible = showModuleLog,
                enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(280)) +
                    fadeIn(animationSpec = tween(280)),
                exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(280)) +
                    fadeOut(animationSpec = tween(280)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface),
                ) {
                    ModuleLogScreen(onBack = { showModuleLog = false })
                }
            }
        }

        AppDialog(
            show = showRootDialog,
            title = "Root 权限检测",
            summary = "FreePPS 需要 Root 权限才能切换 PPS 状态",
            onDismiss = { },
        ) {
            Button(
                onClick = {
                    permissionCheckKey++
                    showRootDialog = false
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("重新检测")
            }
        }
    }
}

@Composable
private fun AppTopBar(
    tab: Int,
    onAddTask: () -> Unit,
) {
    val title = when (tab) {
        0 -> "FreePPS"
        1 -> "自动任务"
        2 -> "地点"
        else -> "设置"
    }
    PageTopBar(
        title = title,
        actions = {
            if (tab == 1) {
                IconButton(onClick = onAddTask) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = "新建任务",
                    )
                }
            }
        },
    )
}
