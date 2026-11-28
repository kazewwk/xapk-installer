package io.github.kazewwk.xapkinstaller.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val light = lightColorScheme(
    primary = Color(0xFF1F5FD1), onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE4FF), onPrimaryContainer = Color(0xFF001849),
    secondary = Color(0xFF575E71), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE2F9), onSecondaryContainer = Color(0xFF141B2C),
    tertiary = Color(0xFF006B5E), onTertiary = Color.White,
    tertiaryContainer = Color(0xFF9EF2E0), onTertiaryContainer = Color(0xFF00201B),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF9F9FF), onBackground = Color(0xFF1A1B21),
    surface = Color(0xFFF9F9FF), onSurface = Color(0xFF1A1B21),
    surfaceVariant = Color(0xFFE2E2E9), onSurfaceVariant = Color(0xFF44464F),
    outline = Color(0xFF757780), outlineVariant = Color(0xFFC5C6D0),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F3FA),
    surfaceContainer = Color(0xFFEDEDF4), surfaceContainerHigh = Color(0xFFE8E7EF),
    surfaceContainerHighest = Color(0xFFE2E2E9),
)

private val dark = darkColorScheme(
    primary = Color(0xFFB3C5FF), onPrimary = Color(0xFF002B75),
    primaryContainer = Color(0xFF0E45A8), onPrimaryContainer = Color(0xFFDBE4FF),
    secondary = Color(0xFFC0C6DC), onSecondary = Color(0xFF293041),
    secondaryContainer = Color(0xFF404659), onSecondaryContainer = Color(0xFFDCE2F9),
    tertiary = Color(0xFF82D5C4), onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF005047), onTertiaryContainer = Color(0xFF9EF2E0),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF121318), onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF121318), onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44464F), onSurfaceVariant = Color(0xFFC5C6D0),
    outline = Color(0xFF8F9099), outlineVariant = Color(0xFF44464F),
    surfaceContainerLowest = Color(0xFF0C0E13), surfaceContainerLow = Color(0xFF1A1B21),
    surfaceContainer = Color(0xFF1E1F25), surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
)

data class WarningColors(val warning: Color, val container: Color, val onContainer: Color)

private val lightWarning = WarningColors(Color(0xFF7A5900), Color(0xFFFFDEA6), Color(0xFF261900))
private val darkWarning = WarningColors(Color(0xFFF5BF48), Color(0xFF5C4200), Color(0xFFFFDEA6))
val LocalWarningColors = staticCompositionLocalOf { lightWarning }
val CardShape = RoundedCornerShape(16.dp)

@Composable
fun InstallerTheme(
    dynamicColors: Boolean,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val palette = if (dynamicColors && Build.VERSION.SDK_INT >= 31) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (darkTheme) dark else light
    CompositionLocalProvider(LocalWarningColors provides if (darkTheme) darkWarning else lightWarning) {
        MaterialTheme(colorScheme = palette, shapes = Shapes(medium = CardShape), content = content)
    }
}
