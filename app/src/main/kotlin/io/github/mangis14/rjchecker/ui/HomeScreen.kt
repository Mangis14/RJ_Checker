package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangis14.rjchecker.WatchStatus
import io.github.mangis14.rjchecker.core.DayOverview
import io.github.mangis14.rjchecker.core.Format
import io.github.mangis14.rjchecker.core.SeatClassNames
import io.github.mangis14.rjchecker.core.StationRef
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.nowEpochMinutes
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val Sk = Locale("sk")

/** "2026-08-14" -> "pi 14. 8." */
fun shortDate(iso: String): String = runCatching {
    val d = LocalDate.parse(iso)
    "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Sk).lowercase()} ${d.dayOfMonth}. ${d.monthValue}."
}.getOrDefault(iso)

private enum class PickerFor { FROM, TO }

@Composable
fun HomeScreen(state: UiState, actions: UiActions, today: LocalDate = LocalDate.now()) {
    var picker by remember { mutableStateOf<PickerFor?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Hero(state, actions, onPickFrom = { picker = PickerFor.FROM }, onPickTo = { picker = PickerFor.TO }) }

        val health = state.health
        // varovanie ma zmysel, len ked nieco sledujeme - inak by strasilo hned po instalacii
        if (health != null && !health.allGood && state.watchedTrips.isNotEmpty()) {
            item {
                Banner(
                    kind = if (health.critical) BannerKind.DANGER else BannerKind.WARN,
                    icon = Icons.Default.Warning,
                    title = if (health.critical) "Notifikácie ti nebudú chodiť" else "Notifikácie môžu meškať",
                    text = when {
                        !health.permission -> "Appka nemá povolené notifikácie."
                        !health.batteryUnrestricted -> "Šetrič batérie uspáva kontrolu na pozadí."
                        !health.popUp -> "Upozornenia nevyskakujú – len ticho pribudnú v lište."
                        else -> "Presné budíky sú vypnuté, kontrola môže prísť neskôr."
                    },
                    actionLabel = "Opraviť",
                    onAction = actions::openSettings,
                    modifier = Modifier.padding(horizontal = ScreenPadding),
                )
            }
        }

        item {
            Column(Modifier.padding(horizontal = ScreenPadding)) {
                SectionTitle("Kedy", trailing = monthLabel(state.date))
                Spacer(Modifier.height(8.dp))
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items((0..27).toList()) { offset ->
                    val date = today.plusDays(offset.toLong())
                    DateChip(
                        date = date,
                        offset = offset,
                        selected = state.date == date.toString(),
                        overview = state.dayOverview[date.toString()],
                        onClick = { actions.setDate(date.toString()) },
                    )
                }
            }
        }

        item {
            PrimaryButton(
                text = "Nájsť spoje",
                icon = Icons.Default.Search,
                onClick = actions::searchTrains,
                enabled = state.from != null && state.to != null,
                loading = state.busy && state.step == Step.HOME,
                modifier = Modifier.padding(horizontal = ScreenPadding),
            )
        }

        item {
            SectionTitle(
                "Sledované",
                trailing = state.watchedTrips.size.takeIf { it > 0 }?.toString(),
                modifier = Modifier.padding(horizontal = ScreenPadding).padding(top = 6.dp),
            )
        }
        if (state.watchedTrips.isEmpty()) {
            item {
                RjCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(Rj.colors.yellowSoft),
                            contentAlignment = Alignment.Center,
                        ) { Icon(RjIcons.BellOutline, null, tint = Rj.colors.onYellowSoft, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(14.dp))
                        Text(
                            "Zatiaľ nič nesleduješ. Pri spoji klepni na zvonček pri triede, " +
                                "alebo vyber svoje miesto a zapni sledovanie – ozvem sa, keď sa niečo uvoľní.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(state.watchedTrips, key = { it.id }) { trip ->
                WatchedTripCard(
                    trip = trip,
                    status = state.watchStatus[trip.id],
                    classTitle = trip.seatClass?.let { state.seatClassTitles[it] },
                    onOpen = { actions.openWatched(trip.id) },
                    onStop = { actions.stopWatching(trip.id) },
                    modifier = Modifier.padding(horizontal = ScreenPadding),
                )
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }

    when (picker) {
        PickerFor.FROM -> StationPickerDialog(
            title = "Odkiaľ",
            stations = state.stations,
            recent = recentStations(state.recentRoutes),
            onPick = { actions.setFrom(it); picker = null },
            onDismiss = { picker = null },
        )
        PickerFor.TO -> StationPickerDialog(
            title = "Kam",
            stations = state.stations,
            recent = recentStations(state.recentRoutes),
            onPick = { actions.setTo(it); picker = null },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

private fun recentStations(routes: List<Pair<StationRef, StationRef>>): List<StationRef> =
    routes.flatMap { listOf(it.first, it.second) }.distinctBy { it.id }.take(6)

private fun monthLabel(iso: String): String = runCatching {
    val d = LocalDate.parse(iso)
    d.month.getDisplayName(TextStyle.FULL_STANDALONE, Sk).replaceFirstChar { it.uppercase() } + " ${d.year}"
}.getOrDefault("")

@Composable
private fun Hero(state: UiState, actions: UiActions, onPickFrom: () -> Unit, onPickTo: () -> Unit) {
    Surface(color = RjYellow, contentColor = RjInk, shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = ScreenPadding, end = 6.dp, top = 10.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("RJ Seat", style = MaterialTheme.typography.headlineMedium, color = RjInk)
                    Text(
                        "Pokojné miesto vo vlaku – a správa hneď, keď sa uvoľní.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = RjInk.copy(alpha = 0.75f),
                    )
                }
                Box {
                    IconButton(onClick = actions::openSettings, modifier = Modifier.size(TapTarget)) {
                        Icon(RjIcons.BellRinging, "Nastavenie notifikácií", tint = RjInk)
                    }
                    val health = state.health
                    if (health != null && !health.allGood) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(10.dp)
                                .clip(CircleShape).background(if (health.critical) Rj.colors.danger else Rj.colors.warn),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.padding(end = 10.dp)) {
                RjCard(border = false, contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            StationField("Odkiaľ", state.from?.name, filled = false, loading = state.stationsLoading, onClick = onPickFrom)
                            HorizontalDivider(Modifier.padding(start = 28.dp), color = Rj.colors.hairline)
                            StationField("Kam", state.to?.name, filled = true, loading = state.stationsLoading, onClick = onPickTo)
                        }
                        RoundIconButton(RjIcons.SwapVert, "Otočiť smer", onClick = actions::swapStations)
                    }
                }
            }
            val others = state.recentRoutes.filter { (a, b) -> a.id != state.from?.id || b.id != state.to?.id }
            if (others.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 10.dp)) {
                    items(others) { (a, b) ->
                        Pill(
                            text = "${shortStation(a.name)} → ${shortStation(b.name)}",
                            background = RjInk.copy(alpha = 0.08f),
                            foreground = RjInk,
                            icon = RjIcons.Schedule,
                            onClick = { actions.pickRecentRoute(a, b) },
                        )
                    }
                }
            }
        }
    }
}

