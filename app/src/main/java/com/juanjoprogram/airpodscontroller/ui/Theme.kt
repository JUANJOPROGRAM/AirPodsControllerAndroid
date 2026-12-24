package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object AirPodsColors {
    val Background = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val CardSecondary = Color(0xFF2C2C2E)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA1A1A8)
    val Green = Color(0xFF30D158)
    val Yellow = Color(0xFFFFD60A)
    val Red = Color(0xFFFF453A)
    val Blue = Color(0xFF0A84FF)
    val StatusGray = Color(0xFF8E8E93)
    val Separator = Color(0xFF38383A)
}

private val AirPodsDarkColorScheme = darkColorScheme(
    primary = AirPodsColors.Blue,
    onPrimary = AirPodsColors.TextPrimary,
    secondary = AirPodsColors.CardSecondary,
    onSecondary = AirPodsColors.TextPrimary,
    background = AirPodsColors.Background,
    onBackground = AirPodsColors.TextPrimary,
    surface = AirPodsColors.Card,
    onSurface = AirPodsColors.TextPrimary,
    surfaceVariant = AirPodsColors.CardSecondary,
    onSurfaceVariant = AirPodsColors.TextSecondary,
    surfaceContainer = AirPodsColors.Card,
    surfaceContainerLow = AirPodsColors.Card,
    surfaceContainerHigh = AirPodsColors.CardSecondary,
    surfaceContainerHighest = AirPodsColors.CardSecondary,
    error = AirPodsColors.Red,
    onError = AirPodsColors.TextPrimary,
    outline = AirPodsColors.Separator,
    outlineVariant = AirPodsColors.CardSecondary,
)

private val AirPodsShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(26.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun AirPodsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AirPodsDarkColorScheme,
        shapes = AirPodsShapes,
        typography = Typography(),
        content = content,
    )
}
