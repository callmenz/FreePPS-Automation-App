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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.ThemeMode
import me.freepps.tile.ui.component.SectionTitle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val themeTabs = listOf("跟随系统", "浅色", "深色")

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
                    summary = "暂停全部自动任务，手动操作与磁贴仍可用",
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
                    title = "自动任务日志",
                    summary = "查看 WiFi 事件、任务执行记录与监听状态",
                    onClick = onModuleLog,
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
                text = "自动任务基于系统 WiFi 事件触发，无定时轮询；Root 权限状态请在首页查看与刷新",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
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