/** "Praha - hl.n." -> "Praha" - do kratkych stitkov. */
fun shortStation(name: String): String = name.substringBefore(" - ").substringBefore(",").trim()

@Composable
private fun StationField(label: String, value: String?, filled: Boolean, loading: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteDot(filled)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value ?: if (loading) "Načítavam stanice…" else "Vyber stanicu",
                style = MaterialTheme.typography.titleMedium,
                color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DateChip(date: LocalDate, offset: Int, selected: Boolean, overview: DayOverview?, onClick: () -> Unit) {
    val bg = if (selected) RjYellow else MaterialTheme.colorScheme.surface
    val fg = if (selected) RjInk else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier
            .width(66.dp)
            .heightIn(min = 80.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            when (offset) {
                0 -> "dnes"
                1 -> "zajtra"
                else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Sk).lowercase()
            },
            style = MaterialTheme.typography.labelSmall,
            color = fg.copy(alpha = 0.7f),
        )
        Text(
            "${date.dayOfMonth}. ${date.monthValue}.",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = fg,
        )
        // najnizsia cena dna - "ktory den sa oplati" vidno bez klikania
        val hint = when {
            overview == null -> " "
            overview.trains == 0 -> "–"
            overview.priceFrom != null -> Format.priceCompact(overview.priceFrom!!)
            else -> "${overview.freeSeats} m."
        }
        Text(
            hint,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) RjInk else Rj.colors.free,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun WatchedTripCard(
    trip: WatchedTrip,
    status: WatchStatus?,
    classTitle: String?,
    onOpen: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = nowEpochMinutes()
    val error = status?.error
    val checked = status?.lastCheckMinutes
    RjCard(modifier, onClick = onOpen, contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(MaterialTheme.shapes.medium)
                    .background(if (error != null) Rj.colors.warnSoft else Rj.colors.yellowSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (trip.isClassWatch) RjIcons.Train else RjIcons.Seat,
                    null,
                    tint = if (error != null) Rj.colors.warn else Rj.colors.onYellowSoft,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trip.seatClass != null) {
                        ClassTag(trip.seatClass!!, classTitle)
                        Spacer(Modifier.width(8.dp))
                        Text("celá trieda", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("Vozeň ${trip.coach} · miesto ${trip.seat}", style = MaterialTheme.typography.titleSmall)
                    }
                }
                Text(
                    "${shortDate(trip.date)} ${trip.departure} · ${shortStation(trip.fromName)} → ${shortStation(trip.toName)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    StatusDot(
                        when {
                            error != null -> Rj.colors.warn
                            checked != null -> Rj.colors.free
                            else -> MaterialTheme.colorScheme.outline
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            error != null -> error
                            checked != null -> "Kontrolované ${Format.ago(now - checked)}" +
                                (status?.summary?.let { " · $it" } ?: "")
                            else -> "Čaká na prvú kontrolu…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (error != null) Rj.colors.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onStop, modifier = Modifier.size(TapTarget)) {
                Icon(Icons.Default.Close, "Prestať sledovať", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Nazov sledovania do titulku: "Relax" alebo "Vozeň 6 · miesto 32". */
fun watchTitle(trip: WatchedTrip, classTitle: String? = null): String =
    trip.seatClass?.let { SeatClassNames.label(it, classTitle) } ?: "Vozeň ${trip.coach} · miesto ${trip.seat}"
