package me.freepps.tile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.util.PpsState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    ppsState: PpsState,
    ppsBusy: Boolean,
    ppsError: String?,
    rootAvailable: Boolean?,
    notificationGranted: Boolean,
    onTogglePps: () -> Unit,
    onRefresh: () -> Unit,
) {
    val dark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val positiveColor = if (dark) Color(0xFF7ED99A) else Color(0xFF2E9E4F)
    val negativeColor = MiuixTheme.colorScheme.error
    val iconColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val dividerColor = MiuixTheme.colorScheme.dividerLine

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            StatusHeroCard(
                ppsState = ppsState,
                ppsBusy = ppsBusy,
                ppsError = ppsError,
                dark = dark,
                onTogglePps = onTogglePps,
                onRefresh = onRefresh,
            )
        }

        item {
            Column {
                SectionTitle("权限状态")
                Spacer(modifier = Modifier.height(8.dp))
                PlainCard {
                    Column {
                        PermissionRow(
                            glyph = LineGlyph.Bell,
                            title = "通知权限",
                            summary = "用于显示 PPS 状态通知",
                            value = if (notificationGranted) "已授予" else "未授予",
                            valueColor = if (notificationGranted) positiveColor else negativeColor,
                            iconColor = iconColor,
                        )
                        SectionDivider(color = dividerColor)
                        PermissionRow(
                            glyph = LineGlyph.Shield,
                            title = "Root 权限",
                            summary = "用于执行 PPS 切换脚本",
                            value = when (rootAvailable) {
                                true -> "已启用"
                                false -> "未启用"
                                null -> "检测中"
                            },
                            valueColor = when (rootAvailable) {
                                true -> positiveColor
                                false -> negativeColor
                                null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                            iconColor = iconColor,
                        )
                        SectionDivider(color = dividerColor)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onRefresh)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LineGlyphIcon(
                                glyph = LineGlyph.Refresh,
                                tint = MiuixTheme.colorScheme.primary,
                                strokeWidth = 1.8.dp,
                            )
                            Spacer(modifier = Modifier.size(12.dp))
                            Text(
                                text = "刷新权限与 PPS 状态",
                                modifier = Modifier.weight(1f),
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.primary,
                            )
                            LineGlyphIcon(
                                glyph = LineGlyph.ChevronRight,
                                tint = iconColor,
                            )
                        }
                    }
                }
            }
        }

        item {
            Column {
                SectionTitle("使用说明")
                Spacer(modifier = Modifier.height(8.dp))
                PlainCard {
                    Column {
                        UsageRow(
                            glyph = LineGlyph.Tile,
                            title = "快捷磁贴",
                            summary = "在控制中心添加 FreePPS 磁贴，点按即可切换",
                            iconColor = iconColor,
                        )
                        SectionDivider(color = dividerColor)
                        UsageRow(
                            glyph = LineGlyph.Toggle,
                            title = "状态通知",
                            summary = "开关状态变化后由磁贴服务更新通知",
                            iconColor = iconColor,
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "自动任务由模块按 WiFi 事件与本地时间触发，无秒级轮询",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun StatusHeroCard(
    ppsState: PpsState,
    ppsBusy: Boolean,
    ppsError: String?,
    dark: Boolean,
    onTogglePps: () -> Unit,
    onRefresh: () -> Unit,
) {
    val locked = ppsState == PpsState.LOCKED
    val paused = ppsState == PpsState.PAUSED
    val disabled = ppsState == PpsState.DISABLED
    val known = locked || paused

    val containerColor = when {
        paused -> if (dark) Color(0xFF3D300F) else Color(0xFFFFF3C4)
        locked -> if (dark) Color(0xFF1A3825) else Color(0xFFDFFAE4)
        else -> if (dark) Color(0xFF381A1A) else Color(0xFFFAEEEE)
    }
    val statusGlyph = when {
        paused -> LineGlyph.WarningCircle
        locked -> LineGlyph.CheckCircle
        else -> LineGlyph.ErrorCircle
    }
    val statusTint = when {
        paused -> Color(0xFFFFB300)
        locked -> Color(0xFF36D167)
        else -> Color(0xFFD13636)
    }

    val label = when (ppsState) {
        PpsState.LOCKED -> "PPS 状态正常"
        PpsState.PAUSED -> "PPS 已暂停"
        PpsState.DISABLED -> "模块已被管理器禁用"
        PpsState.MODULE_MISSING -> "FreePPS 模块未安装"
        PpsState.ROOT_UNAVAILABLE -> "需要 Root 权限"
        PpsState.UNKNOWN -> "PPS 状态未知"
    }
    val title = when (ppsState) {
        PpsState.LOCKED -> "已锁定 PPS"
        PpsState.PAUSED -> "PPS 已暂停"
        PpsState.DISABLED -> "模块已禁用"
        PpsState.MODULE_MISSING -> "未检测到模块"
        PpsState.ROOT_UNAVAILABLE -> "无法读取状态"
        PpsState.UNKNOWN -> "正在检测 PPS"
    }
    val subtitle = when {
        ppsError != null -> ppsError
        ppsState == PpsState.DISABLED -> "请在 KernelSU/Magisk 中启用模块"
        known -> "由 FreePPS 模块实时反馈"
        ppsState == PpsState.MODULE_MISSING -> "请安装 FreePPS 模块后重试"
        ppsState == PpsState.ROOT_UNAVAILABLE -> "请授予 Root 权限后重试"
        else -> "请检查 Root 权限与模块状态"
    }
    val hint = when {
        disabled -> "启用模块后自动恢复，无需重启 App"
        known -> "自动任务按 WiFi 事件与本地时间触发"
        else -> "点下方按钮重新检测"
    }

    val actionLabel = when {
        ppsBusy -> "切换中…"
        locked -> "暂停 PPS"
        paused -> "锁定 PPS"
        else -> "重新检测"
    }

    // hero 卡不需要整卡点击（动作在内部文字按钮上），不装任何手势/按压反馈
    PlainCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        color = containerColor,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = 50.dp, y = 38.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                LineGlyphIcon(
                    glyph = statusGlyph,
                    tint = statusTint,
                    iconSize = 170.dp,
                    strokeWidth = 8.5.dp,
                )
            }

            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusTint),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = label,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusTint,
                    )
                }
                Text(
                    text = title,
                    modifier = Modifier.padding(top = 12.dp),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 8.dp),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = hint,
                    modifier = Modifier.padding(top = 3.dp),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(36.dp))
                Text(
                    text = actionLabel,
                    modifier = Modifier.clickable(enabled = !ppsBusy) {
                        if (known) onTogglePps() else onRefresh()
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusTint,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    glyph: LineGlyph,
    title: String,
    summary: String,
    value: String,
    valueColor: Color,
    iconColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineGlyphIcon(glyph = glyph, tint = iconColor)
        Spacer(modifier = Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                modifier = Modifier.padding(top = 3.dp),
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Text(
            text = value,
            fontSize = 12.sp,
            color = valueColor,
        )
    }
}

@Composable
private fun UsageRow(
    glyph: LineGlyph,
    title: String,
    summary: String,
    iconColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineGlyphIcon(glyph = glyph, tint = iconColor)
        Spacer(modifier = Modifier.size(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                modifier = Modifier.padding(top = 3.dp),
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun SectionDivider(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(color),
    )
}
