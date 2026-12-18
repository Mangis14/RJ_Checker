package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangis14.rjchecker.core.Format
import io.github.mangis14.rjchecker.core.SeatClassNames

/**
 * Prehlad sledovanej triedy: volne miesta po vozňoch, cena a stav spoja.
 * Z kazdeho miesta sa da skocit na analyzu susedov - trieda sama "susedov" nema.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassScreen(state: UiState, actions: UiActions) {
    val view = state.classResult
    val key = view?.trip?.seatClass
    val name = key?.let { SeatClassNames.label(it, state.seatClassTitles[it]) } ?: "Trieda"
    val watched = view != null && state.watchedTrips.any { it.id == view.trip.id }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        RjTopBar(
            title = "Trieda $name",
            subtitle = view?.trip?.let { "${shortDate(it.date)} ${it.departure} · ${shortStation(it.fromName)} → ${shortStation(it.toName)}" },
            onBack = actions::back,
        )
        LoadingStrip(state.busy, state.progress)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { item { ErrorBanner(it, actions) } }
            if (view != null && key != null) {
                item {
                    RjCard(color = Rj.colors.yellowSoft, border = false) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                ClassTag(key, state.seatClassTitles[key], onClick = { actions.showClassInfo(key) })
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    view.price?.price?.let { "od ${Format.price(it)}" } ?: "cena neznáma",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (view.price?.actionPrice == true) {
                                    Text("akciová cena", style = MaterialTheme.typography.labelMedium, color = Rj.colors.warn)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${view.seats.size}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = if (view.seats.isEmpty()) Rj.colors.danger else Rj.colors.free,
                                )
                                Text("voľných miest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                state.routeStatus?.takeIf { it.hasAnything }?.let { item { StatusCard(it) } }

                if (view.seats.isEmpty()) {
                    item {
                        RjCard {
                            EmptyState(
                                RjIcons.BellRinging,
                                "Zatiaľ vypredané",
                                if (watched) {
                                    "Triedu strážim na pozadí. Hneď ako sa uvoľní hocijaké miesto, príde notifikácia s číslom vozňa a miesta."
                                } else {
                                    "Momentálne tu nie je voľné žiadne miesto. Zapni stráženie a dám vedieť, keď sa niečo uvoľní."
                                },
                            )
                        }
                    }
                } else {
                    item {
                        Column {
                            SectionTitle("Voľné miesta po vozňoch")
                            Text(
                                "Klepni na miesto a uvidíš, kto sedí okolo a odkedy bude pokoj.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            SeatLegend(listOf(SeatLook.FREE to "aj vedľa voľné", SeatLook.FREE_SOFT to "sused obsadený"))
                        }
                    }
                    val byCoach = view.seats.groupBy { it.coach }.toSortedMap()
                    items(byCoach.entries.toList(), key = { it.key }) { (coach, seats) ->
                        RjCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Vozeň $coach", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(
                                    "${seats.size} voľných",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Rj.colors.free,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                seats.forEach { s ->
                                    SeatCellView(
                                        seat = s.seat,
                                        look = if (s.comfortable) SeatLook.FREE else SeatLook.FREE_SOFT,
                                        size = 42.dp,
                                        onClick = { actions.jumpToSeat(s.coach, s.seat) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (view != null) {
            BottomBar {
                PrimaryButton(
                    text = if (watched) "Strážim · zrušiť" else "Strážiť túto triedu",
                    icon = if (watched) RjIcons.BellRinging else RjIcons.BellOutline,
                    onClick = { actions.toggleClassWatchTrip(view.trip) },
                    inverted = watched,
                )
                Text(
                    "Upozorním, keď sa uvoľní miesto (pri vypredanej alebo takmer plnej triede), klesne cena alebo pribudne výluka.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
