package io.github.mangis14.rjchecker.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// Zlta RegioJetu je akcent, nie pozadie vsetkeho - pouziva sa na hlavne
// tlacidla, vybrany prvok a hlavicku. Zvysok je pokojna neutralna paleta, aby
// farby stavov (volne / obsadene / pozor) boli citatelne na prvy pohlad.
val RjYellow = Color(0xFFFFDD00)
val RjInk = Color(0xFF1D1D1B)

/**
 * Semanticke farby nad ramec Material schemy - stavy miest a upozornenia.
 * Kazda ma "plnu" verziu (vypln miesta) a "jemnu" (pozadie stitku).
 */
@Immutable
data class RjPalette(
    /** tmava tema - podla nej sa vyberaju aj farby tagov tried */
    val dark: Boolean,
    val yellow: Color,
    val yellowSoft: Color,
    /** text a ikony na [yellowSoft] - v tmavej teme svetle */
    val onYellowSoft: Color,
    val onYellow: Color,
    val free: Color,
    val freeSoft: Color,
    val onFree: Color,
    val taken: Color,
    val takenSoft: Color,
    val onTaken: Color,
    val mine: Color,
    val onMine: Color,
    val later: Color,
    val laterSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val quietDot: Color,
    val kidsDot: Color,
    val hairline: Color,
)

private val LightPalette = RjPalette(
    dark = false,
    yellow = RjYellow,
    yellowSoft = Color(0xFFFFF5BF),
    onYellowSoft = RjInk,
    onYellow = RjInk,
    free = Color(0xFF1F9D55),
    freeSoft = Color(0xFFE2F4E8),
    onFree = Color.White,
    taken = Color(0xFFDEDED8),
    takenSoft = Color(0xFFEFEFEA),
    onTaken = Color(0xFF8A8A84),
    mine = RjInk,
    onMine = RjYellow,
    later = Color(0xFFF2B705),
    laterSoft = Color(0xFFFFF0C2),
    warn = Color(0xFFA35A00),
    warnSoft = Color(0xFFFFEFD9),
    danger = Color(0xFFC62828),
    dangerSoft = Color(0xFFFDE7E7),
    info = Color(0xFF1F5FA8),
    infoSoft = Color(0xFFE3EEFA),
    quietDot = Color(0xFF3B7DD8),
    kidsDot = Color(0xFFE07A1F),
    hairline = Color(0xFFE6E6E0),
)

private val DarkPalette = RjPalette(
    dark = true,
    yellow = RjYellow,
    yellowSoft = Color(0xFF3A3410),
    onYellowSoft = Color(0xFFFFF0A8),
    onYellow = RjInk,
    free = Color(0xFF34B36A),
    freeSoft = Color(0xFF173726),
    onFree = Color.White,
    taken = Color(0xFF3A3936),
    takenSoft = Color(0xFF2A2927),
    onTaken = Color(0xFF8F8D87),
    mine = RjYellow,
    onMine = RjInk,
    later = Color(0xFFE5AD00),
    laterSoft = Color(0xFF3B3110),
    warn = Color(0xFFFFB45C),
    warnSoft = Color(0xFF3A2A12),
    danger = Color(0xFFFF8A80),
    dangerSoft = Color(0xFF3D1C1C),
    info = Color(0xFF8DB8F0),
    infoSoft = Color(0xFF1B2A3D),
    quietDot = Color(0xFF6FA3F0),
    kidsDot = Color(0xFFFFA45C),
    hairline = Color(0xFF34322F),
)

val LocalRj = staticCompositionLocalOf { LightPalette }

/** Skratka: `Rj.colors.free` namiesto `LocalRj.current.free`. */
object Rj {
    val colors: RjPalette
        @Composable get() = LocalRj.current
}

private val LightColors = lightColorScheme(
    primary = RjYellow,
    onPrimary = RjInk,
    primaryContainer = Color(0xFFFFF5BF),
    onPrimaryContainer = RjInk,
    secondary = RjInk,
    onSecondary = Color.White,
    background = Color(0xFFF5F5F2),
    onBackground = RjInk,
    surface = Color.White,
    onSurface = RjInk,
    surfaceVariant = Color(0xFFF0F0EC),
    onSurfaceVariant = Color(0xFF65655F),
    surfaceContainerHighest = Color(0xFFEDEDE8),
    outline = Color(0xFFD5D5CE),
    outlineVariant = Color(0xFFE6E6E0),
    error = Color(0xFFC62828),
)

private val DarkColors = darkColorScheme(
    primary = RjYellow,
    onPrimary = RjInk,
    primaryContainer = Color(0xFF3A3410),
    onPrimaryContainer = Color(0xFFFFF5BF),
    secondary = RjYellow,
    onSecondary = RjInk,
    background = Color(0xFF121211),
    onBackground = Color(0xFFF1F1ED),
    surface = Color(0xFF1C1B1A),
    onSurface = Color(0xFFF1F1ED),
    surfaceVariant = Color(0xFF262523),
    onSurfaceVariant = Color(0xFFB3B1AA),
    surfaceContainerHighest = Color(0xFF2C2B29),
    outline = Color(0xFF44423F),
    outlineVariant = Color(0xFF34322F),
    error = Color(0xFFFF8A80),
)

private val RjTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
)

private val RjShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RjSeatTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            // hlavicka je zlta, takze ikony v stavovej liste musia byt tmave
            controller.isAppearanceLightStatusBars = true
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalRj provides if (dark) DarkPalette else LightPalette) {
        val colors = if (dark) DarkColors else LightColors
        MaterialTheme(colorScheme = colors, typography = RjTypography, shapes = RjShapes) {
            // text mimo karty (nadpisy sekcii na pozadi) musi mat farbu pozadia,
            // inak je v tmavej teme cierny na ciernom
            CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
        }
    }
}
