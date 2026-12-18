package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ParlorDarkColorScheme = darkColorScheme(
    primary = BrassGold,
    onPrimary = ParlorEspresso,
    primaryContainer = BrassGoldContainer,
    onPrimaryContainer = BrassGoldBright,
    secondary = EmeraldBaizeLight,
    onSecondary = EmeraldBaizeDeep,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = EmeraldBaizeLight,
    tertiary = CrimsonVelvet,
    onTertiary = WarmIvory,
    tertiaryContainer = CrimsonContainer,
    onTertiaryContainer = Color(0xFFFFDAD6),
    background = ParlorEspresso,
    onBackground = WarmIvory,
    surface = ParlorMahogany,
    onSurface = WarmIvory,
    surfaceVariant = ParlorWalnutSurface,
    onSurfaceVariant = WarmSand,
    surfaceContainerLowest = ParlorEspresso,
    surfaceContainerLow = ParlorMahogany,
    surfaceContainer = ParlorWalnutSurface,
    surfaceContainerHigh = ParlorWalnutHigh,
    surfaceContainerHighest = ParlorWalnutHighest,
    outline = BrassOutline,
    outlineVariant = BrassOutlineSubtle
)

private val ParlorLightColorScheme = lightColorScheme(
    primary = AntiqueGold,
    onPrimary = StudyCream,
    primaryContainer = AntiqueGoldContainer,
    onPrimaryContainer = StudyInk,
    secondary = StudyEmerald,
    onSecondary = StudyCream,
    secondaryContainer = StudyEmeraldContainer,
    onSecondaryContainer = StudyEmerald,
    tertiary = StudyCrimson,
    onTertiary = StudyCream,
    tertiaryContainer = StudyCrimsonContainer,
    onTertiaryContainer = StudyCrimson,
    background = StudyParchment,
    onBackground = StudyInk,
    surface = StudyCream,
    onSurface = StudyInk,
    surfaceVariant = StudySandSurface,
    onSurfaceVariant = StudyMutedInk,
    surfaceContainerLowest = StudyCream,
    surfaceContainerLow = StudyParchment,
    surfaceContainer = StudySandSurface,
    surfaceContainerHigh = StudySandHigh,
    surfaceContainerHighest = Color(0xFFD9C9AC),
    outline = Color(0xFF9C8972),
    outlineVariant = Color(0xFFD4C5AE)
)

val ParlorShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class TableFinishPalette(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val feltTop: Color,
    val feltBottom: Color,
    val frameOuter: Color,
    val frameInner: Color,
    val brassTrim: Color,
    val reversiCellLight: Color,
    val reversiCellDark: Color,
    val connectFrame: Color,
    val connectFrameDark: Color
)

val EmeraldBaizeTable = TableFinishPalette(
    id = "emerald",
    displayName = "Emerald Baize",
    subtitle = "Classic Hoyle club green",
    feltTop = Color(0xFF1F573C),
    feltBottom = Color(0xFF123424),
    frameOuter = Color(0xFF3E2415),
    frameInner = Color(0xFF613A22),
    brassTrim = Color(0xFFD8AB4E),
    reversiCellLight = Color(0xFF236646),
    reversiCellDark = Color(0xFF1A5237),
    connectFrame = Color(0xFF1F4D78),
    connectFrameDark = Color(0xFF143554)
)

val CrimsonParlorTable = TableFinishPalette(
    id = "crimson",
    displayName = "Crimson Velvet",
    subtitle = "Grand Victorian drawing room",
    feltTop = Color(0xFF6A2328),
    feltBottom = Color(0xFF421417),
    frameOuter = Color(0xFF361E14),
    frameInner = Color(0xFF593424),
    brassTrim = Color(0xFFE5BC66),
    reversiCellLight = Color(0xFF6E252B),
    reversiCellDark = Color(0xFF561B20),
    connectFrame = Color(0xFF6B2228),
    connectFrameDark = Color(0xFF471418)
)

val AdmiraltyNavyTable = TableFinishPalette(
    id = "navy",
    displayName = "Admiralty Navy",
    subtitle = "Captain's cabin table",
    feltTop = Color(0xFF1F3C59),
    feltBottom = Color(0xFF12263B),
    frameOuter = Color(0xFF332318),
    frameInner = Color(0xFF563B27),
    brassTrim = Color(0xFFE0B65B),
    reversiCellLight = Color(0xFF244769),
    reversiCellDark = Color(0xFF1B3752),
    connectFrame = Color(0xFF1E3E5C),
    connectFrameDark = Color(0xFF12273B)
)

val WalnutStudyTable = TableFinishPalette(
    id = "walnut",
    displayName = "Walnut Study",
    subtitle = "Warm hand-oiled library oak",
    feltTop = Color(0xFF4A3525),
    feltBottom = Color(0xFF2D1F15),
    frameOuter = Color(0xFF2D1B10),
    frameInner = Color(0xFF523522),
    brassTrim = Color(0xFFDCA949),
    reversiCellLight = Color(0xFF543C29),
    reversiCellDark = Color(0xFF422E1F),
    connectFrame = Color(0xFF5C3A21),
    connectFrameDark = Color(0xFF3B2413)
)

val AllTableFinishes = listOf(
    EmeraldBaizeTable,
    CrimsonParlorTable,
    AdmiraltyNavyTable,
    WalnutStudyTable
)

val LocalTableFinish = staticCompositionLocalOf { EmeraldBaizeTable }

@Composable
fun ParlorClassicsTheme(
    darkTheme: Boolean = true,
    tableFinish: TableFinishPalette = EmeraldBaizeTable,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ParlorDarkColorScheme else ParlorLightColorScheme

    CompositionLocalProvider(LocalTableFinish provides tableFinish) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ParlorTypography,
            shapes = ParlorShapes,
            content = content
        )
    }
}
