package me.freepps.tile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
    var tasksText by remember { mutableStateOf("") }
    var eventsText by remember { mutableStateOf("") }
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

            tasksText = tasksResult.getOrNull().orEmpty()
            eventsText = eventsResult.getOrNull().orEmpty()
            stateText = stateResult.getOrNull().orEmpty()
            running = runningResult.getOrNull()
            message = if (listOf(tasksResult, eventsResult, stateResult, runningResult).all { it.isSuccess }) {
                null
            } else {
                "部分状态读取失败，请确认模块已安装并授予 Root"
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    Scaffold(
        topBar = {
            PageTopBar(
                title = "自动任务日志",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { refreshAll() }, enabled = !loading) {
                        LineGlyphIcon(
                            glyph = LineGlyph.Refresh,
                            tint = MiuixTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ListenerStatusCard(running = running, stateText = stateText)

            message?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }

            LogTabSelector(tab = tab, onSelect = { tab = it })

            val lines = (if (tab == LogTab.TASKS) tasksText else eventsText)
                .lines()
                .filter { it.isNotBlank() }
                .asReversed()

            if (lines.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (loading) "读取中…" else
                            "暂无记录\n连接或断开 WiFi、或到达设定时间后会自动记录",
                        modifier = Modifier.padding(24.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            } else {
                Card(modifier = Modifier.fillMaxSize()) {
                    SelectionContainer {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(lines) { _, line ->
                                HistoryLine(line = line, isTask = tab == LogTab.TASKS)
                            }
                        }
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
    val stateMap = stateText.lineSequence()
        .map { it.split("=", limit = 2) }
        .filter { it.size == 2 }
        .associate { it[0] to it[1] }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color),
                )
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
            Text("基于系统 WiFi 事件，无定时轮询", fontSize = 10.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
private fun LogTabSelector(tab: LogTab, onSelect: (LogTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(LogTab.TASKS to "执行历史", LogTab.EVENTS to "WiFi 事件").forEach { (item, label) ->
            val selected = tab == item
            // 去掉 MIUI 主题下 clickable 默认 ripple：点击不再出现扩散阴影块
            val interactionSource = remember(item) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) MiuixTheme.colorScheme.surfaceContainer else MiuixTheme.colorScheme.surface)
                    .padding(vertical = 8.dp)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                    ) { onSelect(item) },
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

@Composable
private fun HistoryLine(line: String, isTask: Boolean) {
    val fields = line.split("|")
    val isError = isTask && fields.getOrNull(3) == "SKIPPED"
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = line,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = if (isError) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(Color(0x1A000000)),
        )
    }
}
