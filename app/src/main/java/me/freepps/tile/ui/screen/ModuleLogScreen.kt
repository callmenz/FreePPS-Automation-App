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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.util.RootUtils
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class ProbeRunStatus { RUNNING, STOPPED, UNKNOWN }

private enum class LogViewMode { OVERVIEW, RAW }

private data class ProbeBlock(
    val time: String,
    val trigger: String,
    val ssid: String,
    val bssid: String,
    val state: String,
    val connectedValue: String,
    val raw: String,
) {
    val triggerLabel: String
        get() = when (trigger) {
            "change" -> "状态变化"
            "manual" -> "手动采样"
            "heartbeat" -> "定时心跳"
            else -> trigger
        }

    val stateLabel: String
        get() = when {
            state.contains("disabled", ignoreCase = true) -> "WiFi 已关闭"
            state.contains("enabled", ignoreCase = true) -> "WiFi 已开启"
            state.isBlank() -> "未知"
            else -> state
        }

    val connected: Boolean
        get() = if (connectedValue.isNotEmpty()) {
            connectedValue == "1"
        } else {
            ssid.isNotBlank() && ssid != "<empty>"
        }
}

@Composable
fun ModuleLogScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val rawListState = rememberLazyListState()

    var logText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(ProbeRunStatus.UNKNOWN) }
    var mode by remember { mutableStateOf(LogViewMode.OVERVIEW) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    val blocks = remember(logText) { parseBlocks(logText) }
    val rawLines = remember(logText) { sanitizeLogLines(logText) }
    val latest = blocks.lastOrNull()

    fun refreshAll() {
        scope.launch {
            loading = true
            val statusResult = withContext(Dispatchers.IO) { RootUtils.getWifiProbeStatus() }
            val logResult = withContext(Dispatchers.IO) { RootUtils.readWifiProbeLog() }

            status = when (statusResult.getOrNull()?.trim()) {
                "running" -> ProbeRunStatus.RUNNING
                "disabled", "stopped" -> ProbeRunStatus.STOPPED
                else -> ProbeRunStatus.UNKNOWN
            }

            logResult
                .onSuccess {
                    logText = it
                    error = null
                }
                .onFailure {
                    error = it.message ?: "读取模块日志失败"
                }

            if (statusResult.isFailure && error == null) {
                error = statusResult.exceptionOrNull()?.message ?: "读取采样状态失败"
            }
            loading = false
        }
    }

    fun sampleNow() {
        scope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) { RootUtils.runWifiProbeOnce() }
            result
                .onSuccess {
                    messageIsError = false
                    message = it.ifBlank { "采样完成" }
                }
                .onFailure {
                    messageIsError = true
                    message = it.message ?: "采样失败"
                }
            loading = false
            refreshAll()
        }
    }

    fun toggleSampling() {
        scope.launch {
            loading = true
            val wasRunning = status == ProbeRunStatus.RUNNING
            val result = if (wasRunning) {
                withContext(Dispatchers.IO) { RootUtils.stopWifiProbe() }
            } else {
                withContext(Dispatchers.IO) { RootUtils.startWifiProbe() }
            }
            result
                .onSuccess {
                    messageIsError = false
                    message = if (wasRunning) "已停止连续采样" else "已开始连续采样"
                }
                .onFailure {
                    messageIsError = true
                    message = it.message ?: if (wasRunning) "停止采样失败" else "启动采样失败"
                }
            loading = false
            refreshAll()
        }
    }

    fun clearLog() {
        scope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) { RootUtils.clearWifiProbeLog() }
            result
                .onSuccess {
                    logText = ""
                    error = null
                    messageIsError = false
                    message = "日志已清空"
                }
                .onFailure {
                    messageIsError = true
                    message = it.message ?: "清空日志失败"
                }
            loading = false
        }
    }

    fun exportNow() {
        scope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) { RootUtils.exportWifiProbeLog() }
            result
                .onSuccess {
                    messageIsError = false
                    message = "已导出到 ${RootUtils.WIFI_PROBE_EXPORT_PATH}"
                }
                .onFailure {
                    messageIsError = true
                    message = it.message ?: "导出日志失败"
                }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    LaunchedEffect(rawLines.size, mode) {
        if (mode == LogViewMode.RAW && rawLines.isNotEmpty()) {
            val lastBlockStart = rawLines.indexOfLast { it.startsWith("=====") }
            rawListState.scrollToItem(lastBlockStart.coerceAtLeast(0))
        }
    }

    Scaffold(
        topBar = {
            PageTopBar(
                title = "WiFi 日志",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { refreshAll() },
                        enabled = !loading,
                    ) {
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
            ProbeControlCard(
                status = status,
                latestTime = latest?.time,
                loading = loading,
                onSample = { sampleNow() },
                onToggleRunning = { toggleSampling() },
                onExport = { exportNow() },
                onClear = { clearLog() },
            )

            message?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    fontSize = 11.5.sp,
                    color = if (messageIsError) MiuixTheme.colorScheme.error
                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            if (error != null && logText.isNotBlank()) {
                Text(
                    text = error.orEmpty(),
                    modifier = Modifier.padding(horizontal = 4.dp),
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }

            LogModeSelector(
                mode = mode,
                onSelect = { mode = it },
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    loading && logText.isBlank() -> CenterHint("正在读取日志…")
                    error != null && logText.isBlank() -> CenterHint(error ?: "读取失败")
                    mode == LogViewMode.OVERVIEW -> {
                        if (blocks.isEmpty()) {
                            CenterHint("暂无采样数据\n点上方「立即采样」获取当前 WiFi 状态")
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(blocks.asReversed()) { block ->
                                    ProbeBlockCard(block)
                                }
                            }
                        }
                    }

                    else -> {
                        Card(modifier = Modifier.fillMaxSize()) {
                            SelectionContainer {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = rawListState,
                                    contentPadding = PaddingValues(12.dp),
                                ) {
                                    itemsIndexed(rawLines) { _, line ->
                                        Text(
                                            text = line.ifEmpty { " " },
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            lineHeight = 13.sp,
                                            color = rawLineColor(line),
                                            fontWeight = if (line.startsWith("=====")) {
                                                FontWeight.Medium
                                            } else {
                                                FontWeight.Normal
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
    }
}

@Composable
private fun ProbeControlCard(
    status: ProbeRunStatus,
    latestTime: String?,
    loading: Boolean,
    onSample: () -> Unit,
    onToggleRunning: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit,
) {
    val running = status == ProbeRunStatus.RUNNING
    val statusColor = when (status) {
        ProbeRunStatus.RUNNING -> Color(0xFF34C759)
        ProbeRunStatus.STOPPED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        ProbeRunStatus.UNKNOWN -> MiuixTheme.colorScheme.error
    }
    val statusText = when (status) {
        ProbeRunStatus.RUNNING -> "连续采样运行中"
        ProbeRunStatus.STOPPED -> "连续采样已停止"
        ProbeRunStatus.UNKNOWN -> "采样状态未知"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (latestTime != null) "最近采样：$latestTime" else "尚未采样",
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (loading) {
                    Text(
                        text = "读取中…",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(
                    text = "立即采样",
                    onClick = onSample,
                    enabled = !loading,
                )
                TextButton(
                    text = if (running) "停止连续" else "开始连续",
                    onClick = onToggleRunning,
                    enabled = !loading,
                )
                TextButton(
                    text = "导出",
                    onClick = onExport,
                    enabled = !loading && latestTime != null,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = RootUtils.WIFI_PROBE_LOG_PATH,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "仅记录 SSID/BSSID/连接状态",
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 10.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                TextButton(
                    text = "清空",
                    onClick = onClear,
                    enabled = !loading,
                )
            }
        }
    }
}

@Composable
private fun LogModeSelector(
    mode: LogViewMode,
    onSelect: (LogViewMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(
            LogViewMode.OVERVIEW to "概览",
            LogViewMode.RAW to "原始日志",
        ).forEach { (item, label) ->
            val selected = mode == item
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (selected) MiuixTheme.colorScheme.surfaceContainer
                        else MiuixTheme.colorScheme.surface
                    )
                    .clickable { onSelect(item) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) MiuixTheme.colorScheme.onSurface
                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun ProbeBlockCard(block: ProbeBlock) {
    var expanded by remember(block.time, block.trigger) { mutableStateOf(false) }
    val stateColor = if (block.connected) {
        Color(0xFF2E9E4F)
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = block.time,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = block.triggerLabel,
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 10.5.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = block.stateLabel,
                    fontSize = 11.sp,
                    color = stateColor,
                )
            }

            Spacer(modifier = Modifier.size(2.dp))
            ProbeInfoRow("SSID", block.ssid.ifBlank { "—" })
            ProbeInfoRow("BSSID", block.bssid.ifBlank { "—" })
            ProbeInfoRow("连接", if (block.connected) "已连接" else "未连接")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (expanded) "收起原始输出" else "查看原始输出",
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.primary,
                )
                LineGlyphIcon(
                    glyph = LineGlyph.ChevronRight,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 1.8.dp,
                )
            }

            if (expanded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.surface)
                        .padding(10.dp),
                ) {
                    Text(
                        text = block.raw.ifBlank { "—" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbeInfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.width(52.dp),
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CenterHint(text: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(24.dp),
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

private val blockHeaderRegex = Regex("""^=====\s*(.*?)\s*\[(.*?)]\s*=====$""")

private fun parseBlocks(text: String): List<ProbeBlock> {
    if (text.isBlank()) return emptyList()
    val blocks = mutableListOf<ProbeBlock>()
    val buffer = mutableListOf<String>()
    var time = ""
    var trigger = ""

    fun flush() {
        if (time.isBlank() && buffer.isEmpty()) return
        val ssid = buffer.firstOrNull { it.startsWith("ssid=") }
            ?.substringAfter("=")?.trim().orEmpty()
        val bssid = buffer.firstOrNull { it.startsWith("bssid=") }
            ?.substringAfter("=")?.trim().orEmpty()
        val state = buffer.firstOrNull { it.startsWith("state=") }
            ?.substringAfter("=")?.trim().orEmpty()
        val connectedValue = buffer.firstOrNull { it.startsWith("connected=") }
            ?.substringAfter("=")?.trim().orEmpty()
        blocks += ProbeBlock(
            time = time,
            trigger = trigger,
            ssid = ssid,
            bssid = bssid,
            state = state,
            connectedValue = connectedValue,
            raw = sanitizeBlockLines(buffer).joinToString("\n"),
        )
        buffer.clear()
    }

    text.lineSequence().forEach { line ->
        val match = blockHeaderRegex.find(line)
        if (match != null) {
            flush()
            time = match.groupValues[1].trim()
            trigger = match.groupValues[2].trim()
        } else if (time.isNotBlank()) {
            buffer += line
        }
    }
    flush()
    return blocks
}

private fun sanitizeLogLines(text: String): List<String> {
    return text.lineSequence()
        .filterNot { isNoiseLine(it) }
        .map { it.take(600) }
        .toList()
}

private fun sanitizeBlockLines(lines: List<String>): List<String> {
    return lines
        .filterNot { isNoiseLine(it) }
        .map { it.take(600) }
}

private fun isNoiseLine(line: String): Boolean {
    val trimmed = line.trimStart()
    return trimmed.startsWith("ID:") ||
        trimmed.startsWith("- DSBLE ID:") ||
        trimmed.startsWith("NetworkRequest [") ||
        trimmed.startsWith("NetworkAgentInfo") ||
        trimmed.startsWith("Translated SSID")
}

@Composable
private fun rawLineColor(line: String): Color {
    return when {
        line.startsWith("=====") -> MiuixTheme.colorScheme.primary
        line.startsWith("---") -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        line.startsWith("ssid=") || line.startsWith("bssid=") ||
            line.startsWith("state=") || line.startsWith("connected=") ->
            MiuixTheme.colorScheme.onSurface

        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
}
