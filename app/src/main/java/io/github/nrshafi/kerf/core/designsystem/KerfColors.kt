package io.github.nrshafi.kerf.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Immutable
data class KerfSemanticColors(
    val savings: Color,
    val savingsContainer: Color,
    val treemapDirectoryContainer: Color,
    val treemapDirectoryContent: Color,
    val treemapVideoContainer: Color,
    val treemapVideoContent: Color,
    val treemapImageContainer: Color,
    val treemapImageContent: Color,
    val treemapAudioContainer: Color,
    val treemapAudioContent: Color,
    val treemapArchiveContainer: Color,
    val treemapArchiveContent: Color,
    val treemapOtherContainer: Color,
    val treemapOtherContent: Color,
)

val LightKerfSemanticColors = KerfSemanticColors(
    savings = Color(0xFF146C2E),
    savingsContainer = Color(0xFFC8F5CE),
    treemapDirectoryContainer = Color(0xFF97F0FF),
    treemapDirectoryContent = Color(0xFF00353C),
    treemapVideoContainer = Color(0xFFD9E2FF),
    treemapVideoContent = Color(0xFF1A2848),
    treemapImageContainer = Color(0xFFCDE7EC),
    treemapImageContent = Color(0xFF173237),
    treemapAudioContainer = Color(0xFFFFDFC2),
    treemapAudioContent = Color(0xFF5D3404),
    treemapArchiveContainer = Color(0xFFFFDAD6),
    treemapArchiveContent = Color(0xFF691818),
    treemapOtherContainer = Color(0xFFDCE2E7),
    treemapOtherContent = Color(0xFF2B3236),
)

val DarkKerfSemanticColors = KerfSemanticColors(
    savings = Color(0xFF7DDA8B),
    savingsContainer = Color(0xFF0F3D1B),
    treemapDirectoryContainer = Color(0xFF004F58),
    treemapDirectoryContent = Color(0xFFBDF5FF),
    treemapVideoContainer = Color(0xFF3A4664),
    treemapVideoContent = Color(0xFFDCE5FF),
    treemapImageContainer = Color(0xFF334A4F),
    treemapImageContent = Color(0xFFCFE9EE),
    treemapAudioContainer = Color(0xFF693E12),
    treemapAudioContent = Color(0xFFFFDCBC),
    treemapArchiveContainer = Color(0xFF6E2727),
    treemapArchiveContent = Color(0xFFFFDAD6),
    treemapOtherContainer = Color(0xFF30373D),
    treemapOtherContent = Color(0xFFD5DCE1),
)

val OledKerfSemanticColors = DarkKerfSemanticColors.copy(
    treemapDirectoryContainer = Color(0xFF003B42),
    treemapOtherContainer = Color(0xFF1B2025),
)

val LocalKerfColors = staticCompositionLocalOf { LightKerfSemanticColors }

val KerfLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF97F0FF),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE7EC),
    onSecondaryContainer = Color(0xFF051F23),
    tertiary = Color(0xFF525E7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD9E2FF),
    onTertiaryContainer = Color(0xFF0E1B37),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF171C1F),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF171C1F),
    surfaceVariant = Color(0xFFDBE4E6),
    onSurfaceVariant = Color(0xFF40484C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F7),
    surfaceContainer = Color(0xFFECEFF3),
    surfaceContainerHigh = Color(0xFFE3E7ED),
    surfaceContainerHighest = Color(0xFFDCE1E7),
    outline = Color(0xFF6F797D),
    outlineVariant = Color(0xFFC0C8CC),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val KerfDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF4FD8EB),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF1C3438),
    secondaryContainer = Color(0xFF334B4F),
    onSecondaryContainer = Color(0xFFCDE7EC),
    tertiary = Color(0xFFBAC6EA),
    onTertiary = Color(0xFF24304D),
    tertiaryContainer = Color(0xFF3B4664),
    onTertiaryContainer = Color(0xFFD9E2FF),
    background = Color(0xFF101316),
    onBackground = Color(0xFFE1E6EA),
    surface = Color(0xFF101316),
    onSurface = Color(0xFFE1E6EA),
    surfaceVariant = Color(0xFF3F484B),
    onSurfaceVariant = Color(0xFFBFC8CC),
    surfaceContainerLowest = Color(0xFF0B0E11),
    surfaceContainerLow = Color(0xFF15191D),
    surfaceContainer = Color(0xFF1A1F24),
    surfaceContainerHigh = Color(0xFF232930),
    surfaceContainerHighest = Color(0xFF2E353C),
    outline = Color(0xFF899296),
    outlineVariant = Color(0xFF40484C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

fun ColorScheme.withOledBlack(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF050608),
    surfaceContainer = Color(0xFF0A0C0E),
    surfaceContainerHigh = Color(0xFF121519),
    surfaceContainerHighest = Color(0xFF1A1E24),
    onSurface = Color(0xFFF2F5F8),
    onBackground = Color(0xFFF2F5F8),
    onSurfaceVariant = Color(0xFF9DA7AC),
    outlineVariant = Color(0xFF242A2F),
)
