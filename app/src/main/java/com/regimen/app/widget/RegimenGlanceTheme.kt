package com.regimen.app.widget

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.glance.GlanceTheme
import androidx.glance.material3.ColorProviders
import com.regimen.app.ui.theme.RegimenDarkColorScheme
import com.regimen.app.ui.theme.RegimenLightColorScheme
import com.regimen.app.ui.theme.ThemeMode
import com.regimen.app.ui.theme.ThemeSettings

object RegimenGlanceTheme {
    private val DarkColors = ColorProviders(
        light = RegimenDarkColorScheme,
        dark = RegimenDarkColorScheme
    )

    private val LightColors = ColorProviders(
        light = RegimenLightColorScheme,
        dark = RegimenLightColorScheme
    )

    private val AdaptiveColors = ColorProviders(
        light = RegimenLightColorScheme,
        dark = RegimenDarkColorScheme
    )

    @Composable
    fun Apply(
        themeSettings: ThemeSettings,
        content: @Composable () -> Unit
    ) {
        if (themeSettings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            GlanceTheme(content = content)
        } else {
            val colors = when (themeSettings.themeMode) {
                ThemeMode.DARK -> DarkColors
                ThemeMode.LIGHT -> LightColors
                ThemeMode.SYSTEM -> AdaptiveColors
            }
            GlanceTheme(colors = colors, content = content)
        }
    }
}
