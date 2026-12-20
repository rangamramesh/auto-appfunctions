package com.rangam.fahrtenbuch.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
    val Primary = Color(0xFF1F5FBF)
    val PrimaryContainer = Color(0xFFDCE8FF)
    val OnPrimaryContainer = Color(0xFF0B3A80)
    val Surface = Color(0xFFF7F9FC)
    val Card = Color(0xFFFFFFFF)
    val SurfaceContainer = Color(0xFFEDF1F7)
    val Outline = Color(0xFFD6DCE5)
    val OnSurface = Color(0xFF191C20)
    val OnSurfaceVariant = Color(0xFF5A6270)
    val PrivateContainer = Color(0xFFFCE7D6)
    val OnPrivateContainer = Color(0xFF8A4300)
    val CommuteContainer = Color(0xFFDDF3E6)
    val OnCommuteContainer = Color(0xFF14623D)

    /** Accent for anything done by an AI agent through AppFunctions. */
    val Agent = Color(0xFF6B3FD4)
    val AgentContainer = Color(0xFFEEE7FF)
    val Terminal = Color(0xFF0F1420)
    val TerminalText = Color(0xFFC9F7D6)
}

private val scheme =
    lightColorScheme(
        primary = AppColors.Primary,
        onPrimary = Color.White,
        primaryContainer = AppColors.PrimaryContainer,
        onPrimaryContainer = AppColors.OnPrimaryContainer,
        background = AppColors.Surface,
        surface = AppColors.Surface,
        surfaceContainer = AppColors.SurfaceContainer,
        onSurface = AppColors.OnSurface,
        onSurfaceVariant = AppColors.OnSurfaceVariant,
        outline = AppColors.Outline,
        tertiary = AppColors.Agent,
        tertiaryContainer = AppColors.AgentContainer,
    )

@Composable
fun FahrtenbuchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
