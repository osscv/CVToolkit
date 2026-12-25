package cv.toolkit.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import cv.toolkit.R

/** Plus Jakarta Sans (SIL OFL 1.1). Scripts it lacks fall back to the system font per glyph. */
val Jakarta = FontFamily(
    Font(R.font.jakarta_regular, FontWeight.Normal),
    Font(R.font.jakarta_medium, FontWeight.Medium),
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
)

private fun style(
    size: TextUnit,
    line: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    tracking: TextUnit = 0.sp,
) = TextStyle(
    fontFamily = Jakarta,
    fontWeight = weight,
    fontSize = size,
    lineHeight = line,
    letterSpacing = tracking,
)

val Typography = Typography(
    displayLarge = style(52.sp, 60.sp, FontWeight.SemiBold, (-1).sp),
    displayMedium = style(42.sp, 50.sp, FontWeight.SemiBold, (-0.8).sp),
    displaySmall = style(34.sp, 42.sp, FontWeight.SemiBold, (-0.6).sp),
    headlineLarge = style(28.sp, 36.sp, FontWeight.Bold, (-0.4).sp),
    headlineMedium = style(24.sp, 32.sp, FontWeight.Bold, (-0.3).sp),
    headlineSmall = style(21.sp, 28.sp, FontWeight.Bold, (-0.2).sp),
    titleLarge = style(19.sp, 26.sp, FontWeight.Bold, (-0.1).sp),
    titleMedium = style(16.sp, 22.sp, FontWeight.SemiBold),
    titleSmall = style(14.sp, 20.sp, FontWeight.SemiBold),
    bodyLarge = style(16.sp, 24.sp),
    bodyMedium = style(14.sp, 20.sp),
    bodySmall = style(12.sp, 17.sp),
    labelLarge = style(14.sp, 20.sp, FontWeight.SemiBold),
    labelMedium = style(12.sp, 16.sp, FontWeight.Medium),
    labelSmall = style(11.sp, 15.sp, FontWeight.Medium),
)

/** Figures that change in place: tabular digits, so live values do not jitter. */
object NumberText {
    private const val TABULAR = "tnum"
    val Hero = style(48.sp, 54.sp, FontWeight.SemiBold, (-1.2).sp).copy(fontFeatureSettings = TABULAR)
    val Large = style(28.sp, 34.sp, FontWeight.SemiBold, (-0.5).sp).copy(fontFeatureSettings = TABULAR)
    val Medium = style(18.sp, 24.sp, FontWeight.SemiBold, (-0.2).sp).copy(fontFeatureSettings = TABULAR)
    val Small = style(14.sp, 20.sp, FontWeight.SemiBold).copy(fontFeatureSettings = TABULAR)
}

/** Monospace, for things read character by character: addresses, hashes, code. */
object MonoText {
    val Body = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )
    val Label = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )
}
