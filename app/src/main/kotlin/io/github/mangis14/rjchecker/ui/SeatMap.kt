package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import io.github.mangis14.rjchecker.core.CoachMap
import io.github.mangis14.rjchecker.core.SeatFlag

/** Ako ma miesto na mape vyzerat. */
enum class SeatLook {
    FREE,

    /** volne, ale sused je obsadeny - pokoj neprinesie */
    FREE_SOFT,
    TAKEN,

    /** vlastne miesto */
    MINE,

    /** najpokojnejsie miesto vlaku - zelene s vyraznym okrajom */
    BEST,

    /** obsadene, ale cestou sa uvolni */
    FREES_LATER,

    /** mimo vyrezu - napr. miesto, ktore nas nezaujima */
    MUTED,
}

@Composable
private fun lookColors(look: SeatLook): Pair<Color, Color> = when (look) {
    SeatLook.FREE, SeatLook.BEST -> Rj.colors.free to Rj.colors.onFree
    SeatLook.FREE_SOFT -> Rj.colors.freeSoft to Rj.colors.free
    SeatLook.TAKEN -> Rj.colors.taken to Rj.colors.onTaken
    SeatLook.MINE -> Rj.colors.mine to Rj.colors.onMine
    SeatLook.FREES_LATER -> Rj.colors.later to RjInk
    SeatLook.MUTED -> Rj.colors.takenSoft to Rj.colors.onTaken.copy(alpha = 0.6f)
}

/** Jedno miesto - stvorcek s cislom a pripadne bodkou priznaku (tiche / detske). */
@Composable
fun SeatCellView(
    seat: Int,
    look: SeatLook,
    size: Dp,
    flags: Set<SeatFlag> = emptySet(),
    onClick: (() -> Unit)? = null,
) {
    val (bg, fg) = lookColors(look)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(bg)
            .let { if (look == SeatLook.BEST) it.border(3.dp, RjYellow, RoundedCornerShape(size * 0.22f)) else it }
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$seat",
            color = fg,
            fontSize = if (size < 36.dp) 11.sp else 13.sp,
            fontWeight = if (look == SeatLook.TAKEN || look == SeatLook.MUTED) FontWeight.Medium else FontWeight.Bold,
        )
        val dot = when {
            SeatFlag.QUIET in flags -> Rj.colors.quietDot
            SeatFlag.CHILDREN in flags -> Rj.colors.kidsDot
            else -> null
        }
        if (dot != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dot)
                    .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape),
            )
        }
    }
}

/**
 * Mapa vozna - miesta rozlozene tak, ako su vo vozni: s ulickou a medzerou
 * medzi kupe / stolikmi. Velkost policka sa prisposobi sirke obrazovky.
 *
 * @param look vzhlad miesta podla cisla
 * @param onSeat klepnutie na miesto; null = mapa len na citanie
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeatMap(
    map: CoachMap,
    look: (Int) -> SeatLook,
    modifier: Modifier = Modifier,
    flags: (Int) -> Set<SeatFlag> = { emptySet() },
    onSeat: ((Int) -> Unit)? = null,
    maxCell: Dp = 46.dp,
    framed: Boolean = true,
) {
    val grid = remember(map) { map.cells.associateBy { it.row to it.column } }
    val gap = 6.dp
    val bodyShape = RoundedCornerShape(26.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = bodyShape,
        color = if (framed) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (framed) BorderStroke(1.dp, Rj.colors.hairline) else null,
    ) {
        BoxWithConstraints(Modifier.padding(if (framed) 14.dp else 0.dp), contentAlignment = Alignment.TopCenter) {
            val aisleWidth = if (map.aisleAfterColumn != null) 0.8f else 0f
            val columns = map.columnCount.coerceAtLeast(1)
            val fit = (maxWidth - gap * (columns - 1)) / (columns + aisleWidth)
            val cell = min(maxCell, fit)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                for (r in 0 until map.rowCount) {
                    if (r > 0) {
                        val newGroup = map.hasBays && map.rowGroup[r] != map.rowGroup[r - 1]
                        Spacer(Modifier.height(if (newGroup) gap * 2.5f else gap))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0 until columns) {
                            val cellSeat = grid[r to c]
                            if (cellSeat != null) {
                                SeatCellView(
                                    seat = cellSeat.seat,
                                    look = look(cellSeat.seat),
                                    size = cell,
                                    flags = flags(cellSeat.seat),
                                    onClick = onSeat?.let { { it(cellSeat.seat) } },
                                )
                            } else {
                                Spacer(Modifier.size(cell))
                            }
                            if (c == map.aisleAfterColumn) Spacer(Modifier.width(cell * aisleWidth))
                        }
                    }
                }
                if (map.unplaced.isNotEmpty()) {
                    Text(
                        "Ďalšie miesta",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                        map.unplaced.forEach { seat ->
                            SeatCellView(seat, look(seat), cell, flags(seat), onSeat?.let { { it(seat) } })
                        }
                    }
                }
            }
        }
    }
}

/** Nahradna mriezka, ked sa layout vozna neda precitat - aspon cisla miest. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeatGridFallback(
    seats: List<Int>,
    look: (Int) -> SeatLook,
    flags: (Int) -> Set<SeatFlag> = { emptySet() },
    onSeat: ((Int) -> Unit)? = null,
) {
    RjCard {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            seats.sorted().forEach { seat ->
                SeatCellView(seat, look(seat), 44.dp, flags(seat), onSeat?.let { { it(seat) } })
            }
        }
    }
}

/** Legenda farieb mapy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeatLegend(items: List<Pair<SeatLook, String>>, showFlags: Boolean = false) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { (look, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (bg, _) = lookColors(look)
                Box(
                    Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(bg)
                        .let { if (look == SeatLook.BEST) it.border(2.dp, RjYellow, RoundedCornerShape(4.dp)) else it },
                )
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (showFlags) {
            LegendDot(Rj.colors.quietDot, "tiché kupé")
            LegendDot(Rj.colors.kidsDot, "detské kupé")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
