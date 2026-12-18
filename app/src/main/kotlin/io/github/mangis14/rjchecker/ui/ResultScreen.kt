package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mangis14.rjchecker.core.Confidence
import io.github.mangis14.rjchecker.core.NeighbourInfo
import io.github.mangis14.rjchecker.core.RouteStatus
import io.github.mangis14.rjchecker.core.SeatAnalysis
import io.github.mangis14.rjchecker.core.SeatFlag
import io.github.mangis14.rjchecker.core.SeatKind
import io.github.mangis14.rjchecker.core.SeatPick

fun relationLabel(relation: String): String = when (relation) {
    "vedla" -> "vedľa"
    else -> relation
}

fun flagLabel(flag: SeatFlag): String = when (flag) {
    SeatFlag.TABLE -> "pri stolíku"
    SeatFlag.QUIET -> "tiché kupé"
    SeatFlag.CHILDREN -> "detské kupé"
    SeatFlag.WOMEN_ONLY -> "len ženy"
}

fun kindLabel(kind: SeatKind, baySize: Int, confidence: Confidence): String? {
    if (confidence == Confidence.UNCERTAIN) return null
    return when (kind) {
        SeatKind.SINGLE -> "samostatné miesto"
        SeatKind.PAIR -> "dvojica"
        SeatKind.TABLE_QUAD -> "štvorica pri stolíku"
        SeatKind.COMPARTMENT -> "kupé pre $baySize"
        SeatKind.UNKNOWN -> null
    }
}

private fun lookOf(n: NeighbourInfo): SeatLook = when {
    n.freeWholeWay -> SeatLook.FREE
    n.freesAt != null -> SeatLook.FREES_LATER
    else -> SeatLook.TAKEN
}

