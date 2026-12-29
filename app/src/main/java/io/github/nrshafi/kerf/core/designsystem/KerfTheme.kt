package io.github.nrshafi.kerf.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun KerfTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColorEnabled: Boolean = true,
    oledBlackEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val baseScheme = when {
        dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> KerfDarkColorScheme
        else -> KerfLightColorScheme
    }

    val colorScheme = if (isDark && oledBlackEnabled) {
        baseScheme.withOledBlack()
    } else {
        baseScheme
    }

    val semanticColors = when {
        isDark && oledBlackEnabled -> OledKerfSemanticColors
        isDark -> DarkKerfSemanticColors
        else -> LightKerfSemanticColors
    }

    CompositionLocalProvider(
        LocalKerfColors provides semanticColors,
        LocalKerfTypography provides KerfExtraTypography(),
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = KerfShapes,
            typography = KerfTypography,
            content = content,
        )
    }
}
