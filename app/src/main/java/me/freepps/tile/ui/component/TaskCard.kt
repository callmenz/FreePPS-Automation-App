package me.freepps.tile.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.model.PlaceUiModel
import me.freepps.tile.model.TaskTrigger
import me.freepps.tile.model.TaskUiModel
import me.freepps.tile.model.ruleSummary
import me.freepps.tile.ui.theme.LocalFreePPSColors
import top.yukonga.miuix.kmp.basic.Switch

@Composable
fun TaskCard(
    task: TaskUiModel,
    place: PlaceUiModel?,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalFreePPSColors.current
    val triggerTint = if (task.trigger == TaskTrigger.TIME) colors.info else colors.success
    val triggerBg = if (task.trigger == TaskTrigger.TIME) colors.infoSoft else colors.successSoft
    val triggerGlyph = if (task.trigger == TaskTrigger.TIME) LineGlyph.Clock else LineGlyph.Wifi
    PlainCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(triggerBg),
                contentAlignment = Alignment.Center,
            ) {
                LineGlyphIcon(
                    glyph = triggerGlyph,
                    tint = triggerTint,
                    iconSize = 18.dp,
                    strokeWidth = 1.8.dp,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = task.ruleSummary(place?.name, place?.ssid),
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = task.enabled,
                onCheckedChange = onToggle,
            )
        }
    }
}
