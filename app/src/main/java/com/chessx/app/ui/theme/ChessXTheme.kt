package com.chessx.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ChessXBg = Color(0xFF070B14)
val ChessXSurface = Color(0xFF0F1626)
val ChessXSurfaceElevated = Color(0xFF172236)
val ChessXBorder = Color(0xFF23324D)
val ChessXGold = Color(0xFFE2B94B)
val ChessXEmerald = Color(0xFF22C55E)
val ChessXCrimson = Color(0xFFEF4444)
val ChessXTextPrimary = Color(0xFFF8FAFC)
val ChessXTextSecondary = Color(0xFF94A3B8)

private val DarkColors = darkColorScheme(
    primary = ChessXGold,
    onPrimary = Color(0xFF111827),
    secondary = ChessXEmerald,
    onSecondary = Color(0xFF052E16),
    background = ChessXBg,
    onBackground = ChessXTextPrimary,
    surface = ChessXSurface,
    onSurface = ChessXTextPrimary,
    surfaceVariant = ChessXSurfaceElevated,
    onSurfaceVariant = ChessXTextSecondary,
    error = ChessXCrimson,
    outline = ChessXBorder
)

@Composable
fun ChessXTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
