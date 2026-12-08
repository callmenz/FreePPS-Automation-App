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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.WifiConnectionInfo
import me.freepps.tile.ui.component.AppDialog
import me.freepps.tile.ui.component.SectionTitle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun BssidPolicyTag(enabled: Boolean) {
    val (text, bg, fg) = if (enabled) {
        Triple("SSID + BSSID", Color(0xFFEAF9EE), Color(0xFF2E7D32))
    } else {
        Triple("仅按 SSID", Color(0xFFFFF4E5), Color(0xFFB45309))
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
        )
    }
}

@Composable
fun PlacesScreen(
    places: List<PlaceUiModel>,
    currentWifi: WifiConnectionInfo,
    wifiLoading: Boolean,
    wifiError: String?,
    onRefreshWifi: () -> Unit,
    onAdd: (PlaceUiModel) -> Unit,
    onUpdate: (PlaceUiModel) -> Unit,
    onDelete: (PlaceUiModel) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newSsid by remember { mutableStateOf("") }
    var newBssidCheck by remember { mutableStateOf(true) }

    var editingPlace by remember { mutableStateOf<PlaceUiModel?>(null) }
    var editName by remember { mutableStateOf("") }
    var editSsid by remember { mutableStateOf("") }
    var editBssidCheck by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<PlaceUiModel?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "当前连接",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (wifiLoading) "刷新中…" else "刷新 WiFi 信息",
                            modifier = Modifier.clickable(enabled = !wifiLoading, onClick = onRefreshWifi),
                            fontSize = 12.5.sp,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = currentWifi.displaySsid,
                        modifier = Modifier.padding(top = 6.dp),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "BSSID ${currentWifi.displayBssid}",
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = currentWifi.stateLabel,
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 12.sp,
                        color = if (currentWifi.connected) {
                            Color(0xFF2E9E4F)
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    )
                    wifiError?.let { error ->
                        Text(
                            text = "WiFi 信息读取失败：$error",
                            modifier = Modifier.padding(top = 4.dp),
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = "用当前 WiFi 新建地点",
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .clickable(enabled = currentWifi.connected, onClick = {
                                newName = currentWifi.displaySsid
                                newSsid = currentWifi.ssid
                                newBssidCheck = true
                                showAddDialog = true
                            }),
                        fontSize = 14.sp,
                        color = if (currentWifi.connected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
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
                                        newBssidCheck = true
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
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        editName = place.name
                        editSsid = place.ssid
                        editBssidCheck = place.bssidCheck
                        editingPlace = place
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = place.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${place.ssid} · ${place.bssids.size} 个 BSSID",
                            modifier = Modifier.padding(top = 4.dp),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    BssidPolicyTag(enabled = place.bssidCheck)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text(
                        text = "管理",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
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
                        text = "无需定位权限；可仅按 SSID 识别并自动收集新 BSSID，或开启 BSSID 校验严格匹配。识别在本机完成，不会上传。",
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
        val candidateBssids = if (newSsid == currentWifi.ssid && currentWifi.bssid.isNotBlank()) {
            listOf(currentWifi.bssid)
        } else {
            emptyList()
        }
        val strictMissingBssid = newBssidCheck && candidateBssids.isEmpty()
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
                label = "WiFi 名称（SSID，保留首尾空格）",
            )
            BasicComponent(
                title = "BSSID 校验",
                summary = "关闭后仅按 SSID 匹配，并自动收集新 BSSID",
                endActions = {
                    Switch(
                        checked = newBssidCheck,
                        onCheckedChange = { newBssidCheck = it },
                    )
                },
            )
            if (strictMissingBssid) {
                Text(
                    text = "严格模式需要至少一个 BSSID：请先连接该 WiFi 再保存，或关闭 BSSID 校验。",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    onAdd(
                        PlaceUiModel(
                            id = "place-${System.currentTimeMillis()}",
                            name = newName.trim(),
                            // 不 trim SSID，保留首尾空格
                            ssid = newSsid,
                            bssids = candidateBssids,
                            bssidCheck = newBssidCheck,
                        )
                    )
                    showAddDialog = false
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = newName.isNotBlank() && newSsid.isNotBlank() && !strictMissingBssid,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("保存地点", fontSize = 14.sp)
            }
        }
    }

    AppDialog(
        show = editingPlace != null,
        title = "管理地点",
        summary = "修改名称、SSID 与 BSSID 匹配策略",
        onDismiss = { editingPlace = null },
    ) {
        val place = editingPlace
        if (place != null) {
            // 换 SSID 后旧 BSSID 不再属于该地点；若改成当前 WiFi 则用当前 BSSID
            val resultingBssids = when {
                editSsid == place.ssid -> place.bssids
                editSsid == currentWifi.ssid && currentWifi.bssid.isNotBlank() ->
                    listOf(currentWifi.bssid)
                else -> emptyList()
            }
            val strictMissingBssid = editBssidCheck && resultingBssids.isEmpty()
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
                    label = "WiFi 名称（SSID，保留首尾空格）",
                )
                BasicComponent(
                    title = "BSSID 校验",
                    summary = "关闭后仅按 SSID 匹配，并自动收集新 BSSID",
                    endActions = {
                        Switch(
                            checked = editBssidCheck,
                            onCheckedChange = { editBssidCheck = it },
                        )
                    },
                )
                Text(
                    text = "已记录的 BSSID（${place.bssids.size}）",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (place.bssids.isEmpty()) {
                    Text(
                        text = "暂无，连接该 WiFi 后会自动收集",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    place.bssids.forEach { bssid ->
                        Text(
                            text = bssid + if (bssid.equals(currentWifi.bssid, ignoreCase = true) &&
                                place.ssid == currentWifi.ssid) "　当前" else "",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (strictMissingBssid) {
                    Text(
                        text = "严格模式需要至少一个 BSSID：请连接该 WiFi 自动收集，或关闭 BSSID 校验。",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                Button(
                    onClick = {
                        onUpdate(
                            place.copy(
                                name = editName.trim(),
                                // 不 trim SSID，保留首尾空格
                                ssid = editSsid,
                                bssidCheck = editBssidCheck,
                                // 换了 SSID 后旧 BSSID 不再属于该地点，避免严格模式下永远匹配失败
                                bssids = resultingBssids,
                            )
                        )
                        editingPlace = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = editName.isNotBlank() && editSsid.isNotBlank() && !strictMissingBssid,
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
        summary = "确定删除「${pendingDelete?.name.orEmpty()}」吗？使用该地点的自动任务将被停用，之后需要重新选择地点才能启用。",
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
