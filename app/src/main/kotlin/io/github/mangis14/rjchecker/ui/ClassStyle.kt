package io.github.mangis14.rjchecker.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.mangis14.rjchecker.core.SeatClassNames

/**
 * Vizualny styl triedy - farba a nazov tagu.
 *
 * Cim vyssi komfort, tym teplejsia a sytejsia farba: Low cost neutralna siva,
 * Standard pokojna modra, Relax zelena, Business zlata, lozka nocna fialova.
 * Nazov ide z [SeatClassNames], aby bol rovnaky v UI aj v notifikaciach.
 */
data class ClassStyle(
    val label: String,
    val background: Color,
    val foreground: Color,
    /** plna farba - prúžok nad vozňom v zlozeni vlaku */
    val accent: Color,
)

@Composable
fun classStyle(key: String, apiTitle: String? = null): ClassStyle {
    // tema appky, nie systemu - nech tag sedi s pozadim aj pri vynutenej teme
    val dark = Rj.colors.dark
    val label = SeatClassNames.label(key, apiTitle)
    fun s(bgLight: Long, fgLight: Long, bgDark: Long, fgDark: Long, accent: Long) =
        if (dark) ClassStyle(label, Color(bgDark), Color(fgDark), Color(accent))
        else ClassStyle(label, Color(bgLight), Color(fgLight), Color(accent))
    return when (SeatClassNames.tier(key)) {
        SeatClassNames.Tier.LOW_COST -> s(0xFFE7E7E2, 0xFF4A4A44, 0xFF34332F, 0xFFD4D3CC, 0xFF9C9B94)
        SeatClassNames.Tier.STANDARD -> s(0xFFDCE8F7, 0xFF1B3F66, 0xFF1D2C40, 0xFFB5CEEE, 0xFF4A86C8)
        SeatClassNames.Tier.RELAX -> s(0xFFDDF1E2, 0xFF185A2F, 0xFF1A3423, 0xFFAEE2BF, 0xFF2FA35A)
        SeatClassNames.Tier.BUSINESS -> s(0xFFF6E7B8, 0xFF5E4406, 0xFF3A3013, 0xFFF0D58A, 0xFFD3A21A)
        SeatClassNames.Tier.SLEEPER -> s(0xFFE2DFF3, 0xFF342D66, 0xFF26233D, 0xFFC9C3F0, 0xFF6B5FC4)
        SeatClassNames.Tier.OTHER -> s(0xFFE8E8E3, 0xFF4A4A45, 0xFF2F2E2B, 0xFFCFCEC7, 0xFF8E8D86)
    }
}
