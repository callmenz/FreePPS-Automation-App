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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.SectionTitle
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    rootAvailable: Boolean?,
    notificationGranted: Boolean,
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
        item { StatusHeroCard(dark = dark) }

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
                                text = "刷新权限状态",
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
                            title = "添加磁贴",
                            summary = "在控制中心添加 FreePPS 磁贴",
                            iconColor = iconColor,
                        )
                        SectionDivider(color = dividerColor)
                        UsageRow(
                            glyph = LineGlyph.Toggle,
                            title = "切换状态",
                            summary = "点击磁贴快速切换 PPS 开关",
                            iconColor = iconColor,
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "自动任务与地点在底部标签页管理",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun StatusHeroCard(dark: Boolean) {
    val brush = if (dark) {
        Brush.linearGradient(listOf(Color(0xFF12301B), Color(0xFF173B23)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFEAF9EE), Color(0xFFD7F1DF)))
    }
    val ringColor = Color(0xFF34C759)
    val labelColor = if (dark) Color(0xFF7ED99A) else Color(0xFF2E7D32)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(brush),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(
                x = size.width - 18.dp.toPx(),
                y = size.height * 0.74f,
            )
            val ringRadius = 64.dp.toPx()
            val strokeWidth = 9.dp.toPx()
            drawCircle(
                color = ringColor.copy(alpha = if (dark) 0.22f else 0.28f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = strokeWidth),
            )
            val check = Path().apply {
                moveTo(center.x - 30.dp.toPx(), center.y)
                lineTo(center.x - 12.dp.toPx(), center.y + 18.dp.toPx())
                lineTo(center.x + 18.dp.toPx(), center.y - 18.dp.toPx())
            }
            drawPath(
                path = check,
                color = ringColor.copy(alpha = if (dark) 0.45f else 0.50f),
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ringColor),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = "PPS 状态正常",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor,
                )
            }
            Text(
                text = "已锁定 PPS",
                modifier = Modifier.padding(top = 7.dp),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "当前 WiFi：MyHome · 地点：家",
                modifier = Modifier.padding(top = 8.dp),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = "下次任务：今天 22:30 · 暂停 PPS",
                modifier = Modifier.padding(top = 3.dp),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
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
