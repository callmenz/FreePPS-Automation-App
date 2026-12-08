package me.freepps.tile.ui.screen

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.util.PpsState
import top.yukonga.miuix.kmp.basic.Card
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
                Card(modifier = Modifier.fillMaxWidth()) {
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
                Card(modifier = Modifier.fillMaxWidth()) {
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

    val brush = when {
        paused -> if (dark) {
            Brush.linearGradient(listOf(Color(0xFF3A2A12), Color(0xFF4A3517)))
        } else {
            Brush.linearGradient(listOf(Color(0xFFFFF4E5), Color(0xFFFFE7C2)))
        }

        locked -> if (dark) {
            Brush.linearGradient(listOf(Color(0xFF12301B), Color(0xFF173B23)))
        } else {
            Brush.linearGradient(listOf(Color(0xFFEAF9EE), Color(0xFFD7F1DF)))
        }

        else -> Brush.linearGradient(
            listOf(
                MiuixTheme.colorScheme.surfaceContainer,
                MiuixTheme.colorScheme.surfaceContainerHigh,
            )
        )
    }

    val accent = when {
        paused -> if (dark) Color(0xFFFFC46B) else Color(0xFFB45309)
        locked -> if (dark) Color(0xFF7ED99A) else Color(0xFF2E7D32)
        else -> MiuixTheme.colorScheme.primary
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

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(brush),
    ) {
        if (known) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val center = Offset(
                    x = size.width - 18.dp.toPx(),
                    y = size.height * 0.40f,
                )
                val ringRadius = 54.dp.toPx()
                val strokeWidth = 8.5.dp.toPx()
                drawCircle(
                    color = accent.copy(alpha = if (dark) 0.22f else 0.28f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = strokeWidth),
                )
                if (locked) {
                    val check = Path().apply {
                        moveTo(center.x - 30.dp.toPx(), center.y)
                        lineTo(center.x - 12.dp.toPx(), center.y + 18.dp.toPx())
                        lineTo(center.x + 18.dp.toPx(), center.y - 18.dp.toPx())
                    }
                    drawPath(
                        path = check,
                        color = accent.copy(alpha = if (dark) 0.45f else 0.50f),
                        style = Stroke(
                            width = strokeWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                } else {
                    val barWidth = 11.dp.toPx()
                    val barHeight = 42.dp.toPx()
                    val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    drawRoundRect(
                        color = accent.copy(alpha = if (dark) 0.45f else 0.50f),
                        topLeft = Offset(center.x - 18.dp.toPx(), center.y - barHeight / 2),
                        size = Size(barWidth, barHeight),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        color = accent.copy(alpha = if (dark) 0.45f else 0.50f),
                        topLeft = Offset(center.x + 7.dp.toPx(), center.y - barHeight / 2),
                        size = Size(barWidth, barHeight),
                        cornerRadius = radius,
                    )
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
            Text(
                text = title,
                modifier = Modifier.padding(top = 7.dp),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                modifier = Modifier.padding(top = 8.dp),
                fontSize = 12.sp,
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f))
                    .clickable(enabled = !ppsBusy) {
                        if (known) onTogglePps() else onRefresh()
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ppsBusy) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        accent
                    },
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
