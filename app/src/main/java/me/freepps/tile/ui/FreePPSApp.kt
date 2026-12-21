package me.freepps.tile.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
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
import me.freepps.tile.ui.component.AppBottomSheet
import me.freepps.tile.ui.component.AppUpdateSheet
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.SheetActions
import me.freepps.tile.ui.component.SheetIconBadge
import me.freepps.tile.ui.component.SheetHeader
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
import me.freepps.tile.util.PpsStateRevision
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.RootStatus
import me.freepps.tile.util.RootUtils
import me.freepps.tile.util.configSignature
import me.freepps.tile.util.lengthPrefixed
import me.freepps.tile.util.placesSignature
import me.freepps.tile.util.tasksSignature
import me.freepps.tile.update.AppUpdateController
import me.freepps.tile.update.UpdateOutcome
import me.freepps.tile.update.UpdateUiState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import me.freepps.tile.ui.component.AppDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import me.freepps.tile.util.UpdateTarget
import me.freepps.tile.R

private data class DeletedTask(val task: TaskUiModel, val index: Int)

private fun updateOutcomeSummary(context: Context, outcome: UpdateOutcome): String = when (outcome) {
    UpdateOutcome.Idle -> context.getString(R.string.update_not_checked)
    UpdateOutcome.Checking -> context.getString(R.string.update_checking)
    UpdateOutcome.UpToDate -> context.getString(R.string.update_up_to_date)
    is UpdateOutcome.Ignored -> context.getString(R.string.update_ignored)
    is UpdateOutcome.Available -> context.getString(R.string.update_available, outcome.release.version.name)
    is UpdateOutcome.Downloading -> context.getString(R.string.update_downloading)
    is UpdateOutcome.Verifying -> context.getString(R.string.update_verifying)
    is UpdateOutcome.Downloaded -> context.getString(R.string.update_downloaded)
    is UpdateOutcome.AwaitingStoragePermission,
    is UpdateOutcome.AwaitingInstallPermission -> context.getString(R.string.update_permission_required)
    is UpdateOutcome.AwaitingSafLocation -> context.getString(R.string.update_choose_location)
    is UpdateOutcome.InstallerLaunched -> context.getString(R.string.update_install_opened)
    is UpdateOutcome.Exported -> context.getString(R.string.update_saved, outcome.displayName)
    is UpdateOutcome.Failed -> context.getString(R.string.update_failed)
}

