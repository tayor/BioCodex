package app.biocodex.android.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class ClinicalStatusColors(
    val optimal: Color,
    val optimalContainer: Color,
    val normal: Color,
    val normalContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val critical: Color,
    val criticalContainer: Color
)

val LocalClinicalColors = staticCompositionLocalOf {
    ClinicalStatusColors(
        optimal = StatusOptimalLight,
        optimalContainer = StatusOptimalContainerLight,
        normal = StatusNormalLight,
        normalContainer = StatusNormalContainerLight,
        warning = StatusWarningLight,
        warningContainer = StatusWarningContainerLight,
        critical = StatusCriticalLight,
        criticalContainer = StatusCriticalContainerLight
    )
}

private val LightColorScheme = lightColorScheme(
    primary = ClinicalTealPrimary,
    onPrimary = ClinicalOnPrimary,
    primaryContainer = ClinicalPrimaryContainer,
    onPrimaryContainer = ClinicalOnPrimaryContainer,
    secondary = ClinicalSlateSecondary,
    onSecondary = ClinicalOnSecondary,
    secondaryContainer = ClinicalSecondaryContainer,
    onSecondaryContainer = ClinicalOnSecondaryContainer,
    tertiary = ClinicalIndigoTertiary,
    onTertiary = ClinicalOnTertiary,
    tertiaryContainer = ClinicalTertiaryContainer,
    onTertiaryContainer = ClinicalOnTertiaryContainer,
    background = ClinicalBackgroundLight,
    onBackground = ClinicalOnSurfaceLight,
    surface = ClinicalSurfaceLight,
    onSurface = ClinicalOnSurfaceLight,
    surfaceVariant = ClinicalSurfaceVariantLight,
    onSurfaceVariant = ClinicalOnSurfaceVariantLight,
    outline = ClinicalOutlineLight,
    outlineVariant = Color(0xFFD7E2E3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F9F8),
    surfaceContainer = Color(0xFFEEF4F3),
    surfaceContainerHigh = Color(0xFFE6EEED),
    surfaceContainerHighest = Color(0xFFDEE8E7),
    error = StatusCriticalLight,
    onError = Color.White,
    errorContainer = StatusCriticalContainerLight,
    onErrorContainer = Color(0xFF410002)
)

private val DarkColorScheme = darkColorScheme(
    primary = ClinicalTealDark,
    onPrimary = ClinicalOnPrimaryDark,
    primaryContainer = ClinicalPrimaryContainerDark,
    onPrimaryContainer = ClinicalOnPrimaryContainerDark,
    secondary = ClinicalSlateDark,
    onSecondary = ClinicalOnSecondaryDark,
    secondaryContainer = ClinicalSecondaryContainerDark,
    onSecondaryContainer = ClinicalOnSecondaryContainerDark,
    tertiary = ClinicalIndigoDark,
    onTertiary = ClinicalOnTertiaryDark,
    tertiaryContainer = ClinicalTertiaryContainerDark,
    onTertiaryContainer = ClinicalOnTertiaryContainerDark,
    background = ClinicalBackgroundDark,
    onBackground = ClinicalOnSurfaceDark,
    surface = ClinicalSurfaceDark,
    onSurface = ClinicalOnSurfaceDark,
    surfaceVariant = ClinicalSurfaceVariantDark,
    onSurfaceVariant = ClinicalOnSurfaceVariantDark,
    outline = ClinicalOutlineDark,
    outlineVariant = Color(0xFF243438),
    surfaceContainerLowest = Color(0xFF070C0E),
    surfaceContainerLow = Color(0xFF0F171A),
    surfaceContainer = Color(0xFF141F23),
    surfaceContainerHigh = Color(0xFF1B282C),
    surfaceContainerHighest = Color(0xFF233338),
    error = StatusCriticalDark,
    onError = Color(0xFF560A0A),
    errorContainer = StatusCriticalContainerDark,
    onErrorContainer = Color(0xFFFFDAD6)
)

val BioCodexShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BioCodexTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val clinicalColors = if (darkTheme) {
        ClinicalStatusColors(
            optimal = StatusOptimalDark,
            optimalContainer = StatusOptimalContainerDark,
            normal = StatusNormalDark,
            normalContainer = StatusNormalContainerDark,
            warning = StatusWarningDark,
            warningContainer = StatusWarningContainerDark,
            critical = StatusCriticalDark,
            criticalContainer = StatusCriticalContainerDark
        )
    } else {
        ClinicalStatusColors(
            optimal = StatusOptimalLight,
            optimalContainer = StatusOptimalContainerLight,
            normal = StatusNormalLight,
            normalContainer = StatusNormalContainerLight,
            warning = StatusWarningLight,
            warningContainer = StatusWarningContainerLight,
            critical = StatusCriticalLight,
            criticalContainer = StatusCriticalContainerLight
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalClinicalColors provides clinicalColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BioCodexTypography,
            shapes = BioCodexShapes,
            content = content
        )
    }
}
