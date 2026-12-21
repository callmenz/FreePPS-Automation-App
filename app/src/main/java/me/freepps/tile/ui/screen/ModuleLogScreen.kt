package me.freepps.tile.ui.screen

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.ui.component.AppBottomSheet
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SheetActions
import me.freepps.tile.ui.component.SheetHeader
import me.freepps.tile.ui.theme.FreePPSSemanticColors
import me.freepps.tile.ui.theme.LocalFreePPSColors
import me.freepps.tile.ui.theme.LogAccent
import me.freepps.tile.ui.theme.accentColor
import me.freepps.tile.util.DayCounts
import me.freepps.tile.util.DayLogs
import me.freepps.tile.util.LogPaths
import me.freepps.tile.util.ModuleConfigExporter
import me.freepps.tile.util.ModuleConfigExporter.ListenerStatus
import me.freepps.tile.util.ModuleLogStore
import me.freepps.tile.util.RootStatus
import me.freepps.tile.util.RootUtils
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class LogTab { TASKS, EVENTS }

@Composable
fun ModuleLogScreen(
    resumeKey: Int,
    onBack: () -> Unit,
    placeNames: Map<String, String> = emptyMap(),
) {
    val context = LocalContext.current
    val colors = LocalFreePPSColors.current
    val store = remember { ModuleLogStore() }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(LogTab.TASKS) }
    var selectedEpoch by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var todayEpoch by rememberSaveable { mutableStateOf(selectedEpoch) }
    var logsByDay by remember { mutableStateOf<Map<LocalDate, DayLogs>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var readFailed by remember { mutableStateOf(false) }
    var manageMode by rememberSaveable { mutableStateOf(false) }
    var selectedEpochs by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var stateText by remember { mutableStateOf("") }
    var stateReadFailed by remember { mutableStateOf(false) }
    var listener by remember { mutableStateOf<ListenerStatus?>(null) }
    var rootStatus by remember { mutableStateOf<RootStatus?>(null) }

    val today = LocalDate.ofEpochDay(todayEpoch)
    val cutoff = LogPaths.cutoff(today)
    val window = remember(today) { LogPaths.window(today) }
    // 跨零点或保留窗口移动后，选择日期自动回到有效范围
    val selectedDate = LocalDate.ofEpochDay(selectedEpoch).coerceIn(cutoff, today)
    val dayLogs = logsByDay[selectedDate]
    val counts = dayLogs?.counts ?: DayCounts.EMPTY
    val selectedDates = remember(selectedEpochs) {
        selectedEpochs.map(LocalDate::ofEpochDay).sorted()
    }
    val selectedTotal = remember(selectedDates, logsByDay) {
        selectedDates.sumOf { logsByDay[it]?.counts?.total ?: 0 }
    }
    val canExportSelected = selectedDates.isNotEmpty() && selectedTotal > 0 && !busy

    // 管理态下系统返回键先退出管理，而不是关闭整个日志页。
    BackHandler(enabled = manageMode) {
        manageMode = false
        selectedEpochs = emptySet()
    }

    LaunchedEffect(resumeKey, refreshKey) {
        loading = true
        val now = LocalDate.now()
        val newCutoff = LogPaths.cutoff(now)
        val result = withContext(Dispatchers.IO) { store.load(now) }
        todayEpoch = now.toEpochDay()
        if (selectedEpoch !in newCutoff.toEpochDay()..now.toEpochDay()) {
            selectedEpoch = now.toEpochDay()
        }
        selectedEpochs = selectedEpochs.filter {
            it in newCutoff.toEpochDay()..now.toEpochDay()
        }.toSet()
        result.onSuccess {
            logsByDay = it
            readFailed = false
        }.onFailure {
            readFailed = true
        }
        val runtime = withContext(Dispatchers.IO) { ModuleConfigExporter.readRuntimeState() }
        stateText = runtime.getOrDefault("")
        stateReadFailed = runtime.isFailure
        listener = withContext(Dispatchers.IO) { ModuleConfigExporter.readListenerStatus() }.getOrNull()
        // 监听读不到且原因是 Root 时，再取一次具体原因（未安装 su / 拒绝 / 等待超时），给出对应处理建议
        rootStatus = if (listener == ListenerStatus.ROOT_UNAVAILABLE) {
            withContext(Dispatchers.IO) { RootUtils.rootStatus() }
        } else {
            null
        }
        loading = false
    }

    // 兜底清理：模块未更新时也保证第 8 天的按天文件不再保留；回到前台时同样复查。
    LaunchedEffect(resumeKey, refreshKey) {
        withContext(Dispatchers.IO) {
            store.prune(LogPaths.cutoff(LocalDate.now()))
        }
    }

    val isTaskTab = tab == LogTab.TASKS
    val rows = remember(dayLogs, tab) {
        if (tab == LogTab.TASKS) {
            buildLogRows(dayLogs?.taskLines.orEmpty().map { it.raw }, isTask = true)
        } else {
            emptyList()
        }
    }
    // WiFi 事件按「连接 → 漫游 → 断开」聚合为会话卡片，展开后显示逐条事件。
    val sessions = remember(dayLogs, tab, placeNames) {
        if (tab == LogTab.EVENTS) {
            buildWifiSessions(dayLogs?.wifiLines.orEmpty().map { it.raw }, placeNames)
        } else {
            emptyList()
        }
    }
    // 一次只展开一张会话卡片，展开新卡片时旧卡片自动收起
    var expandedSession by remember(selectedDate, tab) { mutableStateOf<Int?>(null) }

    // ---- 文本预测量（沿用：后台线程排版，卡片渲染只做 Canvas.drawText）----
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val timeColor = colors.textSecondary
    val titleColor = colors.textPrimary
    val listWidthPx = with(density) { (screenWidthDp.dp - 32.dp).toPx().toInt() }
    var measured by remember { mutableStateOf<List<MeasuredLog>>(emptyList()) }
    LaunchedEffect(rows, timeColor, titleColor, listWidthPx, density.fontScale) {
        measured = emptyList()
        if (rows.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.Default) {
            measureChunked(
                views = rows,
                measurer = measurer,
                listWidthPx = listWidthPx,
                density = density,
                timeColor = timeColor,
                titleColor = titleColor,
                accentColor = { colors.accentColor(it) },
            ) {
                measured = it
            }
        }
    }

    fun exportDates(dates: List<LocalDate>) {
        if (busy) return
        val ordered = dates.distinct().sorted()
        val total = ordered.sumOf { logsByDay[it]?.counts?.total ?: 0 }
        if (ordered.isEmpty() || total == 0) return
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = store.buildExport(ordered, logsByDay)
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    cleanupOldExports(dir)
                    val file = File(dir, LogPaths.exportFileName(ordered))
                    file.writeText(text)
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        // ClipData 让接收方在部分 OEM 分享面板中也能拿到读取授权
                        clipData = ClipData.newRawUri("FreePPS 日志", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }
            busy = false
            result.onSuccess { send ->
                val chooser = Intent.createChooser(send, "导出日志").apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    context.startActivity(chooser)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "没有可用的分享应用", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { error ->
                Toast.makeText(
                    context,
                    "导出失败：${error.message ?: "未知错误"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun deleteSelected() {
        if (busy) return
        val dates = selectedDates
        if (dates.isEmpty()) return
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { store.deleteDays(dates, today) }
            busy = false
            confirmDelete = false
            result.onSuccess {
                Toast.makeText(
                    context,
                    "已删除 ${dates.size} 天的日志",
                    Toast.LENGTH_SHORT,
                ).show()
                manageMode = false
                selectedEpochs = emptySet()
                refreshKey++
            }.onFailure { error ->
                Toast.makeText(
                    context,
                    "删除失败：${error.message ?: "未知错误"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    Scaffold(
        topBar = {
            if (manageMode) {
                ManageTopBar(
                    selectedDays = selectedDates.size,
                    onCancel = {
                        manageMode = false
                        selectedEpochs = emptySet()
                    },
                    onSelectAll = {
                        selectedEpochs = window.mapTo(mutableSetOf()) { it.toEpochDay() }
                    },
                )
            } else {
                PageTopBar(
                    title = "自动任务日志",
                    titleSize = 20.sp,
                    onBack = onBack,
                    actions = {
                        val exportEnabled = counts.total > 0 && !loading && !busy
                        IconButton(
                            onClick = { exportDates(listOf(selectedDate)) },
                            enabled = exportEnabled,
                        ) {
                            LineGlyphIcon(
                                glyph = LineGlyph.Export,
                                tint = if (exportEnabled) colors.primary else colors.textTertiary.copy(alpha = 0.4f),
                                modifier = Modifier.semantics { contentDescription = "导出当天" },
                                strokeWidth = 1.8.dp,
                            )
                        }
                        IconButton(
                            onClick = { refreshKey++ },
                            enabled = !loading && !busy,
                        ) {
                            LineGlyphIcon(
                                glyph = LineGlyph.Refresh,
                                tint = if (!loading && !busy) colors.primary else colors.textTertiary.copy(alpha = 0.4f),
                                modifier = Modifier.semantics { contentDescription = "刷新日志" },
                                strokeWidth = 2.dp,
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (manageMode) {
                ManageContent(
                    window = window,
                    today = today,
                    logsByDay = logsByDay,
                    selectedEpochs = selectedEpochs,
                    selectedDates = selectedDates,
                    selectedTotal = selectedTotal,
                    busy = busy,
                    onToggleDate = { date ->
                        val epoch = date.toEpochDay()
                        selectedEpochs = if (epoch in selectedEpochs) {
                            selectedEpochs - epoch
                        } else {
                            selectedEpochs + epoch
                        }
                    },
                    onExport = { exportDates(selectedDates) },
                    onDelete = { if (canExportSelected) confirmDelete = true },
                )
            } else {
                ListenerStatusCard(listener, loading, stateText, stateReadFailed, rootStatus)
                LogTabSelector(tab = tab, counts = counts, onSelect = { tab = it })
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Text(
                    text = "最近 7 天",
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "管理",
                    modifier = Modifier
                        .clickable {
                            manageMode = true
                            // 使用已校正到窗口内的日期，避免跨零点后带出窗口边界
                            selectedEpochs = setOf(selectedDate.toEpochDay())
                        }
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    fontSize = 12.5.sp,
                    color = colors.primary,
                )
            }
            DateStrip(
                window = window,
                today = today,
                selectedDate = selectedDate,
                logsByDay = logsByDay,
                onSelect = { selectedEpoch = it.toEpochDay() },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${selectedDate.monthValue} 月 ${selectedDate.dayOfMonth} 日 " +
                        "${weekdayLabel(selectedDate)} · 共 ${counts.total} 条",
                    fontSize = 12.sp,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (!isTaskTab && sessions.isNotEmpty()) {
                    Text(
                        text = "${sessions.size} 项会话",
                        fontSize = 11.5.sp,
                        color = colors.textTertiary,
                    )
                }
            }
            if (readFailed && logsByDay.isNotEmpty()) {
                Text(
                    text = "刷新失败，当前显示上次读取的记录",
                    fontSize = 12.sp,
                    color = colors.danger,
                )
            }
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when {
                    loading -> CenterHint("读取中…")
                    isTaskTab && rows.isEmpty() -> EmptyDayState(
                        date = selectedDate,
                        tab = tab,
                        readFailed = readFailed,
                    )
                    !isTaskTab && sessions.isEmpty() -> EmptyDayState(
                        date = selectedDate,
                        tab = tab,
                        readFailed = readFailed,
                    )
                    isTaskTab && measured.isEmpty() -> CenterHint("读取中…")
                    isTaskTab -> {
                        val listState = rememberLazyListState()
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(measured, contentType = { _, _ -> "log" }) { _, m ->
                                LogCard(m = m)
                            }
                        }
                    }
                    else -> {
                        val listState = rememberLazyListState()
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(sessions, key = { i, _ -> i }) { i, s ->
                                WifiSessionCard(
                                    session = s,
                                    isToday = selectedDate == LocalDate.now(),
                                    expanded = expandedSession == i,
                                    onToggle = {
                                        expandedSession = if (expandedSession == i) null else i
                                    },
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (confirmDelete) {
        DeleteConfirmDialog(
            dates = selectedDates,
            logsByDay = logsByDay,
            today = today,
            busy = busy,
            onDismiss = { if (!busy) confirmDelete = false },
            onConfirm = { deleteSelected() },
        )
    }
}

/** 清理一天前的导出缓存；保留新文件，避免与刚发起的分享竞争。 */
private fun cleanupOldExports(dir: File) {
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    dir.listFiles()?.forEach { file ->
        if (file.isFile && file.lastModified() < cutoff) {
            file.delete()
        }
    }
}

@Composable
private fun CenterHint(text: String) {
    val colors = LocalFreePPSColors.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            modifier = Modifier.padding(24.dp),
            fontSize = 12.sp,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun EmptyDayState(date: LocalDate, tab: LogTab, readFailed: Boolean) {
    val colors = LocalFreePPSColors.current
    val title = when {
        readFailed -> "无法读取日志，请确认已授予 Root 权限后刷新"
        tab == LogTab.TASKS -> "${date.monthValue} 月 ${date.dayOfMonth} 日没有执行记录"
        else -> "${date.monthValue} 月 ${date.dayOfMonth} 日没有 WiFi 事件"
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LineGlyphIcon(
                glyph = LineGlyph.Info,
                tint = colors.textTertiary,
                iconSize = 28.dp,
                strokeWidth = 1.6.dp,
            )
            Text(
                text = title,
                modifier = Modifier.padding(top = 8.dp, start = 24.dp, end = 24.dp),
                fontSize = 12.sp,
                color = colors.textSecondary,
            )
            if (!readFailed) {
                Text(
                    text = "切换日期或标签查看其他记录",
                    modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                )
            }
        }
    }
}

@Composable
private fun DateStrip(
    window: List<LocalDate>,
    today: LocalDate,
    selectedDate: LocalDate,
    logsByDay: Map<LocalDate, DayLogs>,
    onSelect: (LocalDate) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        window.forEach { date ->
            DateChip(
                date = date,
                isToday = date == today,
                selected = date == selectedDate,
                counts = logsByDay[date]?.counts ?: DayCounts.EMPTY,
                onClick = { onSelect(date) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DateChip(
    date: LocalDate,
    isToday: Boolean,
    selected: Boolean,
    counts: DayCounts,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFreePPSColors.current
    val hasData = counts.total > 0
    val background = when {
        selected -> colors.primary
        isToday -> colors.primary.copy(alpha = 0.12f)
        !hasData -> colors.neutralContainer
        else -> colors.card
    }
    val contentColor = when {
        selected -> colors.onPrimary
        isToday -> colors.primary
        !hasData -> colors.textTertiary.copy(alpha = 0.7f)
        else -> colors.textPrimary
    }
    val borderColor = when {
        selected -> colors.primary
        isToday -> colors.primary
        hasData -> colors.cardStroke
        else -> null
    }
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (isToday) "今天" else weekdayShort(date),
            fontSize = 10.sp,
            color = contentColor.copy(alpha = if (isToday) 0.9f else 0.85f),
        )
        Text(
            text = date.dayOfMonth.toString(),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = contentColor,
        )
        Text(
            text = if (hasData) "${counts.total} 条" else "0",
            fontSize = 10.sp,
            color = contentColor.copy(alpha = 0.85f),
        )
    }
}

@Composable
private fun ColumnScope.ManageContent(
    window: List<LocalDate>,
    today: LocalDate,
    logsByDay: Map<LocalDate, DayLogs>,
    selectedEpochs: Set<Long>,
    selectedDates: List<LocalDate>,
    selectedTotal: Int,
    busy: Boolean,
    onToggleDate: (LocalDate) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    Text(
        text = "勾选要导出或删除的日期，操作按整天生效",
        fontSize = 12.sp,
        color = colors.textSecondary,
    )
    LazyColumn(
        modifier = Modifier.fillMaxWidth().weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(window.asReversed(), key = { it.toEpochDay() }) { date ->
            ManageDayRow(
                date = date,
                isToday = date == today,
                counts = logsByDay[date]?.counts ?: DayCounts.EMPTY,
                checked = date.toEpochDay() in selectedEpochs,
                onClick = { onToggleDate(date) },
            )
        }
        item {
            Text(
                text = "固定保留最近 7 天 · 导出保存为 TXT，删除按整天生效",
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 11.sp,
                color = colors.textTertiary,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (busy) {
                "处理中…"
            } else {
                "已选 ${selectedDates.size} 天 · 共 $selectedTotal 条记录"
            },
            fontSize = 12.sp,
            color = colors.textSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val enabled = selectedDates.isNotEmpty() && selectedTotal > 0 && !busy
            Button(
                onClick = onExport,
                modifier = Modifier.weight(1f),
                enabled = enabled,
            ) {
                Text("导出 $selectedTotal 条", fontSize = 13.sp)
            }
            Button(
                onClick = onDelete,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(colors.danger, Color.White),
            ) {
                Text("删除 $selectedTotal 条", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ManageDayRow(
    date: LocalDate,
    isToday: Boolean,
    counts: DayCounts,
    checked: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val hasData = counts.total > 0
    PlainCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.primary else colors.card)
                    .border(
                        width = 1.dp,
                        color = if (checked) {
                            colors.primary
                        } else {
                            colors.textTertiary.copy(alpha = 0.5f)
                        },
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    LineGlyphIcon(
                        glyph = LineGlyph.Check,
                        tint = colors.onPrimary,
                        iconSize = 12.dp,
                        strokeWidth = 1.8.dp,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${date.monthValue} 月 ${date.dayOfMonth} 日 ${weekdayLabel(date)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                    )
                    if (isToday) {
                        Text(
                            text = "今天",
                            modifier = Modifier.padding(start = 6.dp),
                            fontSize = 10.sp,
                            color = colors.primary,
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = if (hasData) "${counts.total} 条" else "无记录",
                        fontSize = 11.sp,
                        fontWeight = if (hasData) FontWeight.Bold else FontWeight.Normal,
                        color = if (hasData) colors.textPrimary else colors.textTertiary,
                    )
                }
                Text(
                    text = "执行 ${counts.taskCount} · WiFi ${counts.wifiCount}",
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun DeleteConfirmDialog(
    dates: List<LocalDate>,
    logsByDay: Map<LocalDate, DayLogs>,
    today: LocalDate,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val total = dates.sumOf { logsByDay[it]?.counts?.total ?: 0 }
    AppBottomSheet(
        show = true,
        onDismiss = { if (!busy) onDismiss() },
    ) {
        SheetHeader(
            title = "删除 ${dates.size} 天的日志？",
            subtitle = "删除后无法恢复",
            onClose = { if (!busy) onDismiss() },
        )
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            dates.asReversed().forEach { date ->
                val counts = logsByDay[date]?.counts ?: DayCounts.EMPTY
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${date.monthValue} 月 ${date.dayOfMonth} 日 ${weekdayLabel(date)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "执行 ${counts.taskCount} · WiFi ${counts.wifiCount}",
                            modifier = Modifier.padding(top = 2.dp),
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                        )
                    }
                    Text(
                        text = "${counts.total} 条",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(0.5.dp)
                    .background(colors.divider),
            )
            Text(
                text = "合计 $total 条记录将被永久删除",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = colors.danger,
            )
            if (today in dates) {
                Text(
                    text = "其中 ${today.monthValue} 月 ${today.dayOfMonth} 日是今天：删除后，" +
                        "新产生的执行与 WiFi 事件仍会继续记录。",
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                )
            }
        }
        SheetActions(
            primaryText = if (busy) "删除中…" else "删除",
            onPrimary = onConfirm,
            onCancel = { if (!busy) onDismiss() },
            primaryEnabled = !busy,
            destructive = true,
        )
    }
}

@Composable
private fun ManageTopBar(
    selectedDays: Int,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().height(64.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "取消",
            modifier = Modifier
                .clickable(onClick = onCancel)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            fontSize = 14.sp,
            color = colors.primary,
        )
        Text(
            text = "已选 $selectedDays 天",
            modifier = Modifier.weight(1f),
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "全选",
            modifier = Modifier
                .clickable(onClick = onSelectAll)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            fontSize = 14.sp,
            color = colors.primary,
        )
    }
}

@Composable
private fun ListenerStatusCard(
    listener: ListenerStatus?,
    loading: Boolean,
    stateText: String,
    stateReadFailed: Boolean,
    rootStatus: RootStatus?,
) {
    val colors = LocalFreePPSColors.current
    val color = when (listener) {
        ListenerStatus.RUNNING -> colors.success
        ListenerStatus.DISABLED, ListenerStatus.STOPPED -> colors.warning
        ListenerStatus.MODULE_MISSING, ListenerStatus.ROOT_UNAVAILABLE -> colors.danger
        null -> colors.textTertiary
    }
    val text = when (listener) {
        ListenerStatus.RUNNING -> "事件监听运行中"
        ListenerStatus.DISABLED -> "模块已禁用或待移除"
        ListenerStatus.STOPPED -> "事件监听已停止"
        ListenerStatus.MODULE_MISSING -> "未安装 FreePPS 模块"
        ListenerStatus.ROOT_UNAVAILABLE -> rootStatus?.title ?: "未获取 Root 权限"
        null -> if (loading) "检测中…" else "无法读取监听状态"
    }
    val stateMap = remember(stateText) {
        stateText.lineSequence()
            .map { it.split("=", limit = 2) }
            .filter { it.size == 2 }
            .associate { it[0] to it[1] }
    }
    val ssid = stateMap["current_ssid"]?.takeIf { it.isNotBlank() }
    val bssid = stateMap["current_bssid"]?.takeIf { it.isNotBlank() }
    val lastEvent = stateMap["last_event_time"]?.takeIf { it.isNotBlank() }
    val detail = buildString {
        if (ssid != null) {
            append(if (listener == ListenerStatus.RUNNING) "当前 WiFi：" else "上次 WiFi：")
            append(ssid)
        }
        if (bssid != null) {
            if (isNotEmpty()) append(" · ")
            append("BSSID ").append(bssid)
        }
    }
    PlainCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = text,
                    modifier = Modifier.weight(1f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lastEvent != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "最近事件 $lastEvent",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
            if (listener == ListenerStatus.ROOT_UNAVAILABLE) {
                Text(
                    text = rootStatus?.guidance
                        ?: "请检查 KernelSU / Magisk / APatch 中 FreePPS 的授权后刷新",
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                )
            } else if (stateReadFailed && listener == ListenerStatus.RUNNING) {
                Text("无法读取最近的 WiFi 状态", fontSize = 11.5.sp, color = colors.danger)
            } else if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LogTabSelector(tab: LogTab, counts: DayCounts, onSelect: (LogTab) -> Unit) {
    val colors = LocalFreePPSColors.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(colors.track).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(
            LogTab.TASKS to "执行历史 ${counts.taskCount}",
            LogTab.EVENTS to "WiFi 事件 ${counts.wifiCount}",
        ).forEach { (item, label) ->
            val selected = tab == item
            val interactionSource = remember(item) { MutableInteractionSource() }
            Box(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (selected) colors.selectedTab else colors.track)
                    .clickable(interactionSource = interactionSource, indication = null) { onSelect(item) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.textPrimary else colors.textSecondary,
                )
            }
        }
    }
}

internal data class LogEntries(val rows: List<LogView> = emptyList(), val readFailed: Boolean = false) {
    fun refreshed(result: Result<List<LogView>>): LogEntries = result.fold(
        onSuccess = { LogEntries(it) },
        onFailure = { copy(readFailed = true) },
    )
}

internal data class LogView(
    val raw: String,
    val time: String,
    val badge: String,
    val title: String,
    val detail: String,
    val accent: LogAccent,
)

/** 预测量完成的日志卡片：全部文字已排版，渲染只做 drawText。 */
private data class MeasuredLog(
    val raw: String,
    val accent: Color,
    val time: TextLayoutResult,
    val badge: TextLayoutResult,
    val title: TextLayoutResult,
    val detail: TextLayoutResult?,
    val headerHeightPx: Float,
    val heightPx: Float,
)

/** 执行历史逐条展示；输入按文件顺序（最旧在前）。 */
internal fun buildLogRows(lines: List<String>, isTask: Boolean): List<LogView> =
    lines.asReversed().map { buildLogView(it, isTask) }

internal fun parseLogLines(text: String, isTask: Boolean): List<LogView> =
    buildLogRows(text.lines().filter { it.isNotBlank() }, isTask)

/** WiFi 日志的字段。 */
internal data class WifiRow(
    val raw: String,
    val time: String,
    val event: String,
    val ssid: String,
    val bssid: String,
    val place: String,
    val actions: String,
)

private fun parseWifiRow(line: String): WifiRow? {
    val f = line.split('|')
    if (f.size != 6) return null
    return WifiRow(
        raw = line,
        time = LogPaths.formatClock(line) ?: f[0],
        event = f[1],
        ssid = ModuleConfigExporter.decodeField(f[2]),
        bssid = f[3],
        place = f[4],
        actions = ModuleConfigExporter.decodeField(f[5]),
    )
}

/**
 * 一次连接会话：CONNECT → 若干 ROAM → DISCONNECT（可能未断开或缺少 CONNECT）。
 * [events] 按时间升序保存原始事件，[orphan] 表示没有配对连接的单独断开。
 */
internal data class WifiSession(
    val ssid: String,
    val place: String,
    val placeLabel: String,
    val events: List<WifiRow>,
    val closed: Boolean,
    val startedWithConnect: Boolean,
    val orphan: Boolean,
)

/**
 * 按会话聚合 WiFi 事件。输入按文件顺序（最旧在前），返回最新会话在前。
 * - CONNECT 开始新会话（若上一个会话未断开，则隐式结束它）
 * - ROAM 追加到当前会话；没有当前会话时开启一个「隐式会话」
 * - DISCONNECT 结束当前会话；没有当前会话时单独成卡（未配对断开）
 * - 无法解析的行忽略
 */
internal fun buildWifiSessions(
    lines: List<String>,
    placeNames: Map<String, String> = emptyMap(),
): List<WifiSession> {
    val sessions = ArrayList<WifiSession>()
    var current: MutableList<WifiRow>? = null
    var startedWithConnect = false

    fun emit(events: List<WifiRow>, closed: Boolean, withConnect: Boolean) {
        val first = events.first()
        sessions += WifiSession(
            ssid = first.ssid,
            place = first.place,
            placeLabel = placeNames[first.place].orEmpty(),
            events = events,
            closed = closed,
            startedWithConnect = withConnect,
            orphan = !withConnect && closed && events.size == 1 && first.event != "ROAM",
        )
    }

    fun flush(closed: Boolean) {
        val events = current ?: return
        current = null
        emit(events.toList(), closed, startedWithConnect)
    }

    for (line in lines) {
        val row = parseWifiRow(line) ?: continue
        when (row.event) {
            "CONNECT" -> {
                flush(closed = false)
                current = mutableListOf(row)
                startedWithConnect = true
            }
            "ROAM" -> {
                val open = current
                if (open == null) {
                    current = mutableListOf(row)
                    startedWithConnect = false
                } else {
                    open.add(row)
                }
            }
            "DISCONNECT" -> {
                val open = current
                if (open == null) {
                    emit(listOf(row), closed = true, withConnect = false)
                } else {
                    open.add(row)
                    flush(closed = true)
                }
            }
            else -> {
                // 未知事件：结束当前会话，单独成卡，避免被静默吞掉
                flush(closed = false)
                emit(listOf(row), closed = true, withConnect = false)
            }
        }
    }
    flush(closed = false)
    return sessions.asReversed()
}

/** 会话卡片第二行的时间描述。 */
internal fun sessionTimeLine(session: WifiSession, isToday: Boolean): String {
    val first = session.events.first()
    val last = session.events.last()
    if (session.orphan) return "${first.time} ${wifiEventLabel(first.event)}"
    val startVerb = if (session.startedWithConnect) "连接" else "漫游"
    return when {
        session.closed && session.events.size > 1 -> "${first.time} $startVerb → ${last.time} 断开"
        session.closed -> "${first.time} $startVerb → 断开"
        else -> "${first.time} $startVerb → ${if (isToday) "进行中" else "未断开"}"
    }
}

/** 会话卡片第三行：时长 · 漫游次数 · 动作汇总。 */
internal fun sessionSummary(session: WifiSession): String {
    if (session.orphan) {
        return if (session.placeLabel.isNotBlank()) "地点 ${session.placeLabel}" else "未配对断开"
    }
    val parts = ArrayList<String>()
    val minutes = sessionDurationMinutes(session)
    if (minutes != null && (session.events.size > 1 || session.closed)) {
        parts += formatDuration(minutes)
    }
    parts += "漫游 ${session.events.count { it.event == "ROAM" }} 次"
    parts += actionSummary(session.events)
    return parts.joinToString(" · ")
}

internal fun sessionDurationMinutes(session: WifiSession): Int? {
    val first = clockSeconds(session.events.first().time) ?: return null
    val last = clockSeconds(session.events.last().time) ?: return null
    return ((last - first).coerceAtLeast(0)) / 60
}

private fun clockSeconds(clock: String): Int? {
    val p = clock.split(':')
    if (p.size != 3) return null
    val h = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull() ?: return null
    val s = p[2].toIntOrNull() ?: return null
    return h * 3600 + m * 60 + s
}

internal fun formatDuration(minutes: Int): String = when {
    minutes < 1 -> "不到 1 分钟"
    minutes < 60 -> "$minutes 分钟"
    minutes % 60 == 0 -> "${minutes / 60} 小时"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分"
}

/** 汇总会话内所有事件的动作（模块格式：逗号分隔的 LOCK:任务名 / PAUSE:任务名）。 */
internal fun actionSummary(events: List<WifiRow>): String {
    val counts = LinkedHashMap<String, Int>()
    events.forEach { ev ->
        ev.actions.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            val label = when {
                token.startsWith("LOCK:") -> "锁定 PPS"
                token.startsWith("PAUSE:") -> "暂停 PPS"
                else -> token
            }
            counts[label] = (counts[label] ?: 0) + 1
        }
    }
    if (counts.isEmpty()) return "无动作"
    return counts.entries.joinToString(" · ") { "${it.key} ${it.value} 次" }
}

/** BSSID 只显示末两段，例如 68:dd:b7:d5:72:27 → …72:27。 */
internal fun shortBssid(bssid: String): String {
    val parts = bssid.split(':').filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> ""
        parts.size <= 2 -> bssid
        else -> "…" + parts.takeLast(2).joinToString(":")
    }
}

/** 分块排版：每 8 条让出调度、每 64 条回调一批成品，保证入场即可见且 UI 不饿死。 */
private suspend fun measureChunked(
    views: List<LogView>,
    measurer: TextMeasurer,
    listWidthPx: Int,
    density: Density,
    timeColor: Color,
    titleColor: Color,
    accentColor: (LogAccent) -> Color,
    onProgress: (List<MeasuredLog>) -> Unit,
): List<MeasuredLog> = buildList {
    views.forEachIndexed { i, v ->
        if (i > 0 && i % 8 == 0) kotlinx.coroutines.yield()
        add(measureLog(v, measurer, listWidthPx, density, timeColor, titleColor, accentColor))
        if (size % 64 == 0) onProgress(toList())
    }
    onProgress(toList())
}

/** 后台线程排版：与原 Row/Column 布局像素等价（8dp 间距、垂直居中、8/12dp 内边距）。 */
private fun measureLog(
    v: LogView,
    measurer: TextMeasurer,
    listWidthPx: Int,
    density: Density,
    timeColor: Color,
    titleColor: Color,
    accentColor: (LogAccent) -> Color,
): MeasuredLog {
    val padStart = with(density) { 18.dp.toPx() }
    val padEnd = with(density) { 12.dp.toPx() }
    val padV = with(density) { 8.dp.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    val detailGap = with(density) { 2.dp.toPx() }
    val accent = accentColor(v.accent)
    val contentW = (listWidthPx - padStart - padEnd).toInt().coerceAtLeast(1)
    val timeL = measurer.measure(
        text = AnnotatedString(v.time),
        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = timeColor),
        constraints = Constraints(maxWidth = contentW),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
    )
    val badgeL = measurer.measure(
        text = AnnotatedString(v.badge),
        style = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent),
        constraints = Constraints(maxWidth = contentW),
        maxLines = 1,
        softWrap = false,
    )
    val titleMaxW = (contentW - timeL.size.width - badgeL.size.width - 2 * gap).toInt().coerceAtLeast(1)
    val titleL = measurer.measure(
        text = AnnotatedString(v.title),
        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = titleColor),
        constraints = Constraints(maxWidth = titleMaxW),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
    )
    val headerH = maxOf(timeL.size.height, badgeL.size.height, titleL.size.height).toFloat()
    val detailL = if (v.detail.isNotBlank()) {
        measurer.measure(
            text = AnnotatedString(v.detail),
            style = TextStyle(fontSize = 11.5.sp, color = timeColor),
            constraints = Constraints(maxWidth = contentW),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    } else null
    val heightPx = padV * 2 + headerH + if (detailL != null) detailGap + detailL.size.height else 0f
    return MeasuredLog(v.raw, accent, timeL, badgeL, titleL, detailL, headerH, heightPx)
}

internal fun buildLogView(line: String, isTask: Boolean): LogView {
    val f = line.split('|')
    if (f.size != 6) return LogView(line, "", "原文", "未识别的日志格式", line, LogAccent.NEUTRAL)
    if (isTask) {
        val name = ModuleConfigExporter.decodeField(f[1]).ifBlank { "任务" }
        val trigger = when (f[2]) {
            "TIME" -> "定时"
            "WIFI_CONNECT" -> "连接 WiFi"
            "WIFI_DISCONNECT" -> "断开 WiFi"
            else -> f[2]
        }
        val result = f[3]
        val action = actionLabel(f[4])
        val detail = ModuleConfigExporter.decodeField(f[5])
        val executed = result == "EXECUTED"
        val badge = when (result) {
            "EXECUTED" -> "已执行"
            "SKIPPED" -> "已跳过"
            else -> result.ifBlank { "未知结果" }
        }
        val reason = when {
            result == "SKIPPED" -> skipReason(detail)
            f[2] == "TIME" && detail == "scheduled" -> ""
            else -> detail
        }
        return LogView(
            raw = line,
            time = LogPaths.formatClock(line) ?: f[0],
            badge = badge,
            title = name,
            detail = listOf(trigger, action, reason).filter { it.isNotEmpty() }.joinToString(" · "),
            accent = if (executed) LogAccent.SUCCESS else LogAccent.NEUTRAL,
        )
    }
    val time = LogPaths.formatClock(line) ?: f[0]
    val event = f[1]
    val ssid = ModuleConfigExporter.decodeField(f[2])
    val bssid = f[3]
    val place = f[4]
    val actions = ModuleConfigExporter.decodeField(f[5])
    val badge = when (event) {
        "CONNECT" -> "连接"
        "DISCONNECT" -> "断开"
        "ROAM" -> "漫游"
        else -> event
    }
    val accent = when (event) {
        "CONNECT" -> LogAccent.SUCCESS
        "ROAM" -> LogAccent.INFO
        "DISCONNECT" -> LogAccent.NEUTRAL
        else -> LogAccent.NEUTRAL
    }
    val title = ssid.ifBlank { "WiFi 事件" }
    val detail = buildString {
        if (bssid.isNotBlank()) append("BSSID $bssid")
        if (place.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append("地点 $place")
        }
        if (actions.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append("动作 $actions")
        }
    }
    return LogView(line, time, badge, title, detail.ifBlank { event }, accent)
}

private fun actionLabel(action: String): String = when (action) {
    "LOCK" -> "锁定 PPS"
    "PAUSE" -> "暂停 PPS"
    else -> action
}

private fun skipReason(detail: String): String = when (detail) {
    "already" -> "状态已相同"
    "travel_mode" -> "出差模式"
    "manual_protect" -> "手动保护期内"
    "module_disabled" -> "模块已禁用"
    "state_unknown" -> "状态未知"
    "write_failed" -> "写入失败"
    "lock_timeout" -> "锁超时"
    "lock_unavailable" -> "配置锁不可用"
    "read_failed" -> "读取配置失败"
    "invalid_action" -> "动作无效"
    else -> detail
}

private fun weekdayLabel(date: LocalDate): String = when (date.dayOfWeek.value) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}

private fun weekdayShort(date: LocalDate): String = when (date.dayOfWeek.value) {
    1 -> "一"
    2 -> "二"
    3 -> "三"
    4 -> "四"
    5 -> "五"
    6 -> "六"
    else -> "日"
}

private fun rangeLabel(window: List<LocalDate>): String {
    val start = window.first()
    val end = window.last()
    return when {
        start.year != end.year -> "${start.year} 年 ${start.monthValue} 月 ${start.dayOfMonth} 日 – " +
            "${end.year} 年 ${end.monthValue} 月 ${end.dayOfMonth} 日"
        start.monthValue != end.monthValue -> "${start.monthValue} 月 ${start.dayOfMonth} 日 – " +
            "${end.monthValue} 月 ${end.dayOfMonth} 日"
        else -> "${start.monthValue} 月 ${start.dayOfMonth} 日 – ${end.dayOfMonth} 日"
    }
}

@Composable
private fun WifiSessionCard(
    session: WifiSession,
    isToday: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val hasActions = session.events.any { it.actions.isNotBlank() }
    val accent = when {
        session.orphan -> colors.neutral
        hasActions -> colors.info
        else -> colors.success
    }
    val expandable = !session.orphan
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.cardStroke, shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (expandable) onToggle() },
                onLongClick = {
                    clipboard.setText(AnnotatedString(session.events.joinToString("\n") { it.raw }))
                    val text = if (session.events.size > 1) "已复制整组日志" else "已复制该条日志"
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                },
            )
            .animateContentSize(tween(180)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(start = 4.dp, top = 12.dp, bottom = 12.dp),
        ) {
            // 柱形状态条：左侧内缩 4dp、宽 4dp、上下 12dp、圆角 2dp
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, end = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (session.orphan && session.events.first().event == "DISCONNECT") {
                                "WiFi 已断开"
                            } else {
                                session.ssid.ifBlank { "WiFi 事件" }
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (session.placeLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.infoSoft)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = session.placeLabel,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onInfoSoft,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (expandable) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(modifier = Modifier.width(16.dp), contentAlignment = Alignment.CenterEnd) {
                            LineGlyphIcon(
                                glyph = if (expanded) LineGlyph.ChevronDown else LineGlyph.ChevronRight,
                                tint = colors.textTertiary,
                                iconSize = 16.dp,
                                strokeWidth = 1.6.dp,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = sessionTimeLine(session, isToday),
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = sessionSummary(session),
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (expanded) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                            .height(1.dp)
                            .background(colors.divider),
                    )
                    session.events.forEach { ev ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = ev.time,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = colors.textSecondary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = wifiEventLabel(ev.event),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = wifiEventColor(ev.event, colors),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val bssid = shortBssid(ev.bssid)
                            val detail = bssid.ifBlank {
                                if (session.placeLabel.isNotBlank()) "地点 ${session.placeLabel}" else ""
                            }
                            Text(
                                text = detail,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (ev.actions.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = ev.actions,
                                    fontSize = 10.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggle)
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "收起",
                            fontSize = 11.sp,
                            color = colors.primary,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        LineGlyphIcon(
                            glyph = LineGlyph.ChevronUp,
                            tint = colors.primary,
                            iconSize = 12.dp,
                            strokeWidth = 1.6.dp,
                        )
                    }
                }
            }
        }
    }
}

private fun wifiEventLabel(event: String): String = when (event) {
    "CONNECT" -> "连接"
    "DISCONNECT" -> "断开"
    "ROAM" -> "漫游"
    else -> event
}

private fun wifiEventColor(event: String, colors: FreePPSSemanticColors): Color = when (event) {
    "CONNECT" -> colors.success
    "ROAM" -> colors.info
    "DISCONNECT" -> colors.neutral
    else -> colors.neutral
}

@Composable
private fun LogCard(m: MeasuredLog) {
    val colors = LocalFreePPSColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val heightDp = with(LocalDensity.current) { m.heightPx.toDp() }
    val shape = RoundedCornerShape(16.dp)
    // 单 Canvas 卡片：圆角底色 + 4dp 内缩圆角柱形状态条 + 已排版文字。
    // 长按复制原始日志行（管道分隔原格式，便于粘贴排查）。
    Canvas(
        modifier = Modifier.fillMaxWidth().height(heightDp)
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.cardStroke, shape)
            .semantics {
                text = AnnotatedString(
                    listOfNotNull(m.time, m.badge, m.title, m.detail)
                        .joinToString("，") { it.layoutInput.text.text },
                )
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClickLabel = "复制这条日志",
                onClick = {},
                onLongClick = {
                    clipboard.setText(AnnotatedString(m.raw))
                    val text = if (m.raw.contains('\n')) "已复制整组漫游日志" else "已复制该条日志"
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                },
            ),
    ) {
        val padStart = 18.dp.toPx()
        val padTop = 8.dp.toPx()
        val gap = 8.dp.toPx()
        // 柱形状态条：左侧内缩 4dp、宽 4dp、上下 12dp、圆角 2dp
        val barInset = 4.dp.toPx()
        val barWidth = 4.dp.toPx()
        val barVertical = 12.dp.toPx()
        val barRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        drawRoundRect(
            color = m.accent,
            topLeft = Offset(barInset, barVertical),
            size = Size(barWidth, (size.height - barVertical * 2f).coerceAtLeast(barWidth)),
            cornerRadius = barRadius,
        )
        // 标题行三段按原 Row 的 CenterVertically 语义垂直居中
        drawText(m.time, topLeft = Offset(padStart, padTop + (m.headerHeightPx - m.time.size.height) / 2f))
        val badgeX = padStart + m.time.size.width + gap
        drawText(m.badge, topLeft = Offset(badgeX, padTop + (m.headerHeightPx - m.badge.size.height) / 2f))
        val titleX = badgeX + m.badge.size.width + gap
        drawText(m.title, topLeft = Offset(titleX, padTop + (m.headerHeightPx - m.title.size.height) / 2f))
        m.detail?.let {
            drawText(it, topLeft = Offset(padStart, padTop + m.headerHeightPx + 2.dp.toPx()))
        }
    }
}
