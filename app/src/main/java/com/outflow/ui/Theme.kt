package com.outflow.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.outflow.data.AppTheme

private val MidnightBlueScheme = darkColorScheme(
    primary = Color(0xFF4F7BE8),
    onPrimary = Color.White,
    background = Color(0xFF0A0E1A),
    onBackground = Color(0xFFE2E8F8),
    surface = Color(0xFF141B2E),
    onSurface = Color(0xFFE2E8F8),
    surfaceVariant = Color(0xFF1E2840),
    onSurfaceVariant = Color(0xFF6B7A9E),
    error = Color(0xFFFF6B6B),
    errorContainer = Color(0xFF2A1020)
)

private val ClassicMinimalistScheme = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFF9F8F3),
    background = Color(0xFFF6F2E8),
    onBackground = Color(0xFF1B1A17),
    surface = Color(0xFFFFFBF2),
    onSurface = Color(0xFF1B1A17),
    surfaceVariant = Color(0xFFE9E0D0),
    onSurfaceVariant = Color(0xFF5E564A),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC)
)

private val LiquidGlassScheme = darkColorScheme(
    primary = Color(0xFF9FE7FF),
    onPrimary = Color(0xFF08212D),
    background = Color(0xFF07131C),
    onBackground = Color(0xFFE7F7FF),
    surface = Color(0x99131E29),
    onSurface = Color(0xFFE7F7FF),
    surfaceVariant = Color(0x80334A59),
    onSurfaceVariant = Color(0xFFA6C4D3),
    error = Color(0xFFFF9DA2),
    errorContainer = Color(0x803D1721)
)

@Immutable
data class OutflowThemeSpec(
    val canvasBrush: Brush,
    val heroBrush: Brush,
    val heroTextColor: Color,
    val heroMutedTextColor: Color,
    val heroDividerColor: Color,
    val panelFill: Color,
    val panelBorder: Color,
    val cardFill: Color,
    val cardBorder: Color,
    val chipFill: Color,
    val chipText: Color,
    val badgeFill: Color,
    val badgeText: Color
)

private val MidnightBlueSpec = OutflowThemeSpec(
    canvasBrush = Brush.verticalGradient(
        listOf(Color(0xFF09101D), Color(0xFF0A0E1A), Color(0xFF131C31))
    ),
    heroBrush = Brush.linearGradient(
        listOf(Color(0xFF305AD1), Color(0xFF1E2C55))
    ),
    heroTextColor = Color.White,
    heroMutedTextColor = Color.White.copy(alpha = 0.62f),
    heroDividerColor = Color.White.copy(alpha = 0.14f),
    panelFill = Color(0xE0141B2E),
    panelBorder = Color.Transparent,
    cardFill = Color(0xFF141B2E),
    cardBorder = Color.Transparent,
    chipFill = Color(0xB31E2840),
    chipText = Color(0xFFE2E8F8),
    badgeFill = Color(0xFF183247),
    badgeText = Color(0xFF9FE7FF)
)

private val ClassicMinimalistSpec = OutflowThemeSpec(
    canvasBrush = Brush.verticalGradient(
        listOf(Color(0xFFF7F2E9), Color(0xFFF1E9D8), Color(0xFFECE3D2))
    ),
    heroBrush = Brush.verticalGradient(
        listOf(Color(0xFFFFFCF4), Color(0xFFF0E7D7))
    ),
    heroTextColor = Color(0xFF191814),
    heroMutedTextColor = Color(0xFF4F493F),
    heroDividerColor = Color(0x22191814),
    panelFill = Color(0xFFFDF9F0),
    panelBorder = Color(0x1F191814),
    cardFill = Color(0xFFFFFBF2),
    cardBorder = Color(0x18191814),
    chipFill = Color(0xFFE9E0D0),
    chipText = Color(0xFF433D35),
    badgeFill = Color(0xFFDCD4C5),
    badgeText = Color(0xFF26231E)
)

private val LiquidGlassSpec = OutflowThemeSpec(
    canvasBrush = Brush.verticalGradient(
        listOf(Color(0xFF07121B), Color(0xFF0A1623), Color(0xFF132B3A))
    ),
    heroBrush = Brush.linearGradient(
        listOf(Color(0xCC8FE7FF), Color(0x80215F80), Color(0xB3141E2B))
    ),
    heroTextColor = Color(0xFFF1FCFF),
    heroMutedTextColor = Color(0xFFD0EDF6),
    heroDividerColor = Color(0x33F1FCFF),
    panelFill = Color(0x7A13202A),
    panelBorder = Color(0x339FE7FF),
    cardFill = Color(0x70131E29),
    cardBorder = Color(0x2E9FE7FF),
    chipFill = Color(0x66334A59),
    chipText = Color(0xFFE7F7FF),
    badgeFill = Color(0x66274A60),
    badgeText = Color(0xFFAEEBFF)
)

val LocalOutflowThemeSpec = staticCompositionLocalOf { MidnightBlueSpec }

@Composable
fun outflowThemeSpec(): OutflowThemeSpec = LocalOutflowThemeSpec.current

@Composable
fun OutflowTheme(
    appTheme: AppTheme,
    content: @Composable () -> Unit
) {
    val colorScheme = when (appTheme) {
        AppTheme.MIDNIGHT_BLUE -> MidnightBlueScheme
        AppTheme.CLASSIC_MINIMALIST -> ClassicMinimalistScheme
        AppTheme.LIQUID_GLASS -> LiquidGlassScheme
    }
    val spec = when (appTheme) {
        AppTheme.MIDNIGHT_BLUE -> MidnightBlueSpec
        AppTheme.CLASSIC_MINIMALIST -> ClassicMinimalistSpec
        AppTheme.LIQUID_GLASS -> LiquidGlassSpec
    }

    CompositionLocalProvider(LocalOutflowThemeSpec provides spec) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
