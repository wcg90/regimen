package com.regimen.app.widget

import androidx.compose.runtime.Composable
import androidx.glance.GlanceTheme
import androidx.glance.material3.ColorProviders
import com.regimen.app.ui.theme.RegimenDarkColorScheme
import com.regimen.app.ui.theme.RegimenLightColorScheme

object RegimenGlanceTheme {
    private val Colors = ColorProviders(
        light = RegimenDarkColorScheme,
        dark = RegimenDarkColorScheme
    )

    // Keep widgets dark-mode first; also exposes light palette via ColorProviders if switched later.
    @Suppress("unused")
    val AdaptiveColors = ColorProviders(
        light = RegimenLightColorScheme,
        dark = RegimenDarkColorScheme
    )

    @Composable
    fun Apply(content: @Composable () -> Unit) {
        GlanceTheme(colors = Colors, content = content)
    }
}
