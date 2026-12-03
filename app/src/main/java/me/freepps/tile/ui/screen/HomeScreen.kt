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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    rootAvailable: Boolean?,
    notificationGranted: Boolean,
    onRefresh: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34C759).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✓", color = Color(0xFF34C759), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    ) {
                        Text(
                            text = "已锁定 PPS",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "当前 WiFi：MyHome · 地点：家",
                            modifier = Modifier.padding(top = 4.dp),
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
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34C759)),
                    )
                }
            }
        }

        item { SmallTitle(text = "权限信息") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "通知权限",
                    endActions = {
                        Text(
                            text = if (notificationGranted) "已授予" else "未授予",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                )
                BasicComponent(
                    title = "Root 权限",
                    endActions = {
                        Text(
                            text = when (rootAvailable) {
                                true -> "已启用"
                                false -> "未启用"
                                null -> "检测中"
                            },
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                )
            }
        }

        item { SmallTitle(text = "操作") }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer)
                    .clickable(onClick = onRefresh)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "刷新权限状态",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }

        item { SmallTitle(text = "使用说明") }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "添加磁贴",
                    summary = "在控制中心添加 FreePPS 磁贴",
                )
                BasicComponent(
                    title = "切换状态",
                    summary = "点击磁贴快速切换 PPS 开关",
                )
            }
        }

        item {
            Spacer(modifier = Modifier.size(4.dp))
            Text(
                text = "自动任务在底部「任务」标签页管理",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
