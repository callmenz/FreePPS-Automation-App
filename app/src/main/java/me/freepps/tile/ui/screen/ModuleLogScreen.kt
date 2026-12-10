package me.freepps.tile.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.util.ModuleConfigExporter
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class LogTab { TASKS, EVENTS }

@Composable
fun ModuleLogScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(LogTab.TASKS) }
    var taskViews by remember { mutableStateOf<List<LogView>>(emptyList()) }
    var eventViews by remember { mutableStateOf<List<LogView>>(emptyList()) }
    var stateText by remember { mutableStateOf("") }
    var running by remember { mutableStateOf<Boolean?>(null) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun refreshAll() {
        scope.launch {
            loading = true
            val tasksResult = withContext(Dispatchers.IO) { ModuleConfigExporter.readHistory() }
            val eventsResult = withContext(Dispatchers.IO) { ModuleConfigExporter.readEvents() }
            val stateResult = withContext(Dispatchers.IO) { ModuleConfigExporter.readRuntimeState() }
            val runningResult = withContext(Dispatchers.IO) { ModuleConfigExporter.isListenerRunning() }
            // 解析移出主线程：切行/倒序/字段拆分在 Default 上一次完成
            val parsedTasks = withContext(Dispatchers.Default) {
                parseLogLines(tasksResult.getOrNull().orEmpty(), isTask = true)
            }
            val parsedEvents = withContext(Dispatchers.Default) {
                parseLogLines(eventsResult.getOrNull().orEmpty(), isTask = false)
            }
            taskViews = parsedTasks
            eventViews = parsedEvents
            stateText = stateResult.getOrNull().orEmpty()
            running = runningResult.getOrNull()
            message = if (listOf(tasksResult, eventsResult, stateResult, runningResult).all { it.isSuccess }) null
            else "部分状态读取失败，请确认模块已安装并授予 Root"
            loading = false
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    // ---- 文本预测量（性能核心，真机 framestats 实测结论）----
    // 掉帧主因有二：① miuix Card 无条件安装 combinedClickable+按压反馈全套节点；
    // ② 手势换向时懒列表批量预组合新卡片，每张多个 Text 的 Minikin 排版在主线程尖峰。
    // 对策：全部文字在后台线程用 TextMeasurer 预先排好版（TextLayoutResult 不可变、线程安全），
    // 卡片渲染退化为单个 Canvas + drawText（绘制已排版文字，零测量零 Text 节点）。
    // 不包 SelectionContainer（实测稳态每帧多 ~7ms）；复制改为长按单卡复制原始行。
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val timeColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val titleColor = MiuixTheme.colorScheme.onSurface
    // 列表外层水平 padding 16dp×2；卡片内部 start/end padding 在 measureLog 内扣除
    val listWidthPx = with(density) { (screenWidthDp.dp - 32.dp).toPx().toInt() }
    var measuredTasks by remember { mutableStateOf<List<MeasuredLog>>(emptyList()) }
    var measuredEvents by remember { mutableStateOf<List<MeasuredLog>>(emptyList()) }
    LaunchedEffect(taskViews, eventViews, timeColor, titleColor, listWidthPx, density.fontScale) {
        // 渐进出列表：每测完 64 条先上一批（新日志在顶部，追加旧条目不会跳动），
        // 避免整表测完前一直显示"读取中…"；分块 yield 保证测量期间 UI 仍能出帧。
        // 快照状态写入线程安全，可直接从 Default 线程赋值。
        withContext(Dispatchers.Default) {
            measureChunked(taskViews, measurer, listWidthPx, density, timeColor, titleColor) {
                measuredTasks = it
            }
        }
        withContext(Dispatchers.Default) {
            measureChunked(eventViews, measurer, listWidthPx, density, timeColor, titleColor) {
                measuredEvents = it
            }
        }
    }

    Scaffold(
        topBar = {
            PageTopBar(
                title = "自动任务日志",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { refreshAll() }, enabled = !loading) {
                        LineGlyphIcon(glyph = LineGlyph.Refresh, tint = MiuixTheme.colorScheme.primary, strokeWidth = 2.dp)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ListenerStatusCard(running = running, stateText = stateText)
            message?.let {
                Text(text = it, modifier = Modifier.padding(horizontal = 4.dp), fontSize = 11.5.sp, color = MiuixTheme.colorScheme.error)
            }
            LogTabSelector(tab = tab, onSelect = { tab = it })
            val rows = if (tab == LogTab.TASKS) measuredTasks else measuredEvents
            val sourceViews = if (tab == LogTab.TASKS) taskViews else eventViews
            if (rows.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (loading || sourceViews.isNotEmpty()) "读取中…"
                        else "暂无记录\n连接或断开 WiFi、或到达设定时间后会自动记录",
                        modifier = Modifier.padding(24.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(rows, contentType = { _, _ -> "log" }) { _, m ->
                        LogCard(m = m)
                    }
                }
            }
        }
    }
}

@Composable
private fun ListenerStatusCard(running: Boolean?, stateText: String) {
    val color = when (running) {
        true -> Color(0xFF2E9E4F)
        false -> MiuixTheme.colorScheme.error
        null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val text = when (running) {
        true -> "事件监听运行中"
        false -> "事件监听未运行"
        null -> "检测中…"
    }
    val stateMap = remember(stateText) {
        stateText.lineSequence()
            .map { it.split("=", limit = 2) }
            .filter { it.size == 2 }
            .associate { it[0] to it[1] }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
                Spacer(modifier = Modifier.size(8.dp))
                Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
            }
            stateMap["current_ssid"]?.takeIf { it.isNotBlank() }?.let {
                Text("当前 WiFi：$it", fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            stateMap["current_bssid"]?.takeIf { it.isNotBlank() }?.let {
                Text("BSSID：$it", fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            stateMap["last_event_time"]?.takeIf { it.isNotBlank() }?.let {
                Text("最近事件：$it", fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
    }
}

@Composable
private fun LogTabSelector(tab: LogTab, onSelect: (LogTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surface).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(LogTab.TASKS to "执行历史", LogTab.EVENTS to "WiFi 事件").forEach { (item, label) ->
            val selected = tab == item
            val interactionSource = remember(item) { MutableInteractionSource() }
            Box(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (selected) MiuixTheme.colorScheme.surfaceContainer else MiuixTheme.colorScheme.surface)
                    .padding(vertical = 7.dp)
                    .clickable(interactionSource = interactionSource, indication = null) { onSelect(item) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

private data class LogView(
    val raw: String,
    val time: String,
    val badge: String,
    val title: String,
    val detail: String,
    val accent: Color,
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

private fun parseLogLines(text: String, isTask: Boolean): List<LogView> =
    text.lines().filter { it.isNotBlank() }.asReversed().map { buildLogView(it, isTask) }

/** 分块排版：每 8 条让出调度、每 64 条回调一批成品，保证入场即可见且 UI 不饿死。 */
private suspend fun measureChunked(
    views: List<LogView>,
    measurer: TextMeasurer,
    listWidthPx: Int,
    density: Density,
    timeColor: Color,
    titleColor: Color,
    onProgress: (List<MeasuredLog>) -> Unit,
): List<MeasuredLog> = buildList {
    views.forEachIndexed { i, v ->
        if (i > 0 && i % 8 == 0) kotlinx.coroutines.yield()
        add(measureLog(v, measurer, listWidthPx, density, timeColor, titleColor))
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
): MeasuredLog {
    val padStart = with(density) { 16.dp.toPx() }
    val padEnd = with(density) { 12.dp.toPx() }
    val padV = with(density) { 8.dp.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    val detailGap = with(density) { 2.dp.toPx() }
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
        style = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = v.accent),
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
    return MeasuredLog(v.raw, v.accent, timeL, badgeL, titleL, detailL, headerH, heightPx)
}

private fun buildLogView(line: String, isTask: Boolean): LogView {
    val f = line.split("|")
    if (isTask) {
        val time = f.getOrNull(0).orEmpty()
        val name = f.getOrNull(1).orEmpty().ifBlank { "任务" }
        val trigger = f.getOrNull(2).orEmpty()
        val result = f.getOrNull(3).orEmpty()
        val action = f.getOrNull(4).orEmpty()
        val detail = f.getOrNull(5).orEmpty()
        val executed = result == "EXECUTED"
        val badge = if (executed) "已执行" else "已跳过"
        val desc = when {
            executed -> "$trigger · ${actionLabel(action)} · $detail"
            else -> "$trigger · ${skipReason(detail)}"
        }
        return LogView(
            raw = line,
            time = time,
            badge = badge,
            title = name,
            detail = desc,
            accent = if (executed) Color(0xFF2E9E4F) else Color(0xFF9AA1AB),
        )
    }
    val time = f.getOrNull(0).orEmpty()
    val event = f.getOrNull(1).orEmpty()
    val ssid = f.getOrNull(2).orEmpty()
    val bssid = f.getOrNull(3).orEmpty()
    val place = f.getOrNull(4).orEmpty()
    val actions = f.getOrNull(5).orEmpty()
    val badge = when (event) {
        "CONNECT" -> "连接"
        "DISCONNECT" -> "断开"
        "ROAM" -> "漫游"
        else -> event
    }
    val accent = when (event) {
        "CONNECT" -> Color(0xFF2E9E4F)
        "ROAM" -> Color(0xFF1E88E5)
        "DISCONNECT" -> Color(0xFF9AA1AB)
        else -> Color(0xFF9AA1AB)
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
    "invalid_action" -> "动作无效"
    else -> detail
}

@Composable
private fun LogCard(m: MeasuredLog) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val heightDp = with(LocalDensity.current) { m.heightPx.toDp() }
    // 单 Canvas 卡片：圆角底色 + 4dp 色条 + 已排版文字，全部纯绘制。
    // 长按复制原始日志行（管道分隔原格式，便于粘贴排查）；
    // indication=null 且不收集交互，只留一个指针输入节点。
    Canvas(
        modifier = Modifier.fillMaxWidth().height(heightDp)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = {
                    clipboard.setText(AnnotatedString(m.raw))
                    Toast.makeText(context, "已复制该条日志", Toast.LENGTH_SHORT).show()
                },
            ),
    ) {
        val padStart = 16.dp.toPx()
        val padTop = 8.dp.toPx()
        val gap = 8.dp.toPx()
        drawRect(color = m.accent, size = Size(4.dp.toPx(), size.height))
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