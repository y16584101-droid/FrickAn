package com.pickle.dynamicisland.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val IslandCyan = Color(0xFF5CE1FF)
val IslandPurple = Color(0xFF9B6BFF)
val IslandPink = Color(0xFFFF5FA2)
val IslandGreen = Color(0xFF4BE3A2)
val JiggingBlue = Color(0xFF38BDF8)
val ChargeGreen = Color(0xFF34C759)
val IslandBlack = Color(0xFF05060A)
val IslandSurface = Color(0xFF0C0E14)
val IslandTextDim = Color(0xFFB9C2D6)

private val IslandColorScheme = darkColorScheme(
    primary = IslandCyan,
    onPrimary = Color(0xFF00131A),
    secondary = IslandPurple,
    onSecondary = Color(0xFF10001F),
    background = IslandBlack,
    onBackground = Color(0xFFF2F5FF),
    surface = IslandSurface,
    onSurface = Color(0xFFF2F5FF),
    surfaceVariant = Color(0xFF161A24),
    onSurfaceVariant = IslandTextDim,
    outline = Color(0xFF2A3040)
)

@Composable
fun PickleIslandTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = IslandColorScheme, content = content)
}
