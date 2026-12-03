package me.freepps.tile.ui.screen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.ThemeMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val themeTabs = listOf("跟随系统", "浅色", "深色")

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    travelMode: Boolean,
    onTravelModeChange: (Boolean) -> Unit,
    rootAvailable: Boolean?,
    notificationGranted: Boolean,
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
        item { SmallTitle(text = "外观") }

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
                    TabRow(
                        tabs = themeTabs,
                        selectedTabIndex = themeMode.ordinal,
                        onTabSelected = { onThemeModeChange(ThemeMode.entries[it]) },
                    )
                }
            }
        }

        item { SmallTitle(text = "自动化") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "出差模式",
                    summary = "暂停全部自动任务，手动磁贴仍可用",
                    endActions = {
                        Switch(
                            checked = travelMode,
                            onCheckedChange = onTravelModeChange,
                        )
                    },
                )
            }
        }

        item { SmallTitle(text = "权限") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "通知权限",
                    endActions = {
                        Text(
                            text = if (notificationGranted) "已授予" else "未授予",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                )
                BasicComponent(
                    title = "Root 权限",
                    endActions = {
                        Text(
                            text = when (rootAvailable) {
                                true -> "已启用"
                                false -> "未启用"
                                null -> "检测中"
                            },
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                )
            }
        }

        item { SmallTitle(text = "关于") }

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
                    title = "开源地址",
                    endActions = {
                        Text(
                            text = "GitHub",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                    onClick = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/Seyud/FreePPS"),
                            )
                        )
                    },
                )
            }
        }
    }
}
