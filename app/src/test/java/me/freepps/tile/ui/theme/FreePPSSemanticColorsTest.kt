package me.freepps.tile.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class FreePPSSemanticColorsTest {
    @Test
    fun logAccentsResolveThroughLightAndDarkSemanticPalettes() {
        assertEquals(Color(0xFF2E9E4F), LightFreePPSColors.accentColor(LogAccent.SUCCESS))
        assertEquals(Color(0xFF1E88E5), LightFreePPSColors.accentColor(LogAccent.INFO))
        assertEquals(Color(0xFF9AA1AB), LightFreePPSColors.accentColor(LogAccent.NEUTRAL))

        assertEquals(Color(0xFF6FD98E), DarkFreePPSColors.accentColor(LogAccent.SUCCESS))
        assertEquals(Color(0xFF7DB3FF), DarkFreePPSColors.accentColor(LogAccent.INFO))
        assertEquals(Color(0xFF7C848E), DarkFreePPSColors.accentColor(LogAccent.NEUTRAL))
    }
}
