package me.freepps.tile.ui.screen

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.ui.component.TaskCard
import me.freepps.tile.ui.theme.LocalFreePPSColors
import me.freepps.tile.ui.theme.accentColor
import me.freepps.tile.util.ModuleLogStore
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun TasksScreen(
    tasks: List<TaskUiModel>,
    places: List<PlaceUiModel>,
    onToggle: (TaskUiModel, Boolean) -> Unit,
    onDelete: (TaskUiModel, Int) -> Unit,
    onEdit: (TaskUiModel) -> Unit,
    onOpenLogs: () -> Unit,
    refreshKey: Int = 0,
) {
    val enabledCount = tasks.count { it.enabled }
    // 地点表转 map，避免每条任务在组合期做 O(n) 线性查找
    val placeById = remember(places) { places.associateBy { it.id } }
    val logStore = remember { ModuleLogStore() }
    var recent by remember { mutableStateOf<List<RecentExecution>>(emptyList()) }
    var recentLoading by remember { mutableStateOf(true) }
    var recentFailed by remember { mutableStateOf(false) }

    LaunchedEffect(refreshKey) {
        recentLoading = true
        val today = LocalDate.now()
        val result = withContext(Dispatchers.IO) {
            logStore.load(today).map { logsByDay ->
                // 最近 10 条执行记录（跨日期，最新在前），保留每条所属日期
                logsByDay.toSortedMap().entries
                    .flatMap { (date, day) -> day.taskLines.map { date to it } }
                    .takeLast(10)
                    .asReversed()
            }
        }
        result.onSuccess { lines ->
            recent = lines.map { (date, line) ->
                RecentExecution(date, buildLogView(line.raw, isTask = true))
            }
            recentFailed = false
        }.onFailure {
            recentFailed = true
        }
        recentLoading = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = "${tasks.size} 个任务 · ${enabledCount} 个已启用",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }

        itemsIndexed(tasks, key = { _, task -> task.id }) { index, task ->
            val place = placeById[task.placeId]
            SwipeTaskRow(
                task = task,
                place = place,
                onEdit = { onEdit(task) },
                onToggle = { onToggle(task, it) },
                onDelete = { onDelete(task, index) },
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle("最近执行")
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = if (recentLoading) "" else "共 ${recent.size} 条",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        item {
            val colors = LocalFreePPSColors.current
            PlainCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    when {
                        recentLoading -> Text(
                            text = "正在读取最近的执行记录…",
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                        )
                        recentFailed -> Text(
                            text = "无法读取最近的执行记录",
                            fontSize = 11.5.sp,
                            color = colors.danger,
                        )
                        recent.isEmpty() -> Text(
                            text = "还没有执行记录",
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                        )
                        else -> {
                            var lastDate: LocalDate? = null
                            recent.forEachIndexed { index, item ->
                                if (item.date != lastDate) {
                                    if (index > 0) Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "%02d-%02d".format(
                                            item.date.monthValue,
                                            item.date.dayOfMonth,
                                        ),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textTertiary,
                                    )
                                    lastDate = item.date
                                }
                                RecentExecutionRow(item)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenLogs)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "查看全部日志（按天）",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        LineGlyphIcon(
                            glyph = LineGlyph.ChevronRight,
                            tint = colors.primary,
                            iconSize = 14.dp,
                            strokeWidth = 1.6.dp,
                        )
                    }
                }
            }
        }
    }
}

/** 任务页最近执行行：日期 + 时间、结果、任务名，第二行显示触发与原因。 */
private data class RecentExecution(val date: LocalDate, val view: LogView)

@Composable
private fun RecentExecutionRow(item: RecentExecution) {
    val colors = LocalFreePPSColors.current
    val view = item.view
    val accent = colors.accentColor(view.accent)
    val dateTime = "%02d-%02d %s".format(
        item.date.monthValue,
        item.date.dayOfMonth,
        view.time,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(accent),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = dateTime,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = colors.textSecondary,
                )
                Text(
                    text = view.badge,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Text(
                    text = view.title,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (view.detail.isNotBlank()) {
                Text(
                    text = view.detail,
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SwipeTaskRow(
    task: TaskUiModel,
    place: PlaceUiModel?,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val scope = rememberCoroutineScope()
    var rowWidth by remember(task.id) { mutableFloatStateOf(0f) }
    var offsetX by remember(task.id) { mutableFloatStateOf(0f) }
    var deleting by remember(task.id) { mutableStateOf(false) }

    // 必须滑过卡片宽度的 60% 才删除，且不再受滑动速度影响
    val threshold = rowWidth * 0.6f

    fun settleBack() {
        scope.launch {
            animate(offsetX, 0f, animationSpec = tween(220)) { value, _ -> offsetX = value }
        }
    }

    fun deleteWithAnimation() {
        if (deleting) return
        deleting = true
        scope.launch {
            animate(offsetX, -rowWidth, animationSpec = tween(180)) { value, _ -> offsetX = value }
            onDelete()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowWidth = it.width.toFloat() },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                // 只在滑动时显示红色背景，静止时完全透明，避免卡片圆角边缘透出红色
                .graphicsLayer {
                    alpha = if (rowWidth > 0f) {
                        (-offsetX / (rowWidth * 0.15f)).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
                .clip(RoundedCornerShape(16.dp))
                .background(colors.danger)
                .padding(end = 24.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = "删除",
                color = colors.onPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        TaskCard(
            task = task,
            place = place,
            onToggle = onToggle,
            onClick = onEdit,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .pointerInput(rowWidth) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            if (deleting || rowWidth <= 0f) return@detectHorizontalDragGestures
                            change.consume()
                            offsetX = (offsetX + dragAmount).coerceIn(-rowWidth, 0f)
                        },
                        onDragEnd = {
                            if (!deleting && rowWidth > 0f) {
                                if (-offsetX >= threshold) deleteWithAnimation() else settleBack()
                            }
                        },
                        onDragCancel = {
                            if (!deleting) settleBack()
                        },
                    )
                },
        )
    }
}
