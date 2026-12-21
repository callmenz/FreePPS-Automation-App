package me.freepps.tile.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.ui.theme.LocalFreePPSColors
import me.freepps.tile.util.NotificationAccess
import me.freepps.tile.util.PpsState
import me.freepps.tile.util.RootStatus

@Composable
fun HomeScreen(
    ppsState: PpsState,
    ppsBusy: Boolean,
    ppsRefreshing: Boolean,
    ppsError: String?,
    rootStatus: RootStatus?,
    notificationAccess: NotificationAccess,
    onTogglePps: () -> Unit,
    onRefresh: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val notificationGranted = notificationAccess == NotificationAccess.ALLOWED

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            StatusHeroCard(
                ppsState = ppsState,
                ppsBusy = ppsBusy,
                ppsRefreshing = ppsRefreshing,
                ppsError = ppsError,
                rootStatus = rootStatus,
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
                            summary = if (notificationGranted) {
                                "用于显示 PPS 状态通知"
                            } else {
                                "点此在系统设置中开启通知"
                            },
                            value = when (notificationAccess) {
                                NotificationAccess.ALLOWED -> "已授予"
                                NotificationAccess.PERMISSION_REQUIRED -> "未授予"
                                NotificationAccess.APP_BLOCKED,
                                NotificationAccess.CHANNEL_BLOCKED,
                                -> "已关闭"
                            },
                            valueColor = if (notificationGranted) colors.onSuccessSoft else colors.danger,
                            valueBg = if (notificationGranted) colors.successSoft else colors.dangerSoft,
                            onClick = if (notificationGranted) null else onOpenNotificationSettings,
                        )
                        SectionDivider()
                        PermissionRow(
                            glyph = LineGlyph.Shield,
                            title = "Root 权限",
                            // 直接说明当前结论与怎么处理：未安装 su / 被拒绝 / 等待授权 / 检测失败
                            summary = rootStatus?.summary ?: "用于执行 PPS 切换脚本",
                            value = when (rootStatus) {
                                RootStatus.GRANTED -> "已启用"
                                RootStatus.NOT_ROOTED -> "未获取"
                                RootStatus.DENIED -> "已拒绝"
                                RootStatus.TIMEOUT -> "待授权"
                                RootStatus.ERROR -> "检测失败"
                                null -> "检测中"
                            },
                            valueColor = when (rootStatus) {
                                RootStatus.GRANTED -> colors.onSuccessSoft
                                null -> colors.neutral
                                else -> colors.danger
                            },
                            valueBg = when (rootStatus) {
                                RootStatus.GRANTED -> colors.successSoft
                                null -> colors.neutralContainer
                                else -> colors.dangerSoft
                            },
                            onClick = onRefresh,
                        )
                    }
                }
            }
        }

        item {
            Column {
                SectionTitle("使用说明")
                Spacer(modifier = Modifier.height(8.dp))
                UsageCard()
            }
        }
    }
}

