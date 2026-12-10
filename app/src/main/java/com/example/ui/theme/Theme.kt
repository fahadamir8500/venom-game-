package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ArenaColorScheme = darkColorScheme(
    primary = EmeraldViper,
    onPrimary = ArenaAbyss,
    primaryContainer = EmeraldDeep,
    onPrimaryContainer = TextPrimary,
    secondary = ElectricCyan,
    onSecondary = ArenaAbyss,
    secondaryContainer = CyberCyanContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = TrophyGold,
    onTertiary = ArenaAbyss,
    tertiaryContainer = GoldDeep,
    onTertiaryContainer = TextPrimary,
    background = ArenaAbyss,
    onBackground = TextPrimary,
    surface = ArenaSlate,
    onSurface = TextPrimary,
    surfaceVariant = ArenaCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = ArenaCardElevated,
    outline = OutlineSubtle,
    error = CrimsonDanger,
    onError = TextPrimary,
    errorContainer = DangerContainer,
    onErrorContainer = TextPrimary,
)

val ArenaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SnakeArenaTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = ArenaColorScheme,
        typography = SnakeArenaTypography,
        shapes = ArenaShapes,
        content = content,
    )
}
