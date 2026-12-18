package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mangis14.rjchecker.core.SeatFlag
import io.github.mangis14.rjchecker.core.Vehicle

@Composable
fun SeatsScreen(state: UiState, actions: UiActions) {
    val section = state.quickSection
    val vehicles = section?.vehicles?.sortedBy { it.number }.orEmpty()
    val selected = vehicles.firstOrNull { it.number == state.coach } ?: vehicles.firstOrNull()

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        RjTopBar(
            title = "Vyber vozeň a miesto",
            subtitle = state.train?.let { "${shortDate(state.date)} ${it.departure} · ${shortStation(state.from?.name.orEmpty())} → ${shortStation(state.to?.name.orEmpty())}" },
            onBack = actions::back,
        )
        LoadingStrip(state.busy, state.progress)

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { item { Box(Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp)) { ErrorBanner(it, actions) } } }

            if (vehicles.isNotEmpty()) {
                item {
                    Text(
                        "ZLOŽENIE VLAKU",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = ScreenPadding, top = 14.dp, bottom = 6.dp),
                    )
                    val listState = rememberLazyListState()
                    LaunchedEffect(selected?.number) {
                        val index = vehicles.indexOfFirst { it.number == selected?.number }
                        if (index > 0) listState.animateScrollToItem((index - 1).coerceAtLeast(0))
                    }
                    LazyRow(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = ScreenPadding),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(vehicles, key = { it.number }) { v ->
                            CoachChip(v, v.number == selected?.number, state) { actions.selectCoach(v.number) }
                        }
                    }
                }
            }

            if (selected != null) {
                item { CoachHeader(selected, state, actions) }
                item {
                    Column(Modifier.padding(horizontal = ScreenPadding)) {
                        SeatLegend(
                            listOf(SeatLook.FREE to "voľné", SeatLook.TAKEN to "obsadené") +
                                if (state.highlightSeat?.first == selected.number) listOf(SeatLook.BEST to "najpokojnejšie") else emptyList(),
                            showFlags = selected.decks.first().seats.any { SeatFlag.QUIET in it.flags || SeatFlag.CHILDREN in it.flags },
                        )
                        Text(
                            "Máš už lístok? Klepni na svoje miesto – aj keď je obsadené.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                item {
                    Box(Modifier.padding(horizontal = ScreenPadding)) {
                        CoachSeats(selected, state, actions)
                    }
                }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }

    state.pendingOccupiedSeat?.let { seat ->
        AlertDialog(
            onDismissRequest = actions::dismissOccupiedSeat,
            title = { Text("Miesto $seat je obsadené") },
            text = {
                Text(
                    "Je to tvoje kúpené miesto? Ukážem, kto sedí okolo teba a na ktorej stanici sa susedné miesta uvoľnia.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = actions::confirmOccupiedSeat) {
                    Text("Áno, je moje", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
            },
            dismissButton = { TextButton(onClick = actions::dismissOccupiedSeat) { Text("Zrušiť") } },
        )
    }
}

/** Vozen v zlozeni vlaku: prúžok farby triedy, cislo a pocet volnych miest. */
@Composable
private fun CoachChip(vehicle: Vehicle, selected: Boolean, state: UiState, onClick: () -> Unit) {
    val deck = vehicle.decks.first()
    val free = deck.seats.count { it.free }
    val accent = vehicle.seatClasses.firstOrNull()?.let { classStyle(it, state.seatClassTitles[it]).accent }
        ?: MaterialTheme.colorScheme.outline
    Surface(
        modifier = Modifier.width(62.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) RjYellow else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) RjInk else Rj.colors.hairline),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(5.dp).background(accent))
            Text(
                "${vehicle.number}",
                style = MaterialTheme.typography.titleLarge,
                color = if (selected) RjInk else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                if (free == 0) "plno" else "$free voľ.",
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    selected -> RjInk
                    free == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> Rj.colors.free
                },
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoachHeader(vehicle: Vehicle, state: UiState, actions: UiActions) {
    val deck = vehicle.decks.first()
    val free = deck.seats.count { it.free }
    RjCard(Modifier.padding(horizontal = ScreenPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Vozeň ${vehicle.number}", style = MaterialTheme.typography.titleLarge)
                val standard = vehicle.standard?.let { state.vehicleStandards[it]?.name }
                Text(
                    listOfNotNull(deck.name.takeIf { it.isNotBlank() }, standard).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "$free",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (free > 0) Rj.colors.free else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("voľných z ${deck.seats.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            vehicle.seatClasses.forEach { key ->
                ClassTag(key, state.seatClassTitles[key], onClick = { actions.showClassInfo(key) })
            }
            if (vehicle.cateringEnabled) {
                Pill("občerstvenie na miesto", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, icon = RjIcons.Restaurant)
            }
            if (vehicle.seatClasses.isNotEmpty()) {
                Pill(
                    "čo je to?",
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    icon = Icons.Default.Info,
                    onClick = { actions.showClassInfo(vehicle.seatClasses.first()) },
                )
            }
        }
    }
}

@Composable
private fun CoachSeats(vehicle: Vehicle, state: UiState, actions: UiActions) {
    val deck = vehicle.decks.first()
    val best = state.highlightSeat?.takeIf { it.first == vehicle.number }?.second
    val look: (Int) -> SeatLook = { seat ->
        val s = deck.seat(seat)
        when {
            seat == best -> SeatLook.BEST
            s?.free == true -> SeatLook.FREE
            else -> SeatLook.TAKEN
        }
    }
    val flags: (Int) -> Set<SeatFlag> = { deck.seat(it)?.flags ?: emptySet() }
    val onSeat: (Int) -> Unit = { seat ->
        if (deck.seat(seat)?.free == true) actions.selectSeat(seat) else actions.askAboutOccupiedSeat(seat)
    }

    // chybajuci kluc = mapa sa este nacitava; null = layout sa neda precitat
    if (!state.coachMaps.containsKey(vehicle.number)) {
        RjCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text("Kreslím rozloženie vozňa…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    val map = state.coachMaps[vehicle.number]
    if (map == null || map.cells.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Rozloženie tohto vozňa sa nedá nakresliť – miesta sú zoradené podľa čísla.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SeatGridFallback(deck.seats.map { it.index }, look, flags, onSeat)
        }
    } else {
        SeatMap(map, look, flags = flags, onSeat = onSeat)
    }
}

/** Dialog s popisom triedy z /consts/seatClasses. */
@Composable
fun ClassInfoDialog(state: UiState, actions: UiActions) {
    val key = state.classInfoShown ?: return
    val info = state.classInfo[key]
    AlertDialog(
        onDismissRequest = actions::dismissClassInfo,
        icon = { ClassTag(key, info?.title) },
        title = { Text(info?.title ?: classStyle(key).label, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                info?.shortDescription?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    info?.description ?: "Popis triedy sa nepodarilo načítať.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = actions::dismissClassInfo) { Text("Rozumiem", color = MaterialTheme.colorScheme.onSurface) }
        },
    )
}
