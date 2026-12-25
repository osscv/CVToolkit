package cv.toolkit.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightScheme = lightColorScheme(
    primary = Violet40,
    onPrimary = Color.White,
    primaryContainer = Violet90,
    onPrimaryContainer = Violet10,
    inversePrimary = Violet80,

    secondary = Color(0xFF5B5670),
    onSecondary = Color.White,
    secondaryContainer = Violet95,
    onSecondaryContainer = Violet20,

    tertiary = Gold40,
    onTertiary = Color.White,
    tertiaryContainer = Gold90,
    onTertiaryContainer = Gold20,

    error = Color(0xFFC81E1E),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E1),
    onErrorContainer = Color(0xFF5C0A0A),

    background = PageLight,
    onBackground = InkLight,
    surface = CardLight,
    onSurface = InkLight,
    surfaceVariant = FieldLight,
    onSurfaceVariant = InkMutedLight,
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF2A2934),
    inverseOnSurface = Color(0xFFF4F3FA),

    // Dialogs, menus, sheets and the nav bar are all plain white surfaces.
    surfaceBright = CardLight,
    surfaceDim = TrackLight,
    surfaceContainerLowest = CardLight,
    surfaceContainerLow = CardLight,
    surfaceContainer = CardLight,
    surfaceContainerHigh = CardLight,
    surfaceContainerHighest = TrackLight,

    outline = OutlineLight,
    outlineVariant = HairlineLight,
    scrim = Color.Black,
)

private val DarkScheme = darkColorScheme(
    primary = Violet80,
    onPrimary = Violet10,
    primaryContainer = Violet20,
    onPrimaryContainer = Violet90,
    inversePrimary = Violet40,

    secondary = Color(0xFFC9C4DC),
    onSecondary = Color(0xFF2D2A3B),
    secondaryContainer = Color(0xFF2A2440),
    onSecondaryContainer = Violet90,

    tertiary = Gold80,
    onTertiary = Gold20,
    tertiaryContainer = Gold30,
    onTertiaryContainer = Gold90,

    error = Color(0xFFFF8A80),
    onError = Color(0xFF4A0505),
    errorContainer = Color(0xFF4A1515),
    onErrorContainer = Color(0xFFFFDAD6),

    background = PageDark,
    onBackground = InkDark,
    surface = CardDark,
    onSurface = InkDark,
    surfaceVariant = FieldDark,
    onSurfaceVariant = InkMutedDark,
    surfaceTint = Color.Transparent,
    inverseSurface = InkDark,
    inverseOnSurface = Color(0xFF1E1E24),

    surfaceBright = Color(0xFF34343E),
    surfaceDim = PageDark,
    surfaceContainerLowest = PageDark,
    surfaceContainerLow = CardDark,
    surfaceContainer = CardDark,
    surfaceContainerHigh = CardHighDark,
    surfaceContainerHighest = TrackDark,

    outline = OutlineDark,
    outlineVariant = HairlineDark,
    scrim = Color.Black,
)

@Composable
fun CVToolkitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val base = if (darkTheme) DarkScheme else LightScheme
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Take the accents from the wallpaper but keep our neutrals, so the page/card
        // hierarchy looks the same whichever palette is active.
        val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        base.copy(
            primary = dynamic.primary,
            onPrimary = dynamic.onPrimary,
            primaryContainer = dynamic.primaryContainer,
            onPrimaryContainer = dynamic.onPrimaryContainer,
            inversePrimary = dynamic.inversePrimary,
            secondary = dynamic.secondary,
            onSecondary = dynamic.onSecondary,
            secondaryContainer = dynamic.secondaryContainer,
            onSecondaryContainer = dynamic.onSecondaryContainer,
            tertiary = dynamic.tertiary,
            onTertiary = dynamic.onTertiary,
            tertiaryContainer = dynamic.tertiaryContainer,
            onTertiaryContainer = dynamic.onTertiaryContainer,
        )
    } else base

    val extended = (if (darkTheme) DarkExtendedColors else LightExtendedColors).let {
        if (dynamicColor) it.copy(headerTint = colorScheme.primaryContainer) else it
    }

    // Icon contrast for the transparent system bars set up by enableEdgeToEdge().
    val view = LocalView.current
    val window = view.context.findActivity()?.window
    if (!view.isInEditMode && window != null) {
        SideEffect {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalExtendedColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** Unwraps ContextWrappers; a composition's context is not always the Activity itself. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
