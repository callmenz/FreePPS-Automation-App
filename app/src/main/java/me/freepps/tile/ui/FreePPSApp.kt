package me.freepps.tile.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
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
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.model.ThemeMode
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.UndoBar
import me.freepps.tile.ui.screen.HomeScreen
import me.freepps.tile.ui.screen.ModuleLogScreen
import me.freepps.tile.ui.screen.PlacesScreen
import me.freepps.tile.ui.screen.SettingsScreen
import me.freepps.tile.ui.screen.TaskEditorScreen
import me.freepps.tile.ui.screen.TasksScreen
import me.freepps.tile.ui.theme.FreePPSTheme
import me.freepps.tile.util.PpsController
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.NotificationState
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

private data class DeletedTask(val task: TaskUiModel, val index: Int)

@Composable
fun FreePPSApp(
    requestNotificationPermission: () -> Unit = {},
    notificationEnabledRequested: Boolean = false,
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
        var travelMode by remember { mutableStateOf(AppPreferences.loadTravelMode(context)) }

        val tasks = remember { mutableStateListOf<TaskUiModel>().apply { addAll(FakeFreePpsData.tasks()) } }
        val places = remember { mutableStateListOf<PlaceUiModel>().apply { addAll(FakeFreePpsData.places()) } }

        var rootAvailable by remember { mutableStateOf<Boolean?>(null) }
        var notificationGranted by remember { mutableStateOf(false) }
        var notificationEnabled by remember {
            mutableStateOf(
                AppPreferences.loadNotificationEnabled(context) || notificationEnabledRequested
            )
        }
        var notificationMessage by remember { mutableStateOf<String?>(null) }
        var permissionCheckKey by remember { mutableIntStateOf(0) }
        var showRootDialog by remember { mutableStateOf(false) }

        var ppsState by remember { mutableStateOf(PpsState.UNKNOWN) }
        var ppsBusy by remember { mutableStateOf(false) }
        var ppsError by remember { mutableStateOf<String?>(null) }
        var lastTileState by remember { mutableIntStateOf(-1) }
        val scope = rememberCoroutineScope()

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
            notificationEnabled = AppPreferences.loadNotificationEnabled(context) || notificationEnabledRequested
            showRootDialog = false
        }

        DisposableEffect(Unit) {
            val stateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val value = intent.getStringExtra(NotificationState.EXTRA_FREE_VALUE)
                    if (value == "1") {
                        ppsState = PpsState.LOCKED
                    } else if (value == "0") {
                        ppsState = PpsState.PAUSED
                    }
                    ppsError = null
                    // 通知开关可能在通知面板里被关闭
                    notificationEnabled = AppPreferences.loadNotificationEnabled(context)
                }
            }
            val prefsReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    notificationEnabled = AppPreferences.loadNotificationEnabled(context)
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
                                val index = tasks.indexOfFirst { it.id == task.id }
                                if (index >= 0) tasks[index] = tasks[index].copy(enabled = enabled)
                            },
                            onDelete = { task, index ->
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
                            onAdd = { places.add(it) },
                            onUpdate = { updated ->
                                val index = places.indexOfFirst { it.id == updated.id }
                                if (index >= 0) places[index] = updated
                            },
                            onDelete = { place ->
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
