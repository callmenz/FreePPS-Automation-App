package me.freepps.tile.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.WifiConnectionInfo
import me.freepps.tile.ui.component.AppBottomSheet
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.ui.component.SheetActions
import me.freepps.tile.ui.component.SheetHeader
import me.freepps.tile.ui.component.SheetIconBadge
import me.freepps.tile.ui.theme.LocalFreePPSColors
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextField

@Composable
private fun BssidPolicyTag(enabled: Boolean) {
    val colors = LocalFreePPSColors.current
    val (text, bg, fg) = if (enabled) {
        Triple("SSID + BSSID", colors.successSoft, colors.onSuccessSoft)
    } else {
        Triple("仅按 SSID", colors.warningSoft, colors.warning)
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
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun PlacesScreen(
    places: List<PlaceUiModel>,
    currentWifi: WifiConnectionInfo,
    wifiLoading: Boolean,
    wifiError: String?,
    addRequestKey: Int = 0,
    onRefreshWifi: () -> Unit,
    onAdd: (PlaceUiModel) -> Unit,
    onUpdate: (PlaceUiModel) -> Unit,
    onDelete: (PlaceUiModel) -> Unit,
    onBlockingSheetChanged: (Boolean) -> Unit = {},
) {
    val colors = LocalFreePPSColors.current
    var showAddDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newSsid by remember { mutableStateOf("") }
    var newBssidCheck by remember { mutableStateOf(true) }

    var editingPlace by remember { mutableStateOf<PlaceUiModel?>(null) }
    var editName by remember { mutableStateOf("") }
    var editSsid by remember { mutableStateOf("") }
    var editBssidCheck by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<PlaceUiModel?>(null) }
    var infoExpanded by remember { mutableStateOf(false) }
    var bssidExpanded by remember(editingPlace?.id) { mutableStateOf(false) }

    LaunchedEffect(showAddDialog, editingPlace, pendingDelete) {
        onBlockingSheetChanged(showAddDialog || editingPlace != null || pendingDelete != null)
    }

    fun openNewPlaceSheet() {
        newName = ""
        newSsid = ""
        newBssidCheck = true
        showAddDialog = true
    }

    LaunchedEffect(addRequestKey) {
        if (addRequestKey > 0) openNewPlaceSheet()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PlainCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (currentWifi.connected) colors.success else colors.neutral),
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = if (currentWifi.connected) "已连接" else currentWifi.stateLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (currentWifi.connected) colors.onSuccessSoft else colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.infoSoft)
                                .clickable(enabled = !wifiLoading, onClick = onRefreshWifi)
                                .semantics { contentDescription = "刷新 WiFi 信息" },
                            contentAlignment = Alignment.Center,
                        ) {
                            LineGlyphIcon(
                                glyph = LineGlyph.Refresh,
                                tint = if (wifiLoading) colors.textTertiary else colors.primary,
                                iconSize = 18.dp,
                                strokeWidth = 1.8.dp,
                            )
                        }
                    }
                    Text(
                        text = currentWifi.displaySsid,
                        modifier = Modifier.padding(top = 6.dp),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "BSSID ${currentWifi.displayBssid}",
                        modifier = Modifier.padding(top = 4.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    wifiError?.let { error ->
                        Text(
                            text = "WiFi 信息读取失败：$error",
                            modifier = Modifier.padding(top = 4.dp),
                            fontSize = 11.5.sp,
                            color = colors.danger,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle("我的地点")
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${places.size} 个",
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                )
            }
        }

        items(places, key = { it.id }) { place ->
            PlainCard(
                onClick = {
                    editName = place.name
                    editSsid = place.ssid
                    editBssidCheck = place.bssidCheck
                    bssidExpanded = false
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
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${place.ssid} · ${place.bssids.size} 个 BSSID",
                            modifier = Modifier.padding(top = 4.dp),
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BssidPolicyTag(enabled = place.bssidCheck)
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.width(16.dp), contentAlignment = Alignment.CenterEnd) {
                        LineGlyphIcon(
                            glyph = LineGlyph.ChevronRight,
                            tint = colors.textTertiary,
                            iconSize = 16.dp,
                            strokeWidth = 1.6.dp,
                        )
                    }
                }
            }
        }

        if (places.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LineGlyphIcon(
                        glyph = LineGlyph.Wifi,
                        tint = colors.textTertiary,
                        iconSize = 30.dp,
                        strokeWidth = 1.6.dp,
                    )
                    Text(
                        text = "还没有地点",
                        modifier = Modifier.padding(top = 10.dp),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "点击右上角「＋ 新建」添加第一个地点",
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { openNewPlaceSheet() },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text("新建地点", fontSize = 13.sp)
                    }
                }
            }
        }

        item {
            PlainCard {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { infoExpanded = !infoExpanded }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineGlyphIcon(glyph = LineGlyph.Wifi, tint = colors.textSecondary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "地点通过 WiFi 识别",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = "无需定位权限，识别在本机完成",
                                modifier = Modifier.padding(top = 2.dp),
                                fontSize = 11.5.sp,
                                color = colors.textSecondary,
                            )
                        }
                        LineGlyphIcon(
                            glyph = if (infoExpanded) LineGlyph.ChevronUp else LineGlyph.ChevronDown,
                            tint = colors.textTertiary,
                            iconSize = 16.dp,
                            strokeWidth = 1.6.dp,
                        )
                    }
                    AnimatedVisibility(
                        visible = infoExpanded,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
                    ) {
                        Text(
                            text = "可仅按 SSID 识别并自动收集新 BSSID，或开启 BSSID 校验严格匹配。所有识别都在本机完成，不会上传。",
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }
    }

    // ---------- 新建地点底部弹层 ----------
    AppBottomSheet(
        show = showAddDialog,
        onDismiss = { showAddDialog = false },
    ) {
        val candidateBssids = if (newSsid == currentWifi.ssid && currentWifi.bssid.isNotBlank()) {
            listOf(currentWifi.bssid)
        } else {
            emptyList()
        }
        val strictMissingBssid = newBssidCheck && candidateBssids.isEmpty()
        val canSave = newName.isNotBlank() && newSsid.isNotBlank() && !strictMissingBssid

        SheetHeader(
            title = "新建地点",
            onClose = { showAddDialog = false },
        )
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (currentWifi.connected) colors.infoSoft else colors.neutralContainer)
                    .clickable(enabled = currentWifi.connected) {
                        newName = currentWifi.displaySsid
                        newSsid = currentWifi.ssid
                        newBssidCheck = true
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineGlyphIcon(
                    glyph = LineGlyph.Wifi,
                    tint = if (currentWifi.connected) colors.primary else colors.textTertiary,
                    iconSize = 20.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (currentWifi.connected) "使用当前 WiFi" else "当前未连接 WiFi",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (currentWifi.connected) {
                            "${currentWifi.displaySsid} · BSSID ${currentWifi.displayBssid}"
                        } else {
                            "请连接 WiFi 后刷新，或手动填写 SSID"
                        },
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (currentWifi.connected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.card)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "填入",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                    }
                }
            }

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

            PlainCard(
                color = colors.background,
                borderColor = colors.cardStroke,
                cornerRadius = 14.dp,
            ) {
                BasicComponent(
                    title = "BSSID 严格校验",
                    summary = "匹配更严格，推荐开启",
                    endActions = {
                        Switch(
                            checked = newBssidCheck,
                            onCheckedChange = { newBssidCheck = it },
                        )
                    },
                )
            }
            Text(
                text = "关闭后仅按 SSID 匹配，并自动收集新 BSSID",
                fontSize = 11.sp,
                color = colors.textTertiary,
            )
            if (strictMissingBssid) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "严格模式需要至少一个 BSSID：请先连接该 WiFi 再保存，或改为仅按 SSID 匹配。",
                        fontSize = 11.5.sp,
                        color = colors.danger,
                    )
                    Text(
                        text = "改为仅按 SSID 匹配",
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { newBssidCheck = false }
                            .padding(vertical = 4.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
        }
        SheetActions(
            primaryText = "保存地点",
            onPrimary = {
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
            onCancel = { showAddDialog = false },
            primaryEnabled = canSave,
        )
    }

    // ---------- 管理地点底部弹层 ----------
    AppBottomSheet(
        show = editingPlace != null,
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
            val canSave = editName.isNotBlank() && editSsid.isNotBlank() && !strictMissingBssid

            SheetHeader(
                title = "管理地点",
                onClose = { editingPlace = null },
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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

                PlainCard(
                    color = colors.background,
                    borderColor = colors.cardStroke,
                    cornerRadius = 14.dp,
                ) {
                    BasicComponent(
                        title = "BSSID 严格校验",
                        summary = when {
                            editBssidCheck -> "已记录 BSSID，匹配更严格"
                            else -> "仅按 SSID 匹配，自动收集新 BSSID"
                        },
                        endActions = {
                            Switch(
                                checked = editBssidCheck,
                                onCheckedChange = { editBssidCheck = it },
                            )
                        },
                    )
                }

                PlainCard(
                    color = colors.background,
                    borderColor = colors.cardStroke,
                    cornerRadius = 14.dp,
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "已记录的 BSSID",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textSecondary,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "${place.bssids.size} 个",
                                fontSize = 11.sp,
                                color = colors.textTertiary,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        if (place.bssids.isEmpty()) {
                            Text(
                                text = "暂无，连接该 WiFi 后会自动收集",
                                fontSize = 11.5.sp,
                                color = colors.textTertiary,
                            )
                        } else {
                            val currentMarked = place.bssids.firstOrNull { bssid ->
                                bssid.equals(currentWifi.bssid, ignoreCase = true) &&
                                    place.ssid == currentWifi.ssid
                            }
                            val others = place.bssids.filterNot { it == currentMarked }
                            val collapsedCount = if (currentMarked != null) 2 else 3
                            val visibleOthers = if (bssidExpanded) {
                                others
                            } else {
                                others.take(collapsedCount)
                            }
                            if (currentMarked != null) {
                                BssidRow(bssid = currentMarked, isCurrent = true)
                            }
                            visibleOthers.forEach { bssid ->
                                BssidRow(bssid = bssid, isCurrent = false)
                            }
                            val remaining = others.size - collapsedCount
                            if (remaining > 0 || bssidExpanded) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                        .height(1.dp)
                                        .background(colors.divider),
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { bssidExpanded = !bssidExpanded }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (bssidExpanded) "收起" else "展开其余 $remaining 个",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primary,
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    LineGlyphIcon(
                                        glyph = if (bssidExpanded) LineGlyph.ChevronUp else LineGlyph.ChevronDown,
                                        tint = colors.primary,
                                        iconSize = 12.dp,
                                        strokeWidth = 1.6.dp,
                                    )
                                }
                            }
                        }
                    }
                }

                if (strictMissingBssid) {
                    Text(
                        text = "严格模式需要至少一个 BSSID：请连接该 WiFi 自动收集，或关闭 BSSID 校验。",
                        fontSize = 11.5.sp,
                        color = colors.danger,
                    )
                }

                PlainCard(
                    onClick = {
                        pendingDelete = place
                        editingPlace = null
                    },
                    color = colors.dangerSoft,
                    borderColor = colors.danger.copy(alpha = 0.25f),
                    cornerRadius = 14.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineGlyphIcon(
                            glyph = LineGlyph.Trash,
                            tint = colors.danger,
                            iconSize = 18.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "删除地点",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.danger,
                            )
                            Text(
                                text = "使用该地点的自动任务将被停用",
                                modifier = Modifier.padding(top = 2.dp),
                                fontSize = 11.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        LineGlyphIcon(
                            glyph = LineGlyph.ChevronRight,
                            tint = colors.danger.copy(alpha = 0.7f),
                            iconSize = 16.dp,
                            strokeWidth = 1.6.dp,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
            SheetActions(
                primaryText = "保存修改",
                onPrimary = {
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
                onCancel = { editingPlace = null },
                primaryEnabled = canSave,
            )
        }
    }

    // ---------- 删除地点确认底部弹层 ----------
    AppBottomSheet(
        show = pendingDelete != null,
        onDismiss = { pendingDelete = null },
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            SheetIconBadge(
                glyph = LineGlyph.Trash,
                tint = colors.danger,
                background = colors.dangerSoft,
            )
            Text(
                text = "删除「${pendingDelete?.name.orEmpty()}」？",
                modifier = Modifier.padding(top = 12.dp),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "使用该地点的自动任务将被停用，之后需要重新选择地点才能启用。",
                modifier = Modifier.padding(top = 8.dp),
                fontSize = 12.5.sp,
                color = colors.textSecondary,
            )
        }
        SheetActions(
            primaryText = "删除",
            onPrimary = {
                pendingDelete?.let(onDelete)
                pendingDelete = null
            },
            onCancel = { pendingDelete = null },
            destructive = true,
        )
    }
}

@Composable
private fun BssidRow(
    bssid: String,
    isCurrent: Boolean,
) {
    val colors = LocalFreePPSColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isCurrent) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.infoSoft)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                } else {
                    Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isCurrent) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
            )
            Spacer(modifier = Modifier.width(7.dp))
        }
        Text(
            text = bssid,
            modifier = Modifier.weight(1f),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            color = if (isCurrent) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (isCurrent) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.card)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "当前连接",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    maxLines = 1,
                )
            }
        }
    }
}
