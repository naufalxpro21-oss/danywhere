package dev.computindo.danywhere.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = DanywhereColors.Primary,
    onPrimary = DanywhereColors.OnPrimary,
    secondary = DanywhereColors.AuroraCyan,
    onSecondary = DanywhereColors.OnAuroraCyan,
    tertiary = DanywhereColors.AuroraEmerald,
    onTertiary = DanywhereColors.OnAuroraEmerald,
    background = DanywhereColors.Background,
    onBackground = DanywhereColors.OnBackground,
    surface = DanywhereColors.Surface,
    onSurface = DanywhereColors.OnSurface,
    surfaceVariant = DanywhereColors.SurfaceContainer,
    onSurfaceVariant = DanywhereColors.OnSurfaceMuted,
    outline = DanywhereColors.Outline,
    error = DanywhereColors.Error,
    onError = DanywhereColors.OnError,
)

@Composable
fun DanywhereTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = DanywhereTypography,
        content = content,
    )
}
