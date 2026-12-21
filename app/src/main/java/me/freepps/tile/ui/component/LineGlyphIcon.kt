package me.freepps.tile.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class LineGlyph {
    Bell,
    Shield,
    Refresh,
    Tile,
    Toggle,
    ChevronRight,
    ChevronDown,
    ChevronUp,
    CheckCircle,
    ErrorCircle,
    WarningCircle,
    Plus,
    Check,
    Pause,
    Play,
    Lock,
    Export,
    Info,
    Clock,
    Wifi,
    Close,
    Trash,
}

/**
 * 轻量线性图标，用于首页权限卡和使用说明卡。
 */
@Composable
fun LineGlyphIcon(
    glyph: LineGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.7.dp,
    iconSize: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(iconSize)) {
        val u = size.minDimension / 20f
        val stroke = Stroke(
            width = strokeWidth.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        fun point(x: Float, y: Float) = Offset(x * u, y * u)

        when (glyph) {
            LineGlyph.Bell -> {
                val body = Path().apply {
                    moveTo(10f * u, 3f * u)
                    cubicTo(7.2f * u, 3f * u, 5f * u, 5.2f * u, 5f * u, 8f * u)
                    lineTo(5f * u, 11f * u)
                    lineTo(3.2f * u, 14f * u)
                    lineTo(16.8f * u, 14f * u)
                    lineTo(15f * u, 11f * u)
                    lineTo(15f * u, 8f * u)
                    cubicTo(15f * u, 5.2f * u, 12.8f * u, 3f * u, 10f * u, 3f * u)
                    close()
                }
                drawPath(body, color = tint, style = stroke)

                val clapper = Path().apply {
                    moveTo(8f * u, 16.3f * u)
                    quadraticTo(10f * u, 18.3f * u, 12f * u, 16.3f * u)
                }
                drawPath(clapper, color = tint, style = stroke)
            }

            LineGlyph.Shield -> {
                val shield = Path().apply {
                    moveTo(10f * u, 2f * u)
                    lineTo(16.5f * u, 4.6f * u)
                    lineTo(16.5f * u, 9.5f * u)
                    cubicTo(16.5f * u, 13.8f * u, 13.6f * u, 16.6f * u, 10f * u, 18f * u)
                    cubicTo(6.4f * u, 16.6f * u, 3.5f * u, 13.8f * u, 3.5f * u, 9.5f * u)
                    lineTo(3.5f * u, 4.6f * u)
                    close()
                }
                drawPath(shield, color = tint, style = stroke)

                val check = Path().apply {
                    moveTo(7f * u, 10f * u)
                    lineTo(9f * u, 12f * u)
                    lineTo(13f * u, 8f * u)
                }
                drawPath(check, color = tint, style = stroke)
            }

            LineGlyph.Refresh -> {
                // 顺时针环形箭头：弧线在右侧留出缺口，末端接折角箭头
                val arcRadius = 7f * u
                drawArc(
                    color = tint,
                    startAngle = 20f,
                    sweepAngle = 295f,
                    useCenter = false,
                    topLeft = Offset(10f * u - arcRadius, 10f * u - arcRadius),
                    size = Size(arcRadius * 2, arcRadius * 2),
                    style = stroke,
                )
                val arrow = Path().apply {
                    moveTo(14.95f * u, 5.05f * u)
                    lineTo(18.8f * u, 8.3f * u)
                    moveTo(18.8f * u, 3.6f * u)
                    lineTo(18.8f * u, 8.3f * u)
                    lineTo(14.2f * u, 8.3f * u)
                }
                drawPath(arrow, color = tint, style = stroke)
            }

            LineGlyph.Tile -> {
                val cell = 6.8f * u
                val radius = CornerRadius(1.6f * u, 1.6f * u)
                listOf(
                    Offset(2f * u, 2f * u),
                    Offset(11.2f * u, 2f * u),
                    Offset(2f * u, 11.2f * u),
                    Offset(11.2f * u, 11.2f * u),
                ).forEach { position ->
                    drawRoundRect(
                        color = tint,
                        topLeft = position,
                        size = Size(cell, cell),
                        cornerRadius = radius,
                        style = stroke,
                    )
                }
            }

            LineGlyph.Toggle -> {
                drawRoundRect(
                    color = tint,
                    topLeft = point(2f, 5f),
                    size = Size(16f * u, 10f * u),
                    cornerRadius = CornerRadius(5f * u, 5f * u),
                    style = stroke,
                )
                drawCircle(
                    color = tint,
                    radius = 3f * u,
                    center = point(13f, 10f),
                )
            }

            LineGlyph.ChevronRight -> {
                val chevron = Path().apply {
                    moveTo(7.5f * u, 4f * u)
                    lineTo(13.5f * u, 10f * u)
                    lineTo(7.5f * u, 16f * u)
                }
                drawPath(chevron, color = tint, style = stroke)
            }

            LineGlyph.ChevronDown -> {
                val chevron = Path().apply {
                    moveTo(4.5f * u, 7.5f * u)
                    lineTo(10f * u, 13f * u)
                    lineTo(15.5f * u, 7.5f * u)
                }
                drawPath(chevron, color = tint, style = stroke)
            }

            LineGlyph.ChevronUp -> {
                val chevron = Path().apply {
                    moveTo(4.5f * u, 12.5f * u)
                    lineTo(10f * u, 7f * u)
                    lineTo(15.5f * u, 12.5f * u)
                }
                drawPath(chevron, color = tint, style = stroke)
            }

            LineGlyph.Plus -> {
                val plus = Path().apply {
                    moveTo(10f * u, 3.5f * u)
                    lineTo(10f * u, 16.5f * u)
                    moveTo(3.5f * u, 10f * u)
                    lineTo(16.5f * u, 10f * u)
                }
                drawPath(plus, color = tint, style = stroke)
            }

            LineGlyph.Check -> {
                val check = Path().apply {
                    moveTo(4.5f * u, 10.5f * u)
                    lineTo(8.2f * u, 14.2f * u)
                    lineTo(15.5f * u, 6.4f * u)
                }
                drawPath(check, color = tint, style = stroke)
            }

            LineGlyph.Pause -> {
                val radius = CornerRadius(1.3f * u, 1.3f * u)
                drawRoundRect(
                    color = tint,
                    topLeft = point(6.3f, 4.2f),
                    size = Size(2.8f * u, 11.6f * u),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = point(10.9f, 4.2f),
                    size = Size(2.8f * u, 11.6f * u),
                    cornerRadius = radius,
                )
            }

            LineGlyph.Play -> {
                val play = Path().apply {
                    moveTo(7f * u, 4.8f * u)
                    lineTo(15.4f * u, 10f * u)
                    lineTo(7f * u, 15.2f * u)
                    close()
                }
                drawPath(play, color = tint)
            }

            LineGlyph.Lock -> {
                drawRoundRect(
                    color = tint,
                    topLeft = point(4.6f, 9f),
                    size = Size(10.8f * u, 8f * u),
                    cornerRadius = CornerRadius(2.2f * u, 2.2f * u),
                    style = stroke,
                )
                val shackle = Path().apply {
                    moveTo(6.8f * u, 9f * u)
                    lineTo(6.8f * u, 7f * u)
                    cubicTo(6.8f * u, 4.9f * u, 8.2f * u, 3.4f * u, 10f * u, 3.4f * u)
                    cubicTo(11.8f * u, 3.4f * u, 13.2f * u, 4.9f * u, 13.2f * u, 7f * u)
                    lineTo(13.2f * u, 9f * u)
                }
                drawPath(shackle, color = tint, style = stroke)
            }

            LineGlyph.Export -> {
                val export = Path().apply {
                    moveTo(10f * u, 12.5f * u)
                    lineTo(10f * u, 3.4f * u)
                    moveTo(6.6f * u, 6.8f * u)
                    lineTo(10f * u, 3.4f * u)
                    lineTo(13.4f * u, 6.8f * u)
                    moveTo(3.5f * u, 13f * u)
                    lineTo(3.5f * u, 16.5f * u)
                    lineTo(16.5f * u, 16.5f * u)
                    lineTo(16.5f * u, 13f * u)
                }
                drawPath(export, color = tint, style = stroke)
            }

            LineGlyph.Info -> {
                drawCircle(
                    color = tint,
                    radius = 8f * u,
                    center = point(10f, 10f),
                    style = stroke,
                )
                val info = Path().apply {
                    moveTo(10f * u, 9.2f * u)
                    lineTo(10f * u, 13.6f * u)
                    moveTo(10f * u, 6.4f * u)
                    lineTo(10f * u, 6.6f * u)
                }
                drawPath(info, color = tint, style = stroke)
            }

            LineGlyph.Clock -> {
                drawCircle(
                    color = tint,
                    radius = 7.4f * u,
                    center = point(10f, 10f),
                    style = stroke,
                )
                val hands = Path().apply {
                    moveTo(10f * u, 5.8f * u)
                    lineTo(10f * u, 10f * u)
                    lineTo(12.6f * u, 11.8f * u)
                }
                drawPath(hands, color = tint, style = stroke)
            }

            LineGlyph.Wifi -> {
                val arcs = Path().apply {
                    moveTo(3.6f * u, 8.2f * u)
                    cubicTo(7.2f * u, 4.6f * u, 12.8f * u, 4.6f * u, 16.4f * u, 8.2f * u)
                    moveTo(6.2f * u, 11f * u)
                    cubicTo(8.5f * u, 9f * u, 11.5f * u, 9f * u, 13.8f * u, 11f * u)
                }
                drawPath(arcs, color = tint, style = stroke)
                drawCircle(color = tint, radius = 1.2f * u, center = point(10f, 14.4f))
            }

            LineGlyph.Close -> {
                val cross = Path().apply {
                    moveTo(5f * u, 5f * u)
                    lineTo(15f * u, 15f * u)
                    moveTo(15f * u, 5f * u)
                    lineTo(5f * u, 15f * u)
                }
                drawPath(cross, color = tint, style = stroke)
            }

            LineGlyph.Trash -> {
                val trash = Path().apply {
                    moveTo(3.8f * u, 6f * u)
                    lineTo(16.2f * u, 6f * u)
                    moveTo(8f * u, 6f * u)
                    lineTo(8f * u, 4f * u)
                    lineTo(12f * u, 4f * u)
                    lineTo(12f * u, 6f * u)
                    moveTo(5.4f * u, 6f * u)
                    lineTo(6.2f * u, 16.6f * u)
                    lineTo(13.8f * u, 16.6f * u)
                    lineTo(14.6f * u, 6f * u)
                    moveTo(8.4f * u, 9f * u)
                    lineTo(8.4f * u, 13.8f * u)
                    moveTo(11.6f * u, 9f * u)
                    lineTo(11.6f * u, 13.8f * u)
                }
                drawPath(trash, color = tint, style = stroke)
            }

            LineGlyph.CheckCircle,
            LineGlyph.ErrorCircle,
            LineGlyph.WarningCircle,
            -> {
                drawCircle(
                    color = tint,
                    radius = 8f * u,
                    center = point(10f, 10f),
                    style = stroke,
                )
                when (glyph) {
                    LineGlyph.CheckCircle -> {
                        val check = Path().apply {
                            moveTo(6f * u, 10.2f * u)
                            lineTo(8.8f * u, 13f * u)
                            lineTo(14f * u, 7.4f * u)
                        }
                        drawPath(check, color = tint, style = stroke)
                    }

                    LineGlyph.ErrorCircle -> {
                        val cross = Path().apply {
                            moveTo(7.4f * u, 7.4f * u)
                            lineTo(12.6f * u, 12.6f * u)
                            moveTo(12.6f * u, 7.4f * u)
                            lineTo(7.4f * u, 12.6f * u)
                        }
                        drawPath(cross, color = tint, style = stroke)
                    }

                    LineGlyph.WarningCircle -> {
                        val bang = Path().apply {
                            moveTo(10f * u, 6.4f * u)
                            lineTo(10f * u, 10.8f * u)
                            moveTo(10f * u, 13.2f * u)
                            lineTo(10f * u, 13.4f * u)
                        }
                        drawPath(bang, color = tint, style = stroke)
                    }
                }
            }
        }
    }
}
