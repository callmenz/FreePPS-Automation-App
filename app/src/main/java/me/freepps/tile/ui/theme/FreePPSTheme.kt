package me.freepps.tile.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import me.freepps.tile.model.ThemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Composable
fun FreePPSTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val controller = remember(darkTheme) {
        ThemeController(if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    val view = LocalView.current

    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        window?.let {
            WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(it, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val colors = if (darkTheme) DarkFreePPSColors else LightFreePPSColors
    CompositionLocalProvider(LocalFreePPSColors provides colors) {
        MiuixTheme(
            controller = controller
        ) {
            content()
        }
    }
}
