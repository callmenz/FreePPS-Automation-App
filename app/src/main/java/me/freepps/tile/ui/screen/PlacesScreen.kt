package me.freepps.tile.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.data.FakeFreePpsData
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.ui.component.AppDialog
import me.freepps.tile.ui.component.SectionTitle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PlacesScreen(
    places: List<PlaceUiModel>,
    onAdd: (PlaceUiModel) -> Unit,
    onUpdate: (PlaceUiModel) -> Unit,
    onDelete: (PlaceUiModel) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newSsid by remember { mutableStateOf("") }

    var editingPlace by remember { mutableStateOf<PlaceUiModel?>(null) }
    var editName by remember { mutableStateOf("") }
    var editSsid by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<PlaceUiModel?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "当前连接",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = FakeFreePpsData.currentSsid,
                        modifier = Modifier.padding(top = 6.dp),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "BSSID ${FakeFreePpsData.currentBssid}",
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = "用当前 WiFi 新建地点",
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .clickable {
                                newName = "新地点"
                                newSsid = FakeFreePpsData.currentSsid
                                showAddDialog = true
                            },
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle("我的地点")
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    Text(
                        text = "新增",
                        modifier = Modifier
                            .clickable {
                                newName = ""
                                newSsid = ""
                                showAddDialog = true
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        items(places, key = { it.id }) { place ->
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = place.name,
                    summary = "${place.ssid} · ${place.bssids.size} 个 BSSID",
                    endActions = {
                        Text(
                            text = "管理",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    },
                    onClick = {
                        editName = place.name
                        editSsid = place.ssid
                        editingPlace = place
                    },
                )
            }
        }

        if (places.isEmpty()) {
            item {
                Text(
                    text = "还没有地点，点击上方「新增」或使用当前 WiFi 添加",
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            item {
                Text(
                    text = "点按地点可重命名、修改 WiFi 名称或删除",
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "地点通过 WiFi 识别",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "无需定位权限；同一地点可保存多个 BSSID，覆盖 Mesh 与双频。识别在本机完成，不会上传。",
                        modifier = Modifier.padding(top = 6.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }

    AppDialog(
        show = showAddDialog,
        title = "新增地点",
        summary = "先填写名称，SSID 用于匹配当前 WiFi",
        onDismiss = { showAddDialog = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = newName,
                onValueChange = { newName = it },
                modifier = Modifier.fillMaxWidth(),
                label = "地点名称",
            )
            TextField(
                value = newSsid,
                onValueChange = { newSsid = it },
                modifier = Modifier.fillMaxWidth(),
                label = "WiFi 名称（SSID）",
            )
            Button(
                onClick = {
                    onAdd(
                        PlaceUiModel(
                            id = "place-${System.currentTimeMillis()}",
                            name = newName.trim(),
                            ssid = newSsid.trim(),
                            bssids = emptyList(),
                        )
                    )
                    showAddDialog = false
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = newName.isNotBlank() && newSsid.isNotBlank(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("保存地点", fontSize = 14.sp)
            }
        }
    }

    AppDialog(
        show = editingPlace != null,
        title = "管理地点",
        summary = "修改名称或 WiFi 名称，也可以删除该地点",
        onDismiss = { editingPlace = null },
    ) {
        val place = editingPlace
        if (place != null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = editName,
                    onValueChange = { editName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "地点名称",
                )
                TextField(
                    value = editSsid,
                    onValueChange = { editSsid = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "WiFi 名称（SSID）",
                )
                Button(
                    onClick = {
                        onUpdate(
                            place.copy(
                                name = editName.trim(),
                                ssid = editSsid.trim(),
                            )
                        )
                        editingPlace = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = editName.isNotBlank() && editSsid.isNotBlank(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text("保存修改", fontSize = 14.sp)
                }
                Text(
                    text = "删除地点",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            pendingDelete = place
                            editingPlace = null
                        }
                        .padding(vertical = 10.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }
        }
    }

    AppDialog(
        show = pendingDelete != null,
        title = "删除地点",
        summary = "确定删除「${pendingDelete?.name.orEmpty()}」吗？使用该地点的自动任务将被停用。",
        onDismiss = { pendingDelete = null },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { pendingDelete = null },
                modifier = Modifier.weight(1f),
            ) {
                Text("取消", fontSize = 14.sp)
            }
            Button(
                onClick = {
                    pendingDelete?.let(onDelete)
                    pendingDelete = null
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("删除", fontSize = 14.sp)
            }
        }
    }
}
