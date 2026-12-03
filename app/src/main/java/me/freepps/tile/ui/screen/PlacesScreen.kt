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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.data.FakeFreePpsData
import me.freepps.tile.model.PlaceUiModel
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextField
import me.freepps.tile.ui.component.AppDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PlacesScreen(
    places: List<PlaceUiModel>,
    onAdd: (PlaceUiModel) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newSsid by remember { mutableStateOf("") }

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
                SmallTitle(text = "我的地点")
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
}
