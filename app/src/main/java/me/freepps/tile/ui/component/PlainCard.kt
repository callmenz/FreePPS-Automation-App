package me.freepps.tile.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.freepps.tile.ui.theme.LocalFreePPSColors

/**
 * miuix Card 的等价纯绘制替代：只保留 16dp 圆角 + surfaceContainer 底色，
 * 内容槽与 Card 同为纵向列语义（多子项竖排，不可用 Box 叠放）。
 * 字节码实锤 miuix Card 即使 onClick=null 也无条件安装 combinedClickable +
 * 交互源 + 按压反馈，是列表预组合与整屏入场帧的固定开销（真机 A/B 见方案第 9 节）。
 * 需要整卡点击时传 onClick，否则不装任何手势节点。
 */
@Composable
fun PlainCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    cornerRadius: Dp = 16.dp,
    color: Color? = null,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalFreePPSColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedColor = color ?: colors.card
    val resolvedBorder = borderColor ?: if (color == null) colors.cardStroke else Color.Transparent
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(resolvedColor)
            .then(
                if (resolvedBorder != Color.Transparent) {
                    Modifier.border(1.dp, resolvedBorder, shape)
                } else {
                    Modifier
                }
            )
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            ),
        content = content,
    )
}