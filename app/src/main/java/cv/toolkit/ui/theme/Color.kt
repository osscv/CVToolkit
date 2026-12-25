package cv.toolkit.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ─── Brand ──────────────────────────────────────────────────────────────────
// Taken from the logo: violet wordmark, gold wrench.
val Violet10 = Color(0xFF1C0B4B)
val Violet20 = Color(0xFF2F1A73)
val Violet30 = Color(0xFF4A2FA8)
val Violet40 = Color(0xFF6A45E0)
val Violet60 = Color(0xFF8B63F1)
val Violet80 = Color(0xFFC5B8FF)
val Violet90 = Color(0xFFE6DFFF)
val Violet95 = Color(0xFFF1EDFF)

val Gold20 = Color(0xFF3B2A00)
val Gold30 = Color(0xFF574000)
val Gold40 = Color(0xFF8A6100)
val Gold80 = Color(0xFFFFD84D)
val Gold90 = Color(0xFFFFEBB0)

// ─── Neutrals ───────────────────────────────────────────────────────────────
// Light: soft grey page, white cards. Dark: near-black page, raised charcoal cards.
val PageLight = Color(0xFFF5F5FA)
val CardLight = Color(0xFFFFFFFF)
val FieldLight = Color(0xFFEFEFF5)
val TrackLight = Color(0xFFE6E6EF)
val HairlineLight = Color(0xFFE8E8F0)
val OutlineLight = Color(0xFFB9B9C6)
val InkLight = Color(0xFF17161D)
val InkMutedLight = Color(0xFF5F5E6B)

val PageDark = Color(0xFF0B0B0E)
val CardDark = Color(0xFF17171C)
val CardHighDark = Color(0xFF1E1E24)
val FieldDark = Color(0xFF25252C)
val TrackDark = Color(0xFF2C2C35)
val HairlineDark = Color(0xFF2A2A32)
val OutlineDark = Color(0xFF55555F)
val InkDark = Color(0xFFF1F0F6)
val InkMutedDark = Color(0xFFA5A4B2)

// ─── Semantic latency tokens ────────────────────────────────────────────────
val LatencyExcellent = Color(0xFF16A34A) // < 50 ms
val LatencyGood      = Color(0xFF0891B2) // < 100 ms
val LatencyFair      = Color(0xFFD97706) // < 200 ms
val LatencyPoor      = Color(0xFFDC2626) // >= 200 ms
val LatencyUnknown   = Color(0xFF7A7988) // n/a

// ─── Chart series ───────────────────────────────────────────────────────────
// Fixed order; adjacent hues stay distinguishable with colour-vision deficiency
// on both card surfaces. Do not cycle: fold a 7th series into "Other".
val ChartPaletteLight = listOf(
    Color(0xFF6A4CE2), Color(0xFFF2A600), Color(0xFF00B894),
    Color(0xFFF47230), Color(0xFF257DE0), Color(0xFFEE7FAC),
)
val ChartPaletteDark = listOf(
    Color(0xFF9887EF), Color(0xFFD28E05), Color(0xFF00A888),
    Color(0xFFE76624), Color(0xFF338CED), Color(0xFFE24D8B),
)

/** Colours Material 3 has no slot for: status inks and chart series. */
@Immutable
data class ExtendedColors(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val chart: List<Color>,
    val headerTint: Color,
    val isDark: Boolean,
)

val LightExtendedColors = ExtendedColors(
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    danger = Color(0xFFC81E1E),
    info = Color(0xFF1D64D8),
    chart = ChartPaletteLight,
    headerTint = Color(0xFFDDD3FF),
    isDark = false,
)

val DarkExtendedColors = ExtendedColors(
    success = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFF8A80),
    info = Color(0xFF7DB2FF),
    chart = ChartPaletteDark,
    headerTint = Color(0xFF241A45),
    isDark = true,
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

/** `extendedColors.success` etc. — reads the current theme's status and chart colours. */
val extendedColors: ExtendedColors
    @Composable @ReadOnlyComposable get() = LocalExtendedColors.current
