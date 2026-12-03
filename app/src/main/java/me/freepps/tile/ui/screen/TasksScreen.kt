package me.freepps.tile.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.ui.component.TaskCard
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun TasksScreen(
    tasks: List<TaskUiModel>,
    places: List<PlaceUiModel>,
    onToggle: (TaskUiModel, Boolean) -> Unit,
    onDelete: (TaskUiModel, Int) -> Unit,
    onEdit: (TaskUiModel) -> Unit,
    onAdd: () -> Unit,
) {
    val enabledCount = tasks.count { it.enabled }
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
            val place = places.firstOrNull { it.id == task.placeId }
            SwipeTaskRow(
                task = task,
                place = place,
                onEdit = { onEdit(task) },
                onToggle = { onToggle(task, it) },
                onDelete = { onDelete(task, index) },
            )
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer)
                    .clickable(onClick = onAdd)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "＋ 新建任务",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }

        item {
            Text(
                text = "左滑任务卡可删除 · 长按可调整顺序",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }

        item { SmallTitle(text = "最近执行") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "今天 07:00 · 工作日早上开启",
                    endActions = {
                        Text(
                            text = "已锁定",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeTaskRow(
    task: TaskUiModel,
    place: PlaceUiModel?,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFFF3B30))
                    .padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = "删除",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        },
    ) {
        TaskCard(
            task = task,
            place = place,
            onToggle = onToggle,
            onClick = onEdit,
        )
    }
}
