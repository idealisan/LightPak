package com.lightpak.app.ui.ios

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalIosColors = staticCompositionLocalOf { LightIosColors }

@Composable
fun IosTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) DarkIosColors else LightIosColors
    androidx.compose.runtime.CompositionLocalProvider(LocalIosColors provides colors) {
        content()
    }
}
