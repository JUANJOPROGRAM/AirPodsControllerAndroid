package com.juanjoprogram.airpodscontroller.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object AirPodsColors {
    val Background = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val CardSecondary = Color(0xFF2C2C2E)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF98989F)
    val Green = Color(0xFF30D158)
    val Yellow = Color(0xFFFFD60A)
    val Red = Color(0xFFFF453A)
    val Amber = Color(0xFFFF9F0A)
    val Blue = Color(0xFF0A84FF)
    val StatusGray = Color(0xFF8E8E93)
    val Separator = Color(0xFF38383A)
    val Chevron = Color(0xFF636366)
    val SwitchOff = Color(0xFF39393D)

    /** Cápsula del modo elegido: más oscura que la barra, como en iOS. */
    val Indicator = Color(0xFF000000)
    val IconIdle = Color(0xFFEBEBF0)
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

private fun iosStyle(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Float = 0f) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

/** Jerarquía de iOS: 34 / 22 / 17 / 15 / 13 sp. */
private val AirPodsTypography = Typography().let { base ->
    base.copy(
        headlineLarge = iosStyle(34, 41, FontWeight.Bold, -0.4f),
        headlineSmall = iosStyle(22, 28, FontWeight.Bold, -0.3f),
        titleLarge = iosStyle(22, 28, FontWeight.Bold, -0.3f),
        titleMedium = iosStyle(17, 22, FontWeight.SemiBold, -0.2f),
        titleSmall = iosStyle(15, 20, FontWeight.SemiBold),
        bodyLarge = iosStyle(17, 22, spacing = -0.2f),
        bodyMedium = iosStyle(15, 20),
        bodySmall = iosStyle(13, 17),
        labelLarge = iosStyle(15, 20, FontWeight.Medium),
        labelMedium = iosStyle(13, 17, FontWeight.Medium),
        labelSmall = iosStyle(13, 16, FontWeight.Medium),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AirPodsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AirPodsDarkColorScheme,
        shapes = AirPodsShapes,
        typography = AirPodsTypography,
    ) {
        // Sin onda en ningún componente de Material.
        CompositionLocalProvider(LocalRippleConfiguration provides null, content = content)
    }
}