@Composable
fun ResultScreen(state: UiState, actions: UiActions) {
    val analysis = state.analysis
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        RjTopBar(
            title = "Tvoje miesto",
            subtitle = state.train?.let { "${shortDate(state.date)} ${it.departure} · ${shortStation(state.from?.name.orEmpty())} → ${shortStation(state.to?.name.orEmpty())}" },
            onBack = actions::back,
        )
        LoadingStrip(state.busy && analysis == null, state.progress)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { item { ErrorBanner(it, actions) } }
            if (analysis == null) {
                if (!state.busy && state.error == null) {
                    item { EmptyState(RjIcons.Seat, "Miesto sa nenašlo", "Vo vlaku také miesto nie je – súprava sa mohla zmeniť.") }
                }
            } else {
                item { SeatHero(analysis, state) }
                if (analysis.confidence == Confidence.UNCERTAIN) {
                    item {
                        Banner(
                            BannerKind.WARN,
                            "Susedstvo je odhad",
                            "Rozloženie tohto vozňa sa nedá prečítať spoľahlivo, preto ukazujem viac možných susedov.",
                            icon = Icons.Default.Info,
                        )
                    }
                }
                state.routeStatus?.takeIf { it.hasAnything }?.let { item { StatusCard(it) } }
                item { NeighbourhoodCard(analysis, state) }
                if (state.recommendations.isNotEmpty()) {
                    item { SectionTitle("Pokojnejšie miesta v tejto triede") }
                    items(state.recommendations, key = { "${it.coach}-${it.seat}" }) { pick ->
                        PickCard(pick) { actions.jumpToSeat(pick.coach, pick.seat) }
                    }
                }
            }
        }
        if (analysis != null) {
            BottomBar {
                PrimaryButton(
                    text = if (state.watchingCurrentSeat) "Sledujem · zrušiť" else "Sledovať toto miesto",
                    icon = if (state.watchingCurrentSeat) RjIcons.BellRinging else RjIcons.BellOutline,
                    onClick = actions::toggleWatching,
                    inverted = state.watchingCurrentSeat,
                )
                Text(
                    if (state.watchingCurrentSeat) {
                        "Dám vedieť, keď sa vedľa teba uvoľní alebo obsadí miesto, alebo sa vyprázdni celý oddiel."
                    } else {
                        "Kontrolujem na pozadí a pošlem upozornenie, keď sa okolo teba niečo zmení."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** Spodna lista s hlavnym tlacidlom - ostava viditelna pri rolovani. */
@Composable
fun BottomBar(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = ScreenPadding, vertical = 12.dp)) {
            content()
        }
    }
}

val RouteStatus.hasAnything: Boolean
    get() = delay != null || departurePlatform != null || arrivalPlatform != null || hasNotices

@Composable
fun StatusCard(status: RouteStatus) {
    RjCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(RjIcons.Train, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Stav spoja", style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            status.delay?.let { StatusLine("Meškanie", it, Rj.colors.warn) }
            status.departurePlatform?.let { StatusLine("Nástupište pri odchode", it) }
            status.arrivalPlatform?.let { StatusLine("Nástupište v cieli", it) }
            status.notices.forEach { notice ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Warning, null, tint = Rj.colors.warn, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(notice, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeatHero(analysis: SeatAnalysis, state: UiState) {
    val vehicle = state.quickSection?.vehicle(analysis.coach)
    val freeAround = analysis.neighbours.count { it.freeWholeWay }
    RjCard(color = Rj.colors.yellowSoft, border = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Vozeň ${analysis.coach}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Miesto ${analysis.seat}", style = MaterialTheme.typography.headlineMedium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (analysis.neighbours.isEmpty()) "—" else "$freeAround / ${analysis.neighbours.size}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (freeAround > 0) Rj.colors.free else MaterialTheme.colorScheme.onSurface,
                )
                Text("voľné okolo teba", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            vehicle?.seatClasses?.forEach { ClassTag(it, state.seatClassTitles[it]) }
            if (analysis.bay.size > 1) {
                Pill(
                    if (analysis.bay.size >= 5) "kupé ${analysis.bay.first()}–${analysis.bay.last()}" else "oddiel ${analysis.bay.joinToString(", ")}",
                    MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface,
                )
            }
            Pill("vo vozni ${analysis.freeInCoach} z ${analysis.coachTotal} voľných", MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeighbourhoodCard(analysis: SeatAnalysis, state: UiState) {
    RjCard {
        Text("Kto je okolo teba", style = MaterialTheme.typography.titleMedium)
        Text(
            if (state.fullScanDone) {
                "Obsadenosť platí pre celý úsek – voľné miesto ti už nikto cestou nezoberie."
            } else {
                val p = state.scanProgress
                "Zisťujem, kde kto vystupuje…" + (p?.let { " ${it.first}/${it.second} zastávok" } ?: "")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )

        // mini mapa oddielu - rovnake rozlozenie ako vo vozni
        val map = state.coachMaps[analysis.coach]?.subMap(analysis.bay.toSet())
        if (map != null && map.cells.size == analysis.bay.size && analysis.bay.size > 1) {
            val byseat = analysis.neighbours.associateBy { it.seat }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SeatMap(
                    map = map,
                    look = { seat -> if (seat == analysis.seat) SeatLook.MINE else byseat[seat]?.let(::lookOf) ?: SeatLook.MUTED },
                    maxCell = 52.dp,
                    framed = false,
                    modifier = Modifier.widthIn(max = 280.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            SeatLegend(
                listOf(
                    SeatLook.MINE to "ty",
                    SeatLook.FREE to "voľné",
                    SeatLook.FREES_LATER to "uvoľní sa cestou",
                    SeatLook.TAKEN to "obsadené",
                ),
            )
        }

        if (analysis.neighbours.isEmpty()) {
            Text(
                "Nikto vedľa teba nesedí – je to samostatné miesto.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        analysis.neighbours.forEachIndexed { i, n ->
            if (i == 0) Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = Rj.colors.hairline)
            NeighbourRow(n, state.fullScanDone)
        }
    }
}

@Composable
private fun NeighbourRow(n: NeighbourInfo, fullScanDone: Boolean) {
    val freesAt = n.freesAt
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SeatCellView(n.seat, lookOf(n), 38.dp, n.flags)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    n.freeWholeWay -> "Voľné celú cestu"
                    freesAt != null -> "Uvoľní sa v ${freesAt.stationName}"
                    fullScanDone -> "Obsadené celú cestu"
                    else -> "Obsadené"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                listOfNotNull(
                    relationLabel(n.relation),
                    freesAt?.departure?.let { "odchod $it" },
                    n.flags.takeIf { it.isNotEmpty() }?.joinToString(", ") { flagLabel(it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PickCard(pick: SeatPick, onClick: () -> Unit) {
    val emptyFrom = pick.emptyFrom
    RjCard(onClick = onClick, contentPadding = PaddingValues(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SeatCellView(pick.seat, if (pick.takenNeighbours.isEmpty()) SeatLook.FREE else SeatLook.FREE_SOFT, 42.dp, pick.flags)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Vozeň ${pick.coach} · miesto ${pick.seat}", style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(
                        kindLabel(pick.kind, pick.bay.size, pick.confidence),
                        when {
                            pick.takenNeighbours.isEmpty() -> "celé voľné celú cestu"
                            emptyFrom != null -> "prázdne od ${emptyFrom.stationName} (${emptyFrom.departure})"
                            else -> "voľné ${pick.freeNeighbours.size} z ${pick.bay.size - 1} okolo"
                        },
                        pick.flags.takeIf { it.isNotEmpty() }?.joinToString(", ") { flagLabel(it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
