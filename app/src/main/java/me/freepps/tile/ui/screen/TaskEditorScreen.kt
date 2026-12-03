package me.freepps.tile.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.icon.Back
import me.freepps.tile.icon.MiuixIcons
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskAction
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.ui.component.WeekdayChips
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import me.freepps.tile.ui.component.AppDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val triggerTabs = listOf("定时", "连接 WiFi", "断开 WiFi")
private val actionTabs = listOf("锁定 PPS", "暂停 PPS")

private fun timeSlots(): List<String> = buildList {
    for (hour in 0..23) {
        for (minute in listOf(0, 30)) {
            add("%02d:%02d".format(hour, minute))
        }
    }
}

@Composable
fun TaskEditorScreen(
    initial: TaskUiModel?,
    places: List<PlaceUiModel>,
    onSave: (TaskUiModel) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var trigger by remember(initial?.id) { mutableStateOf(initial?.trigger ?: TaskTrigger.TIME) }
    var days by remember(initial?.id) { mutableStateOf(initial?.days ?: (1..7).toSet()) }
    var time by remember(initial?.id) { mutableStateOf(initial?.time?.ifBlank { "22:30" } ?: "22:30") }
    var placeId by remember(initial?.id) { mutableStateOf(initial?.placeId) }
    var action by remember(initial?.id) { mutableStateOf(initial?.action ?: TaskAction.PAUSE) }

    var showTimeDialog by remember { mutableStateOf(false) }
    var showPlaceDialog by remember { mutableStateOf(false) }
    val timeSlotsList = remember { timeSlots() }
    val timeListState = rememberLazyListState(
        initialFirstVisibleItemIndex = timeSlotsList.indexOf(time).coerceAtLeast(0),
    )

    val selectedPlace = places.firstOrNull { it.id == placeId }
    val canSave = name.isNotBlank() && (trigger == TaskTrigger.TIME || placeId != null)

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = if (initial == null) "新建任务" else "编辑任务",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = "返回",
                        )
                    }
                },
            )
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
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = "时间",
                        endActions = {
                            Text(
                                text = time,
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        },
                        onClick = { showTimeDialog = true },
                    )
                }
            }

            SectionLabel(if (trigger == TaskTrigger.TIME) "地点（可选）" else "地点（必填）")
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "地点",
                    endActions = {
                        Text(
                            text = selectedPlace?.let { "${it.name} · ${it.ssid}" } ?: "未选择",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                    onClick = { showPlaceDialog = true },
                )
            }

            SectionLabel("执行动作")
            TabRow(
                tabs = actionTabs,
                selectedTabIndex = action.ordinal,
                onTabSelected = { action = TaskAction.entries[it] },
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "选择「连接 WiFi / 断开 WiFi」时，时间字段自动隐藏，地点为必填；不在该地点时本次任务跳过。",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            Button(
                onClick = {
                    onSave(
                        TaskUiModel(
                            id = initial?.id ?: System.currentTimeMillis(),
                            name = name.trim(),
                            enabled = initial?.enabled ?: true,
                            trigger = trigger,
                            days = days,
                            time = if (trigger == TaskTrigger.TIME) time else "",
                            placeId = placeId,
                            action = action,
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = canSave,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = "保存任务",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    AppDialog(
        show = showTimeDialog,
        title = "选择时间",
        onDismiss = { showTimeDialog = false },
    ) {
        LazyColumn(
            modifier = Modifier.height(300.dp),
            state = timeListState,
        ) {
            items(timeSlotsList) { slot ->
                BasicComponent(
                    title = slot,
                    onClick = {
                        time = slot
                        showTimeDialog = false
                    },
                )
            }
        }
    }

    AppDialog(
        show = showPlaceDialog,
        title = "选择地点",
        summary = "地点通过 WiFi 识别，可在「地点」页管理",
        onDismiss = { showPlaceDialog = false },
    ) {
        Column {
            places.forEach { place ->
                BasicComponent(
                    title = place.name,
                    summary = place.ssid,
                    onClick = {
                        placeId = place.id
                        showPlaceDialog = false
                    },
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}
