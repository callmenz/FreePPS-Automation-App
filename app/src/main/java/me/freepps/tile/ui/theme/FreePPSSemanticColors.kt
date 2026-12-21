package me.freepps.tile.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** 亮/暗两套语义色：界面不再散落 Color(0xFF...)。 */
@Immutable
data class FreePPSSemanticColors(
    val primary: Color,
    val onPrimary: Color,
    val success: Color,
    val successSoft: Color,
    val onSuccessSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val onInfoSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val neutral: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val background: Color,
    val card: Color,
    val cardStroke: Color,
    val divider: Color,
    val track: Color,
    val selectedTab: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroStroke: Color,
    val heroSubtitle: Color,
    val heroHint: Color,
    val heroButtonBg: Color,
    val heroButtonStroke: Color,
    val heroButtonText: Color,
    val heroCheck: Color,
    val heroPillBg: Color,
    val dangerContainer: Color,
    val dangerContainerStroke: Color,
    val neutralContainer: Color,
    val neutralContainerStroke: Color,
    val exportIconBg: Color,
    val pillIdleBg: Color? = null,
)

val LightFreePPSColors = FreePPSSemanticColors(
    primary = Color(0xFF3482FF),
    onPrimary = Color.White,
    success = Color(0xFF2E9E4F),
    successSoft = Color(0xFFE8F7EC),
    onSuccessSoft = Color(0xFF1F8A4C),
    info = Color(0xFF1E88E5),
    infoSoft = Color(0xFFEAF2FF),
    onInfoSoft = Color(0xFF1E88E5),
    warning = Color(0xFFB45309),
    warningSoft = Color(0xFFFFF4E5),
    danger = Color(0xFFD64545),
    dangerSoft = Color(0xFFFAEEEE),
    neutral = Color(0xFF9AA1AB),
    textPrimary = Color(0xFF1A1C1E),
    textSecondary = Color(0xFF6B7280),
    textTertiary = Color(0xFF9AA1AB),
    background = Color(0xFFF4F5F7),
    card = Color(0xFFFFFFFF),
    cardStroke = Color(0xFFECEFF2),
    divider = Color(0xFFECEFF2),
    track = Color(0xFFECEEF1),
    selectedTab = Color(0xFFFFFFFF),
    heroStart = Color(0xFFECF9EF),
    heroEnd = Color(0xFFD8F2E1),
    heroStroke = Color(0xFFCDEBD8),
    heroSubtitle = Color(0xFF5B6B63),
    heroHint = Color(0xFF6B7A70),
    heroButtonBg = Color(0xFFFFFFFF),
    heroButtonStroke = Color(0xFFCBE8D4),
    heroButtonText = Color(0xFF1F8A4C),
    heroCheck = Color(0xFF34C759),
    heroPillBg = Color(0xB8FFFFFF),
    dangerContainer = Color(0xFFFAEEEE),
    dangerContainerStroke = Color(0xFFF0D6D6),
    neutralContainer = Color(0xFFF1F3F6),
    neutralContainerStroke = Color(0xFFE4E7EB),
    exportIconBg = Color(0xFFFFFFFF),
)

val DarkFreePPSColors = FreePPSSemanticColors(
    primary = Color(0xFF4C8DFF),
    onPrimary = Color.White,
    success = Color(0xFF6FD98E),
    successSoft = Color(0xFF1D3A29),
    onSuccessSoft = Color(0xFF8BE3A2),
    info = Color(0xFF7DB3FF),
    infoSoft = Color(0xFF1E3352),
    onInfoSoft = Color(0xFF7DB3FF),
    warning = Color(0xFFFFC46B),
    warningSoft = Color(0xFF3A2C16),
    danger = Color(0xFFFF8A8A),
    dangerSoft = Color(0xFF3A1F1F),
    neutral = Color(0xFF7C848E),
    textPrimary = Color(0xFFECEDEF),
    textSecondary = Color(0xFF9BA3AD),
    textTertiary = Color(0xFF7C848E),
    background = Color(0xFF121417),
    card = Color(0xFF1E2227),
    cardStroke = Color(0xFF2C3138),
    divider = Color(0xFF2C3138),
    track = Color(0xFF2A2F36),
    selectedTab = Color(0xFF3A414A),
    heroStart = Color(0xFF173322),
    heroEnd = Color(0xFF1F412C),
    heroStroke = Color(0xFF2A5A3B),
    heroSubtitle = Color(0xFFA8C7B3),
    heroHint = Color(0xFF8FAE9B),
    heroButtonBg = Color(0xFF244A34),
    heroButtonStroke = Color(0xFF4F8E67),
    heroButtonText = Color(0xFFD6F2DF),
    heroCheck = Color(0xFF6FD98E),
    heroPillBg = Color(0x1FFFFFFF),
    dangerContainer = Color(0xFF3A1F1F),
    dangerContainerStroke = Color(0xFF6B3333),
    neutralContainer = Color(0xFF2A2F36),
    neutralContainerStroke = Color(0xFF3A4048),
    exportIconBg = Color(0xFF1E2227),
)

val LocalFreePPSColors = staticCompositionLocalOf { LightFreePPSColors }

/** 日志柱形状态条的语义色角色。 */
enum class LogAccent { SUCCESS, INFO, NEUTRAL }

fun FreePPSSemanticColors.accentColor(accent: LogAccent): Color = when (accent) {
    LogAccent.SUCCESS -> success
    LogAccent.INFO -> info
    LogAccent.NEUTRAL -> neutral
}
