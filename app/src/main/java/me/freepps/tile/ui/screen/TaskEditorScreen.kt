package me.freepps.tile.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.ui.component.AppBottomSheet
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.MiuixTimePickerDialog
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.ui.component.SheetHeader
import me.freepps.tile.ui.component.WeekdayChips
import me.freepps.tile.ui.theme.LocalFreePPSColors
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TextField

private val triggerTabs = listOf("定时", "连接 WiFi", "断开 WiFi")
private val actionTabs = listOf("锁定 PPS", "暂停 PPS")

private fun TaskUiModel.schedulingFieldsChanged(other: TaskUiModel): Boolean =
    trigger != other.trigger ||
        days != other.days ||
        time != other.time ||
        placeId != other.placeId ||
        action != other.action

@Composable
fun TaskEditorScreen(
    initial: TaskUiModel?,
    places: List<PlaceUiModel>,
    onSave: (TaskUiModel) -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    BackHandler { onBack() }

    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var trigger by remember(initial?.id) { mutableStateOf(initial?.trigger ?: TaskTrigger.TIME) }
    var days by remember(initial?.id) { mutableStateOf(initial?.days ?: (1..7).toSet()) }
    var time by remember(initial?.id) { mutableStateOf(initial?.time?.ifBlank { "22:30" } ?: "22:30") }
    var placeId by remember(initial?.id) { mutableStateOf(initial?.placeId) }
    var action by remember(initial?.id) { mutableStateOf(initial?.action ?: TaskAction.PAUSE) }

    var showTimeDialog by remember { mutableStateOf(false) }
    var showPlaceDialog by remember { mutableStateOf(false) }
    var placeQuery by remember { mutableStateOf("") }
    val selectedPlace = places.firstOrNull { it.id == placeId }
    val canSave = name.isNotBlank() && (
        trigger == TaskTrigger.TIME ||
            (placeId != null && places.any { it.id == placeId })
        )

    fun saveTask() {
        val saved = TaskUiModel(
            id = initial?.id ?: System.currentTimeMillis(),
            name = name.trim(),
            enabled = initial?.enabled ?: true,
            trigger = trigger,
            days = days,
            time = if (trigger == TaskTrigger.TIME) time else "",
            placeId = placeId,
            action = action,
        )
        // 修改调度关键字段时生成新 ID，避免模块按旧 ID 的当日去重标记跳过新配置。
        val effective = if (initial != null && initial.schedulingFieldsChanged(saved)) {
            saved.copy(id = System.currentTimeMillis())
        } else {
            saved
        }
        onSave(effective)
    }

    Scaffold(
        topBar = {
            PageTopBar(
                title = if (initial == null) "新建任务" else "编辑任务",
                titleSize = 20.sp,
                onBack = onBack,
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.background)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Button(
                    onClick = { saveTask() },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "保存任务",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel("任务名称")
            TextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = "例如：晚上在家关闭",
            )

            SectionLabel("触发方式")
            TabRow(
                tabs = triggerTabs,
                selectedTabIndex = trigger.ordinal,
                onTabSelected = { trigger = TaskTrigger.entries[it] },
            )

            SectionLabel("重复")
            WeekdayChips(
                selected = days,
                onToggle = { day ->
                    days = if (day in days) days - day else days + day
                },
            )

            if (trigger == TaskTrigger.TIME) {
                SectionLabel("时间")
                PlainCard {
                    BasicComponent(
                        title = "时间",
                        endActions = {
                            Text(
                                text = time,
                                fontSize = 13.sp,
                                color = colors.textSecondary,
                            )
                        },
                        onClick = { showTimeDialog = true },
                    )
                }
            }

            SectionLabel(if (trigger == TaskTrigger.TIME) "地点（可选）" else "地点（必填）")
            PlainCard {
                BasicComponent(
                    title = "地点",
                    endActions = {
                        Text(
                            text = selectedPlace?.let { "${it.name} · ${it.ssid}" } ?: "未选择",
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        placeQuery = ""
                        showPlaceDialog = true
                    },
                )
            }

            SectionLabel("执行动作")
            TabRow(
                tabs = actionTabs,
                selectedTabIndex = action.ordinal,
                onTabSelected = { action = TaskAction.entries[it] },
            )

            PlainCard {
                Text(
                    text = "选择「连接 WiFi / 断开 WiFi」时，地点为必填，时间字段自动隐藏；不在该地点时本次任务跳过。",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                )
            }
        }
    }

    if (showTimeDialog) {
        val parts = time.split(":")
        val initialHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 22
        val initialMinute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 30
        MiuixTimePickerDialog(
            initialHour = initialHour,
            initialMinute = initialMinute,
            onDismiss = { showTimeDialog = false },
            onConfirm = { hour, minute ->
                time = "%02d:%02d".format(hour, minute)
                showTimeDialog = false
            },
        )
    }

    AppBottomSheet(
        show = showPlaceDialog,
        onDismiss = { showPlaceDialog = false },
    ) {
        SheetHeader(
            title = "选择地点",
            subtitle = "地点通过 WiFi 识别，可在「地点」页管理",
            onClose = { showPlaceDialog = false },
        )
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            TextField(
                value = placeQuery,
                onValueChange = { placeQuery = it },
                modifier = Modifier.fillMaxWidth(),
                label = "搜索地点或 SSID",
            )
            Spacer(modifier = Modifier.height(8.dp))
            val filtered = places.filter { place ->
                place.name.contains(placeQuery.trim(), ignoreCase = true) ||
                    place.ssid.contains(placeQuery.trim(), ignoreCase = true)
            }
            when {
                places.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "还没有地点",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "请在「地点」页右上角新建后即可选择",
                            modifier = Modifier.padding(top = 4.dp),
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                        )
                    }
                }
                filtered.isEmpty() -> {
                    Text(
                        text = "没有找到匹配的地点",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        fontSize = 13.sp,
                        color = colors.textSecondary,
                    )
                }
                else -> {
                    filtered.forEach { place ->
                        PlacePickerRow(
                            place = place,
                            selected = place.id == placeId,
                            onClick = {
                                placeId = place.id
                                showPlaceDialog = false
                            },
                        )
                    }
                }
            }
            Text(
                text = "没有想要的地点？在「地点」页右上角新建后即可选择",
                modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
                fontSize = 11.sp,
                color = colors.textTertiary,
            )
        }
    }
}

@Composable
private fun PlacePickerRow(
    place: PlaceUiModel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(shape)
            .background(if (selected) colors.infoSoft else colors.card)
            .then(
                if (selected) {
                    Modifier.border(1.dp, colors.primary.copy(alpha = 0.25f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineGlyphIcon(
            glyph = LineGlyph.Wifi,
            tint = if (selected) colors.primary else colors.textTertiary,
            iconSize = 20.dp,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = place.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${place.ssid} · ${place.bssids.size} 个 BSSID · " +
                    if (place.bssidCheck) "SSID + BSSID" else "仅按 SSID",
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    LineGlyphIcon(
                        glyph = LineGlyph.Check,
                        tint = colors.onPrimary,
                        iconSize = 13.dp,
                        strokeWidth = 2.dp,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, colors.textTertiary.copy(alpha = 0.5f), CircleShape),
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    SectionTitle(
        text = text,
        modifier = Modifier.padding(top = 6.dp),
    )
}