@Composable
fun FreePPSApp(
    enableNotification: () -> Unit,
    openNotificationSettings: () -> Unit,
) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(AppPreferences.loadThemeMode(context)) }

    FreePPSTheme(mode = themeMode) {
        val updateController = remember(context) { AppUpdateController(context.applicationContext) }
        val updateState by updateController.state.collectAsState()
        DisposableEffect(updateController) {
            onDispose { updateController.close() }
        }
        val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted -> updateController.onLegacyStoragePermissionResult(granted) }
        val moduleSaveLocationLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip"),
        ) { uri ->
            if (uri != null) updateController.exportModuleToSaf(uri)
            else updateController.onSafPickerCancelled()
        }

        var selectedTab by rememberSaveable { mutableIntStateOf(0) }
        var showAbout by remember { mutableStateOf(false) }
        var showModuleLog by rememberSaveable { mutableStateOf(false) }
        var showUpdateSheet by remember { mutableStateOf(false) }
        var appInForeground by remember { mutableStateOf(false) }
        var placesBlockingSheet by remember { mutableStateOf(false) }
        var autoUpdatePromptPending by remember { mutableStateOf(false) }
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

        var rootStatus by remember {
            mutableStateOf(AppPreferences.loadCachedRootStatus(context))
        }
        var notificationAccess by remember { mutableStateOf(NotificationState.access(context)) }
        var notificationEnabled by remember {
            mutableStateOf(AppPreferences.loadNotificationEnabled(context))
        }
        var permissionCheckKey by remember { mutableIntStateOf(0) }
        var placeAddRequestKey by remember { mutableIntStateOf(0) }
        var rootDialogRequested by remember { mutableStateOf(false) }
        var showRootDialog by remember { mutableStateOf(false) }

        var ppsState by remember {
            mutableStateOf(AppPreferences.loadCachedPpsState(context) ?: PpsState.CHECKING)
        }
        var ppsRefreshing by remember { mutableStateOf(false) }
        var ppsBusy by remember { mutableStateOf(false) }
        var ppsError by remember { mutableStateOf<String?>(null) }
        var lastTileState by remember { mutableIntStateOf(-1) }
        var lastPpsReadAt by remember { mutableLongStateOf(0L) }
        val ppsStateRevision = remember { PpsStateRevision() }
        var lastRootCheckAt by remember { mutableLongStateOf(0L) }
        var currentWifi by remember { mutableStateOf(WifiConnectionInfo()) }
        var wifiLoading by remember { mutableStateOf(false) }
        var wifiError by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()

        LaunchedEffect(updateState.module) {
            when (val moduleUpdate = updateState.module) {
                is UpdateOutcome.AwaitingStoragePermission -> {
                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                        legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                }
                is UpdateOutcome.AwaitingSafLocation -> {
                    moduleSaveLocationLauncher.launch(moduleUpdate.file.name)
                }
                else -> Unit
            }
        }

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

        LaunchedEffect(exportKey, rootStatus, exportReady, permissionCheckKey) {
            val config = if (exportReady && rootStatus == RootStatus.GRANTED) {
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
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        appInForeground = true
                        permissionCheckKey++
                        updateController.onForeground()
                    }
                    Lifecycle.Event.ON_PAUSE -> appInForeground = false
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val hasBlockingSurface = editorVisible || showAbout || showModuleLog ||
            showRootDialog || placesBlockingSheet
        LaunchedEffect(
            permissionCheckKey,
            appInForeground,
            hasBlockingSurface,
            showUpdateSheet,
        ) {
            if (!appInForeground || hasBlockingSurface || showUpdateSheet) return@LaunchedEffect
            if (updateController.checkAutomatically()) autoUpdatePromptPending = true
        }

        LaunchedEffect(
            updateState.app,
            updateState.module,
            autoUpdatePromptPending,
            appInForeground,
            hasBlockingSurface,
            showUpdateSheet,
        ) {
            val appFinished = updateState.app != UpdateOutcome.Idle && updateState.app != UpdateOutcome.Checking
            val moduleFinished = updateState.module != UpdateOutcome.Idle && updateState.module != UpdateOutcome.Checking
            if (!autoUpdatePromptPending || !appFinished || !moduleFinished ||
                !appInForeground || hasBlockingSurface || showUpdateSheet
            ) return@LaunchedEffect

            autoUpdatePromptPending = false
            if (updateState.app is UpdateOutcome.Available || updateState.module is UpdateOutcome.Available) {
                showUpdateSheet = true
            }
        }

        fun openManualUpdateCheck() {
            autoUpdatePromptPending = false
            showUpdateSheet = true
            updateController.checkManually()
        }

        fun runUpdatePrimaryAction() {
            val target = updateState.selectedTarget
            val outcome = if (target == UpdateTarget.APP) updateState.app else updateState.module
            fun downloadIsVerifiable(release: me.freepps.tile.util.UpdateRelease): Boolean {
                val asset = release.asset ?: return false
                return asset.sizeBytes > 0L &&
                    (!asset.sha256.isNullOrBlank() || !asset.checksumUrl.isNullOrBlank())
            }
            when (outcome) {
                is UpdateOutcome.Downloading -> updateController.cancelDownload()
                is UpdateOutcome.Available -> {
                    if (downloadIsVerifiable(outcome.release)) updateController.download(target)
                    else updateController.openReleasePage(target)
                }
                is UpdateOutcome.Failed -> when {
                    outcome.release == null -> openManualUpdateCheck()
                    downloadIsVerifiable(outcome.release) -> updateController.download(target)
                    else -> updateController.openReleasePage(target)
                }
                is UpdateOutcome.Downloaded -> {
                    if (target == UpdateTarget.APP) updateController.installAppUpdate()
                    else updateController.exportDownloadedModule()
                }
                is UpdateOutcome.AwaitingSafLocation -> {
                    moduleSaveLocationLauncher.launch(outcome.file.name)
                }
                is UpdateOutcome.AwaitingInstallPermission -> updateController.installAppUpdate()
                is UpdateOutcome.Exported -> updateController.openExportedModule()
                is UpdateOutcome.InstallerLaunched -> showUpdateSheet = false
                is UpdateOutcome.Checking,
                is UpdateOutcome.Verifying,
                is UpdateOutcome.AwaitingStoragePermission -> Unit
                else -> openManualUpdateCheck()
            }
        }

        fun togglePps() {
            if (ppsBusy || ppsRefreshing) return
            scope.launch {
                ppsBusy = true
                ppsError = null
                val actionRevision = ppsStateRevision.publish()
                PpsController.toggle()
                    .onSuccess {
                        if (ppsStateRevision.isCurrent(actionRevision)) {
                            ppsState = it
                            lastPpsReadAt = SystemClock.elapsedRealtime()
                            AppPreferences.saveCachedPpsState(context, it)
                        }
                        PpsController.refreshTile(context)
                    }
                    .onFailure { error ->
                        if (error is RootUtils.RootAccessException) {
                            // 切换时才发现授权被拒绝 / 等待超时：同步原因并弹出针对性的处理建议
                            rootStatus = error.status
                            AppPreferences.saveCachedRootStatus(context, error.status)
                            showRootDialog = true
                        }
                        ppsError = if (error is RootUtils.RootAccessException) {
                            error.status.guidance
                        } else {
                            error.message ?: "切换 PPS 失败"
                        }
                        val readRevision = ppsStateRevision.beginRead()
                        val refreshed = PpsController.read()
                        if (ppsStateRevision.isCurrent(readRevision)) {
                            ppsState = refreshed
                            lastPpsReadAt = SystemClock.elapsedRealtime()
                            if (refreshed != PpsState.CHECKING) {
                                AppPreferences.saveCachedPpsState(context, refreshed)
                            }
                        }
                    }
                ppsBusy = false
            }
        }

        LaunchedEffect(permissionCheckKey) {
            notificationAccess = NotificationState.access(context)
            notificationEnabled = NotificationState.isEnabled(context)
            val rootCheckRequested = rootDialogRequested
            val rootNow = SystemClock.elapsedRealtime()
            var checkedRoot: RootStatus? = null
            if (rootCheckRequested || rootStatus == null || rootNow - lastRootCheckAt >= 5_000L) {
                lastRootCheckAt = rootNow
                val status = withContext(Dispatchers.IO) { RootUtils.rootStatus() }
                rootStatus = status
                AppPreferences.saveCachedRootStatus(context, status)
                checkedRoot = status
            }
            if (rootCheckRequested) {
                showRootDialog = checkedRoot != null && checkedRoot != RootStatus.GRANTED
                rootDialogRequested = false
            }
            val tileState = context.getSharedPreferences("tile_prefs", Context.MODE_PRIVATE)
                .getInt("tile_state", -1)
            if (lastTileState >= 0 && tileState != lastTileState) {
                ppsError = null
            }
            lastTileState = tileState
            // 广播优先：2 秒内已由 ACTION_STATE_CHANGED 更新过就不再重读 root shell；
            // 无缓存（CHECKING）时立即读取。刷新期间保留旧状态，完成后原子替换。
            val ppsNow = SystemClock.elapsedRealtime()
            if (ppsState == PpsState.CHECKING || ppsNow - lastPpsReadAt >= 2_000L) {
                ppsRefreshing = true
                try {
                    val readRevision = ppsStateRevision.beginRead()
                    val state = PpsController.read()
                    if (ppsStateRevision.isCurrent(readRevision)) {
                        ppsState = state
                        lastPpsReadAt = SystemClock.elapsedRealtime()
                        AppPreferences.saveCachedPpsState(context, state)
                    }
                } finally {
                    ppsRefreshing = false
                }
            }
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
                    val newState = when {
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
                    ppsStateRevision.publish()
                    ppsState = newState
                    lastPpsReadAt = SystemClock.elapsedRealtime()
                    if (newState != PpsState.UNKNOWN && newState != PpsState.CHECKING) {
                        AppPreferences.saveCachedPpsState(context, newState)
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
        val homeRefresh = remember {
            {
                // 手动点击“重新检测”：强制刷新并展示当前 Root 检测结论
                rootDialogRequested = true
                permissionCheckKey += 1
            }
        }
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
                        onRefresh = homeRefresh,
                        onAddTask = topBarAddTask,
                        onAddPlace = { placeAddRequestKey += 1 },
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
                            ppsRefreshing = ppsRefreshing,
                            ppsError = ppsError,
                            rootStatus = rootStatus,
                            notificationAccess = notificationAccess,
                            onTogglePps = homeTogglePps,
                            onRefresh = homeRefresh,
                            onOpenNotificationSettings = openNotificationSettings,
                        )
                    }

                    TabPane(selected = selectedTab == 1, composed = 1 in visitedTabs) {
                        TasksScreen(
                            tasks = tasks,
                            places = places,
                            onToggle = taskToggle,
                            onDelete = taskDelete,
                            onEdit = taskEdit,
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
                            addRequestKey = placeAddRequestKey,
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
                            onCheckUpdates = ::openManualUpdateCheck,
                            updateSummary = context.getString(
                                R.string.update_settings_summary,
                                updateOutcomeSummary(context, updateState.app),
                                updateOutcomeSummary(context, updateState.module),
                            ),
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

        AppBottomSheet(
            show = showRootDialog,
            onDismiss = { showRootDialog = false },
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                SheetIconBadge(
                    glyph = LineGlyph.Shield,
                    tint = me.freepps.tile.ui.theme.LocalFreePPSColors.current.primary,
                    background = me.freepps.tile.ui.theme.LocalFreePPSColors.current.infoSoft,
                )
                val rootSheetStatus = rootStatus?.takeIf { it != RootStatus.GRANTED }
                Text(
                    text = rootSheetStatus?.title ?: "需要 Root 权限",
                    modifier = Modifier.padding(top = 12.dp),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = me.freepps.tile.ui.theme.LocalFreePPSColors.current.textPrimary,
                )
                Text(
                    text = rootSheetStatus?.guidance
                        ?: "FreePPS 需要使用 Root 权限来读取状态与切换 PPS。请检查 Root 管理器后重新检测。",
                    modifier = Modifier.padding(top = 8.dp),
                    fontSize = 12.5.sp,
                    color = me.freepps.tile.ui.theme.LocalFreePPSColors.current.textSecondary,
                )
            }
            SheetActions(
                primaryText = "重新检测",
                onPrimary = {
                    // 弹窗内“重新检测”：绕过 5 秒节流立即重查；仍失败则弹窗保留并刷新原因
                    rootDialogRequested = true
                    permissionCheckKey++
                    showRootDialog = false
                },
                onCancel = { showRootDialog = false },
            )
        }

        AppUpdateSheet(
            show = showUpdateSheet,
            state = updateState,
            onDismiss = { showUpdateSheet = false },
            onPrimary = ::runUpdatePrimaryAction,
            onIgnore = { updateController.ignoreCurrentVersion(updateState.selectedTarget) },
            onSelectTarget = updateController::selectTarget,
            onOpenRelease = { updateController.openReleasePage(updateState.selectedTarget) },
        )
    }
}

@Composable
private fun AppTopBar(
    tab: Int,
    onRefresh: () -> Unit,
    onAddTask: () -> Unit,
    onAddPlace: () -> Unit,
) {
    val title = when (tab) {
        0 -> "FreePPS"
        1 -> "自动任务"
        2 -> "地点"
        else -> "设置"
    }
    val colors = me.freepps.tile.ui.theme.LocalFreePPSColors.current
    PageTopBar(
        title = title,
        actions = {
            when (tab) {
                0 -> IconButton(onClick = onRefresh) {
                    LineGlyphIcon(
                        glyph = LineGlyph.Refresh,
                        tint = colors.primary,
                        modifier = Modifier.semantics { contentDescription = "刷新 PPS 状态" },
                        strokeWidth = 2.dp,
                    )
                }
                1 -> IconButton(onClick = onAddTask) {
                    LineGlyphIcon(
                        glyph = LineGlyph.Plus,
                        tint = colors.textPrimary,
                        modifier = Modifier.semantics { contentDescription = "新建任务" },
                        strokeWidth = 2.dp,
                    )
                }
                2 -> Box(
                    modifier = Modifier
                        .width(80.dp)
                        .height(48.dp)
                        .clickable(role = Role.Button, onClick = onAddPlace)
                        .semantics { contentDescription = "新建地点" },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.infoSoft)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineGlyphIcon(
                            glyph = LineGlyph.Plus,
                            tint = colors.primary,
                            iconSize = 14.dp,
                            strokeWidth = 1.8.dp,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "新建",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                    }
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
