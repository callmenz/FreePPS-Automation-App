package me.freepps.tile.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import me.freepps.tile.util.ModuleConfigSync
import me.freepps.tile.util.NotificationAccess
import me.freepps.tile.util.NotificationState
import me.freepps.tile.util.PlaceMatcher
import me.freepps.tile.util.PpsController
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.RootUtils
import me.freepps.tile.util.configSignature
import me.freepps.tile.util.lengthPrefixed
import me.freepps.tile.util.placesSignature
import me.freepps.tile.util.tasksSignature
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import me.freepps.tile.ui.component.AppDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class DeletedTask(val task: TaskUiModel, val index: Int)

@Composable
fun FreePPSApp(
    enableNotification: () -> Unit,
    openNotificationSettings: () -> Unit,
) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(AppPreferences.loadThemeMode(context)) }

    FreePPSTheme(mode = themeMode) {
        var selectedTab by rememberSaveable { mutableIntStateOf(0) }
        var showAbout by remember { mutableStateOf(false) }
        var showModuleLog by rememberSaveable { mutableStateOf(false) }
        var logRefreshKey by remember { mutableIntStateOf(0) }
        var editorVisible by remember { mutableStateOf(false) }
        var editingTask by remember { mutableStateOf<TaskUiModel?>(null) }
        var deletedTask by remember { mutableStateOf<DeletedTask?>(null) }

        // tab 常驻：访问过的页保持组合，切换只切显隐，消除整屏重算的换页卡顿。
        // 启动后错峰补齐其余 tab，避免首帧一次性组合四页。
        var visitedTabs by remember { mutableStateOf(setOf(0)) }
        LaunchedEffect(selectedTab) { visitedTabs = visitedTabs + selectedTab }
        LaunchedEffect(Unit) {
            delay(500)
            visitedTabs = visitedTabs + 1
            delay(250)
            visitedTabs = visitedTabs + 2
            delay(250)
            visitedTabs = visitedTabs + 3
        }

        val defaultPlaces = remember { FakeFreePpsData.places() }
        val defaultTasks = remember { FakeFreePpsData.tasks() }
        val placesLoad = remember { AppPreferences.loadPlaces(context, defaultPlaces) }
        val tasksLoad = remember { AppPreferences.loadTasks(context, defaultTasks) }
        val hadLocalConfig = remember { AppPreferences.hasLocalConfig(context) }
        val bootstrapPending = remember { AppPreferences.isBootstrapPending(context) }
        // 已有本地配置的旧版本升级保持“修改后导出”。导入中断时继续合并待处理的修改。
        val shouldBootstrap = !hadLocalConfig || bootstrapPending

        val tasks = remember {
            mutableStateListOf<TaskUiModel>().apply { addAll(tasksLoad.items) }
        }
        val places = remember {
            mutableStateListOf<PlaceUiModel>().apply { addAll(placesLoad.items) }
        }
        var travelMode by remember { mutableStateOf(AppPreferences.loadTravelMode(context)) }
        var pendingTravelMode by remember { mutableStateOf(AppPreferences.loadPendingTravelMode(context)) }

        // root 检查 + 模块配置导入完成前禁止导出，避免用空配置覆盖模块
        var configReady by remember { mutableStateOf(false) }
        var placesPersistenceEnabled by remember {
            mutableStateOf(hadLocalConfig && !placesLoad.corrupted)
        }
        var tasksPersistenceEnabled by remember {
            mutableStateOf(hadLocalConfig && !tasksLoad.corrupted)
        }
        var userTouchedConfig by remember { mutableStateOf(false) }

        // 签名只在列表内容真变化时重算，避免无关重组反复拼字符串
        val placesKey by remember { derivedStateOf { placesSignature(places) } }
        val tasksKey by remember { derivedStateOf { tasksSignature(tasks) } }
        val exportKey = lengthPrefixed(listOf(placesKey, tasksKey, travelMode.toString()))
        // 某类本地数据损坏且尚未被用户重写时暂停导出，避免把空/残缺数据写回模块
        val exportReady = configReady &&
            (!placesLoad.corrupted || placesPersistenceEnabled) &&
            (!tasksLoad.corrupted || tasksPersistenceEnabled)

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
            if (AppPreferences.loadLastExportedKey(context) == null) {
                val baseline = configSignature(places.toList(), tasks.toList(), travelMode)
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
        var notificationAccess by remember { mutableStateOf(NotificationState.access(context)) }
        var notificationEnabled by remember {
            mutableStateOf(AppPreferences.loadNotificationEnabled(context))
        }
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
            val result = withContext(Dispatchers.IO) {
                ModuleConfigExporter.readModuleSnapshot().mapCatching { snapshot ->
                    ModuleConfigExporter.importSnapshot(snapshot) to snapshot.syncStamp
                }
            }
            result.onSuccess { (imported, moduleBase) ->
                if (configReady) return@onSuccess
                val mergeLocal = userTouchedConfig || hadLocalConfig || pendingTravelMode != null
                val placeIds = imported.places.mapTo(mutableSetOf()) { ModuleConfigExporter.sanitizeId(it.id) }
                val taskIds = imported.tasks.mapTo(mutableSetOf()) { it.id }
                val mergedPlaces = imported.places + places.filter { local ->
                    mergeLocal && ModuleConfigExporter.sanitizeId(local.id) !in placeIds
                }
                val mergedTasks = imported.tasks + tasks.filter { mergeLocal && it.id !in taskIds }
                // 用模块原值作基线，不能把用户在导入前的选择误记为已同步。
                val baseline = configSignature(imported.places, imported.tasks, imported.travelMode ?: false)
                travelMode = ModuleConfigSync.bootstrapTravelMode(imported.travelMode, pendingTravelMode)
                places.clear()
                places.addAll(mergedPlaces)
                tasks.clear()
                tasks.addAll(mergedTasks)
                placesPersistenceEnabled = true
                tasksPersistenceEnabled = true
                imported.manualProtect?.let { AppPreferences.saveManualProtect(context, it) }
                AppPreferences.saveTravelMode(context, travelMode)
                AppPreferences.savePlaces(context, mergedPlaces)
                AppPreferences.saveTasks(context, mergedTasks)
                AppPreferences.saveLastExportedKey(context, baseline, moduleBase)
                AppPreferences.markBootstrapDone(context)
                pendingTravelMode = null
                configReady = true
                val message = when {
                    imported.warnings.isNotEmpty() -> "已导入模块配置，${imported.warnings.size} 条记录需核对"
                    mergeLocal -> "已合并本地修改与模块配置，正在同步"
                    else -> null
                }
                if (message != null) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }.onFailure { error ->
                // 不自动导出空配置；保留本地修改，下次 resume 或授权后重试读取
                Toast.makeText(
                    context,
                    "无法读取模块配置，暂不同步：${error.message ?: "未知错误"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        LaunchedEffect(exportKey, rootAvailable, exportReady, permissionCheckKey) {
            val config = if (exportReady && rootAvailable == true) {
                ModuleConfigSync.Config(exportKey, places.toList(), tasks.toList(), travelMode)
            } else null
            ModuleConfigSync.submit(context, config)
        }
        LaunchedEffect(Unit) {
            ModuleConfigSync.errors.collect { errorMessage ->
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
            notificationAccess = NotificationState.access(context)
            notificationEnabled = NotificationState.isEnabled(context)
            val hasRoot = withContext(Dispatchers.IO) { RootUtils.isRootAvailable() }
            rootAvailable = hasRoot
            val tileState = context.getSharedPreferences("tile_prefs", Context.MODE_PRIVATE)
                .getInt("tile_state", -1)
            if (lastTileState >= 0 && tileState != lastTileState) {
                ppsError = null
            }
            lastTileState = tileState
            ppsState = PpsController.read()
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
                    notificationAccess = NotificationState.access(context)
                    notificationEnabled = NotificationState.isEnabled(context)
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

        // 回调 remember 稳定化：tab 切换引起宿主重组时，常驻页参数全稳定可跳过重组，
        // 换页只切 alpha（否则四个常驻页会跟着空重组，实测 15~25ms/次）。
        val homeTogglePps = remember { { togglePps() } }
        val homeRefresh = remember { { permissionCheckKey += 1 } }
        val taskToggle = remember {
            { task: TaskUiModel, enabled: Boolean ->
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
            }
        }
        val taskDelete = remember {
            { task: TaskUiModel, _: Int ->
                markConfigTouched()
                tasksPersistenceEnabled = true
                val realIndex = tasks.indexOfFirst { it.id == task.id }
                if (realIndex >= 0) {
                    tasks.removeAt(realIndex)
                    deletedTask = DeletedTask(task, realIndex)
                }
            }
        }
        val taskEdit = remember {
            { task: TaskUiModel ->
                editingTask = task
                editorVisible = true
            }
        }
        val taskAdd = remember {
            {
                editingTask = null
                editorVisible = true
            }
        }
        val placeRefreshWifi = remember { { refreshWifiInfo() } }
        val placeAdd = remember {
            { place: PlaceUiModel ->
                markConfigTouched()
                placesPersistenceEnabled = true
                places.add(place)
                Unit
            }
        }
        val placeUpdate = remember {
            { updated: PlaceUiModel ->
                markConfigTouched()
                placesPersistenceEnabled = true
                val index = places.indexOfFirst { it.id == updated.id }
                if (index >= 0) places[index] = updated
            }
        }
        val placeDelete = remember {
            { place: PlaceUiModel ->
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
            }
        }
        val settingThemeChange = remember {
            { mode: ThemeMode ->
                if (selectedTab == 3 && !editorVisible && !showAbout && !showModuleLog) {
                    themeMode = mode
                    AppPreferences.saveThemeMode(context, mode)
                }
            }
        }
        val settingTravelChange = remember {
            { enabled: Boolean ->
                val pendingImport = shouldBootstrap && !configReady
                if (pendingImport) pendingTravelMode = enabled
                travelMode = enabled
                AppPreferences.saveTravelMode(context, enabled, pendingImport)
            }
        }
        val settingNotificationChange = remember(enableNotification) {
            { enabled: Boolean ->
                if (enabled) enableNotification() else NotificationState.setEnabled(context, false)
                notificationEnabled = NotificationState.isEnabled(context)
            }
        }
        val settingModuleLog = remember { { showModuleLog = true } }
        val settingAbout = remember { { showAbout = true } }
        val taskOpenLogs = remember { { showModuleLog = true } }
        // 关闭日志页后让任务页重新读取今天最近 2 条，删除/新增日志都能及时反映。
        val closeModuleLog = remember {
            {
                showModuleLog = false
                logRefreshKey += 1
            }
        }
        val topBarAddTask = remember {
            {
                editingTask = null
                editorVisible = true
            }
        }

        BackHandler(enabled = editorVisible || showAbout || showModuleLog || selectedTab != 0) {
            when {
                editorVisible -> editorVisible = false
                showModuleLog -> closeModuleLog()
                showAbout -> showAbout = false
                selectedTab != 0 -> selectedTab = 0
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    AppTopBar(
                        tab = selectedTab,
                        onAddTask = topBarAddTask,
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
                    TabPane(selected = selectedTab == 0, composed = 0 in visitedTabs) {
                        HomeScreen(
                            ppsState = ppsState,
                            ppsBusy = ppsBusy,
                            ppsError = ppsError,
                            rootAvailable = rootAvailable,
                            notificationGranted = notificationAccess == NotificationAccess.ALLOWED ||
                                notificationAccess == NotificationAccess.CHANNEL_BLOCKED,
                            onTogglePps = homeTogglePps,
                            onRefresh = homeRefresh,
                        )
                    }

                    TabPane(selected = selectedTab == 1, composed = 1 in visitedTabs) {
                        TasksScreen(
                            tasks = tasks,
                            places = places,
                            onToggle = taskToggle,
                            onDelete = taskDelete,
                            onEdit = taskEdit,
                            onAdd = taskAdd,
                            onOpenLogs = taskOpenLogs,
                            refreshKey = permissionCheckKey + logRefreshKey,
                        )
                    }

                    TabPane(selected = selectedTab == 2, composed = 2 in visitedTabs) {
                        PlacesScreen(
                            places = places,
                            currentWifi = currentWifi,
                            wifiLoading = wifiLoading,
                            wifiError = wifiError,
                            onRefreshWifi = placeRefreshWifi,
                            onAdd = placeAdd,
                            onUpdate = placeUpdate,
                            onDelete = placeDelete,
                        )
                    }

                    TabPane(selected = selectedTab == 3, composed = 3 in visitedTabs) {
                        SettingsScreen(
                            themeMode = themeMode,
                            onThemeModeChange = settingThemeChange,
                            travelMode = travelMode,
                            onTravelModeChange = settingTravelChange,
                            notificationEnabled = notificationEnabled,
                            notificationAccess = notificationAccess,
                            onNotificationEnabledChange = settingNotificationChange,
                            onOpenNotificationSettings = openNotificationSettings,
                            onModuleLog = settingModuleLog,
                            onAbout = settingAbout,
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
                                    deleted.task,
                                )
                                deletedTask = null
                            },
                            modifier = Modifier
                                .zIndex(2f)
                                .align(Alignment.BottomCenter)
                                .padding(16.dp),
                        )
                    }
                }
            }

            // 让全屏子页的空白处也参与触摸命中，避免点击落到下方的标签页。
            val overlayInput = Modifier.pointerInput(Unit) {}
            AnimatedVisibility(
                visible = editorVisible,
                modifier = overlayInput,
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
                            // 编辑时若调度字段变化会生成新 ID；这里必须按编辑前的原始 ID 替换，
                            // 否则会留下旧任务并新增一条，造成重复触发。
                            val originalId = editingTask?.id
                            val index = tasks.indexOfFirst { it.id == (originalId ?: saved.id) }
                            if (index >= 0) tasks[index] = saved else tasks.add(saved)
                            editingTask = null
                            editorVisible = false
                        },
                        onBack = { editorVisible = false },
                    )
                }
            }

            AnimatedVisibility(
                visible = showAbout,
                modifier = overlayInput,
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
                modifier = overlayInput,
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
                    ModuleLogScreen(
                        resumeKey = permissionCheckKey,
                        onBack = closeModuleLog,
                        placeNames = places.associate { it.id to it.name },
                    )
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

/**
 * tab 常驻页容器：组合一次后保持存活，切换只改 alpha 与输入/语义可见性，
 * 避免换页整屏重组合+重录绘制列表（真机实测 debug 包约 150ms/次）。
 * 隐藏页在子控件之前消费指针事件，并清空语义。
 */
@Composable
private fun TabPane(
    selected: Boolean,
    composed: Boolean,
    content: @Composable () -> Unit,
) {
    if (!composed) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (selected) 1f else 0f)
            .graphicsLayer { alpha = if (selected) 1f else 0f }
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier
                        .clearAndSetSemantics { }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                }
            ),
    ) {
        content()
    }
}