@Composable
private fun StatusHeroCard(
    ppsState: PpsState,
    ppsBusy: Boolean,
    ppsRefreshing: Boolean,
    ppsError: String?,
    rootStatus: RootStatus?,
    onTogglePps: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val locked = ppsState == PpsState.LOCKED
    val paused = ppsState == PpsState.PAUSED
    val rootFailure = rootStatus?.takeIf { it != RootStatus.GRANTED }
    val checking = ppsState == PpsState.CHECKING || ppsState == PpsState.UNKNOWN
    val known = locked || paused

    val containerBrush = when {
        locked -> Brush.linearGradient(listOf(colors.heroStart, colors.heroEnd))
        paused -> Brush.linearGradient(listOf(colors.warningSoft, colors.warningSoft))
        errorState(ppsState) -> Brush.linearGradient(
            listOf(colors.dangerContainer, colors.dangerContainer)
        )
        else -> Brush.linearGradient(
            listOf(colors.neutralContainer, colors.neutralContainer)
        )
    }
    val borderColor = when {
        locked -> colors.heroStroke
        paused -> colors.warning.copy(alpha = 0.35f)
        errorState(ppsState) -> colors.dangerContainerStroke
        else -> colors.neutralContainerStroke
    }
    val statusTint = when {
        locked -> colors.success
        paused -> colors.warning
        errorState(ppsState) -> colors.danger
        else -> colors.neutral
    }
    val pillTextColor = when {
        locked -> colors.onSuccessSoft
        paused -> colors.warning
        errorState(ppsState) -> colors.danger
        else -> colors.textSecondary
    }
    val statusGlyph = when {
        locked -> LineGlyph.CheckCircle
        paused -> LineGlyph.CheckCircle
        errorState(ppsState) -> LineGlyph.ErrorCircle
        else -> LineGlyph.Refresh
    }
    val label = when {
        locked -> "PPS 状态正常"
        paused -> "PPS 已暂停"
        ppsState == PpsState.DISABLED -> "模块状态异常"
        ppsState == PpsState.MODULE_MISSING -> "模块状态异常"
        ppsState == PpsState.ROOT_UNAVAILABLE -> "未获取 Root 权限"
        checking -> "正在确认状态"
        else -> "模块状态异常"
    }
    val title = when {
        locked -> "已锁定 PPS"
        paused -> "PPS 已暂停"
        ppsState == PpsState.DISABLED -> "模块已禁用"
        ppsState == PpsState.MODULE_MISSING -> "未检测到模块"
        ppsState == PpsState.ROOT_UNAVAILABLE -> rootFailure?.title ?: "需要 Root 权限"
        checking -> if (ppsRefreshing) "检测中…" else "检测中…"
        else -> "无法确认状态"
    }
    val subtitle = when {
        ppsError != null -> ppsError
        locked || paused -> "由 FreePPS 模块实时反馈"
        ppsState == PpsState.DISABLED -> "请在 KernelSU/Magisk 中启用模块"
        ppsState == PpsState.MODULE_MISSING -> "请安装 FreePPS 模块后重试"
        ppsState == PpsState.ROOT_UNAVAILABLE -> rootFailure?.guidance ?: "请授予 Root 权限后重试"
        else -> "正在读取 PPS 状态"
    }
    val hint = when {
        locked || paused -> "自动任务按 WiFi 事件与本地时间触发"
        ppsState == PpsState.DISABLED -> "启用模块后自动恢复，无需重启 App"
        checking -> "读取完成后自动更新"
        else -> "点此重新检测"
    }
    val actionText = when {
        ppsBusy -> "切换中…"
        ppsRefreshing -> "检测中…"
        locked -> "暂停 PPS"
        paused -> "锁定 PPS"
        checking -> "检测中…"
        else -> "重新检测"
    }
    val actionGlyph = when {
        locked -> LineGlyph.Pause
        paused -> LineGlyph.Lock
        checking -> LineGlyph.Refresh
        else -> LineGlyph.Refresh
    }
    val actionEnabled = !ppsBusy && !ppsRefreshing && !checking
    val buttonBg = when {
        locked -> colors.heroButtonBg
        paused -> colors.card
        errorState(ppsState) -> colors.card
        else -> colors.card
    }
    val buttonStroke = when {
        locked -> colors.heroButtonStroke
        paused -> colors.warning.copy(alpha = 0.45f)
        errorState(ppsState) -> colors.danger.copy(alpha = 0.45f)
        else -> colors.neutralContainerStroke
    }
    val buttonContent = when {
        locked -> colors.heroButtonText
        paused -> colors.warning
        errorState(ppsState) -> colors.danger
        else -> colors.neutral
    }

    PlainCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        color = Color.Transparent,
        borderColor = borderColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(containerBrush)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            LineGlyphIcon(
                glyph = statusGlyph,
                tint = statusTint.copy(alpha = if (checking) 0.16f else 0.22f),
                iconSize = 92.dp,
                strokeWidth = 6.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp)
                    .alpha(if (checking) 0.7f else 1f),
            )
            Column(modifier = Modifier.padding(end = 58.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.heroPillBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(statusTint),
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = pillTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = title,
                    modifier = Modifier.padding(top = 10.dp),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 12.sp,
                    color = if (locked || paused) colors.heroSubtitle else colors.textSecondary,
                    // Root 排查指引较长：给出 3 行避免“怎么做”被截断
                    maxLines = if (ppsState == PpsState.ROOT_UNAVAILABLE) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = hint,
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 11.sp,
                    color = if (locked || paused) colors.heroHint else colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .width(140.dp)
                        .height(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(buttonBg)
                        .border(1.dp, buttonStroke, RoundedCornerShape(13.dp))
                        .clickable(enabled = actionEnabled) {
                            if (known) onTogglePps() else onRefresh()
                        }
                        .alpha(if (actionEnabled) 1f else 0.75f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LineGlyphIcon(
                        glyph = actionGlyph,
                        tint = buttonContent,
                        iconSize = 16.dp,
                        strokeWidth = 1.8.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = actionText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = buttonContent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun errorState(state: PpsState): Boolean =
    state == PpsState.DISABLED ||
        state == PpsState.MODULE_MISSING ||
        state == PpsState.ROOT_UNAVAILABLE

@Composable
private fun PermissionRow(
    glyph: LineGlyph,
    title: String,
    summary: String,
    value: String,
    valueColor: Color,
    valueBg: Color,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalFreePPSColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineGlyphIcon(glyph = glyph, tint = colors.textSecondary)
        Spacer(modifier = Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            Text(
                text = summary,
                modifier = Modifier.padding(top = 3.dp),
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(11.dp))
                .background(valueBg)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = value,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun UsageCard() {
    val colors = LocalFreePPSColors.current
    var expanded by remember { mutableStateOf(false) }
    PlainCard {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineGlyphIcon(glyph = LineGlyph.Tile, tint = colors.textSecondary)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "快捷磁贴与状态通知",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "在控制中心添加磁贴，点按即可切换",
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LineGlyphIcon(
                    glyph = if (expanded) LineGlyph.ChevronUp else LineGlyph.ChevronDown,
                    tint = colors.textTertiary,
                    iconSize = 16.dp,
                    strokeWidth = 1.6.dp,
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
            ) {
                Column {
                    SectionDivider()
                    UsageRow(
                        glyph = LineGlyph.Tile,
                        title = "快捷磁贴",
                        summary = "在控制中心添加 FreePPS 磁贴，点按即可切换",
                    )
                    SectionDivider()
                    UsageRow(
                        glyph = LineGlyph.Toggle,
                        title = "状态通知",
                        summary = "开关状态变化后由磁贴服务更新通知，可在设置中管理",
                    )
                }
            }
        }
    }
}

@Composable
private fun UsageRow(
    glyph: LineGlyph,
    title: String,
    summary: String,
) {
    val colors = LocalFreePPSColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineGlyphIcon(glyph = glyph, tint = colors.textSecondary)
        Spacer(modifier = Modifier.size(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            Text(
                text = summary,
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    val colors = LocalFreePPSColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(colors.divider),
    )
}
