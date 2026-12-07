package me.freepps.tile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.ui.component.AppDialog
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.util.RootUtils
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val themeTabs = listOf("跟随系统", "浅色", "深色")

private fun intervalLabel(seconds: Int): String =
    if (seconds >= 60 && seconds % 60 == 0) "${seconds / 60} 分钟" else "$seconds 秒"

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    travelMode: Boolean,
    onTravelModeChange: (Boolean) -> Unit,
    notificationEnabled: Boolean,
    notificationGranted: Boolean,
    notificationMessage: String?,
    onNotificationEnabledChange: (Boolean) -> Unit,
    onModuleLog: () -> Unit,
    onAbout: () -> Unit,
) {
    val context = LocalContext.current
    val versionName = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    val scope = rememberCoroutineScope()
    var intervalSeconds by remember { mutableStateOf<Int?>(null) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var intervalMessage by remember { mutableStateOf<String?>(null) }
    var intervalBusy by remember { mutableStateOf(false) }
    var customIntervalText by remember { mutableStateOf("") }

    fun selectInterval(seconds: Int) {
        if (intervalBusy) return
        scope.launch {
            intervalBusy = true
            intervalMessage = null
            val result = withContext(Dispatchers.IO) {
                RootUtils.setWifiProbeInterval(seconds).mapCatching {
                    RootUtils.restartWifiProbeIfRunning().getOrThrow()
                    seconds
                }
            }
            result
                .onSuccess {
                    intervalSeconds = it
                    showIntervalDialog = false
                }
                .onFailure {
                    intervalMessage = it.message ?: "设置采样间隔失败"
                }
            intervalBusy = false
        }
    }

    fun applyCustomInterval() {
        val value = customIntervalText.toIntOrNull()
        if (value == null || value !in 10..3600) {
            intervalMessage = "请输入 10–3600 秒"
            return
        }
        selectInterval(value)
    }

    LaunchedEffect(Unit) {
        intervalSeconds = withContext(Dispatchers.IO) {
            RootUtils.getWifiProbeInterval().getOrNull()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle("外观") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "主题模式",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "跟随系统时，随日夜自动切换",
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    ThemeModeSelector(
                        selectedIndex = themeMode.ordinal,
                        onSelect = { onThemeModeChange(ThemeMode.entries[it]) },
                    )
                }
            }
        }

        item { SectionTitle("通知") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "状态通知",
                    summary = when {
                        !notificationEnabled -> "关闭后不再显示状态通知，磁贴仍可使用"
                        !notificationGranted -> "系统通知权限未授予，请先在系统中授权"
                        notificationMessage != null -> notificationMessage
                        else -> "状态变化时显示通知，可随时关闭"
                    },
                    endActions = {
                        Switch(
                            checked = notificationEnabled,
                            onCheckedChange = onNotificationEnabledChange,
                        )
                    },
                )
            }
        }

        item { SectionTitle("自动化") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "出差模式",
                    summary = "暂停全部自动任务，自动任务接入后生效",
                    endActions = {
                        Switch(
                            checked = travelMode,
                            onCheckedChange = onTravelModeChange,
                        )
                    },
                )
            }
        }

        item { SectionTitle("诊断") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "WiFi 识别日志",
                    summary = "查看模块采集的 SSID/BSSID 与连接状态",
                    onClick = onModuleLog,
                )
                BasicComponent(
                    title = "WiFi 采样间隔",
                    summary = "连续采样时每隔多久检查一次",
                    endActions = {
                        Text(
                            text = intervalSeconds?.let { intervalLabel(it) } ?: "—",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                    onClick = {
                        customIntervalText = intervalSeconds?.toString().orEmpty()
                        intervalMessage = null
                        showIntervalDialog = true
                    },
                )
            }
        }

        item { SectionTitle("关于") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "版本",
                    endActions = {
                        Text(
                            text = versionName.ifBlank { "—" },
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                )
                BasicComponent(
                    title = "关于 FreePPS",
                    summary = "作者、开源地址与许可证",
                    onClick = onAbout,
                )
            }
        }

        item {
            Text(
                text = "Root 权限状态请在首页查看与刷新",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }

    AppDialog(
        show = showIntervalDialog,
        title = "WiFi 采样间隔",
        summary = "修改后立即应用；连续采样运行中会自动重启采样进程",
        onDismiss = { showIntervalDialog = false },
    ) {
        Column {
            Text(
                text = "常用间隔",
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(15, 30, 60, 300).forEach { seconds ->
                    IntervalPreset(
                        seconds = seconds,
                        selected = intervalSeconds == seconds,
                        modifier = Modifier.weight(1f),
                        onClick = { selectInterval(seconds) },
                    )
                }
            }

            TextField(
                value = customIntervalText,
                onValueChange = { input ->
                    if (input.length <= 4 && input.all { it.isDigit() }) {
                        customIntervalText = input
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                label = "自定义间隔（秒）",
            )
            Text(
                text = "范围 10–3600 秒",
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 10.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Button(
                onClick = { applyCustomInterval() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                enabled = !intervalBusy &&
                    (customIntervalText.toIntOrNull()?.let { it in 10..3600 } == true),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = "应用自定义间隔",
                    fontSize = 14.sp,
                )
            }
            intervalMessage?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(top = 8.dp),
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun IntervalPreset(
    seconds: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primaryContainer
                else MiuixTheme.colorScheme.secondaryContainer
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = intervalLabel(seconds),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) {
                MiuixTheme.colorScheme.onPrimaryContainer
            } else {
                MiuixTheme.colorScheme.onSecondaryContainer
            },
        )
    }
}

@Composable
private fun ThemeModeSelector(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        themeTabs.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (selected) MiuixTheme.colorScheme.surfaceContainer
                        else MiuixTheme.colorScheme.surface
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) MiuixTheme.colorScheme.onSurface
                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}
