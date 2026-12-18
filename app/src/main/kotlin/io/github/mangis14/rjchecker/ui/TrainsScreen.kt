package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mangis14.rjchecker.core.ClassAvailability
import io.github.mangis14.rjchecker.core.ComfortSummary
import io.github.mangis14.rjchecker.core.Format
import io.github.mangis14.rjchecker.core.SeatKind
import io.github.mangis14.rjchecker.core.TrainOption

/** "08:27 h" -> "8 h 27 min" */
fun durationLabel(travelTime: String?): String? {
    val m = Regex("""(\d+):(\d+)""").find(travelTime ?: return null) ?: return travelTime
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    return when {
        h == 0 -> "$min min"
        min == 0 -> "$h h"
        else -> "$h h $min min"
    }
}

fun kindShort(kind: SeatKind, count: Int): String = when (kind) {
    SeatKind.SINGLE -> "$count× samostatné"
    SeatKind.PAIR -> "$count× dvojica"
    SeatKind.TABLE_QUAD -> "$count× pri stolíku"
    SeatKind.COMPARTMENT -> "$count× v kupé"
    SeatKind.UNKNOWN -> "$count× iné"
}

@Composable
fun TrainsScreen(state: UiState, actions: UiActions) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        RjTopBar(
            title = "${shortStation(state.from?.name.orEmpty())} → ${shortStation(state.to?.name.orEmpty())}",
            subtitle = "${shortDate(state.date)} · ${state.trains.size} priamych spojov",
            onBack = actions::back,
        )
        LoadingStrip(state.busy, state.progress)
        LazyColumn(
            contentPadding = PaddingValues(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { item { ErrorBanner(it, actions) } }
            if (state.trains.isEmpty() && !state.busy) {
                item {
                    EmptyState(RjIcons.Train, "Žiadny priamy vlak", "V tento deň medzi týmito stanicami nejde priamy vlak RegioJetu.")
                }
            }
            items(state.trains, key = { it.routeId }) { train ->
                TrainCard(train, state, actions)
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
fun ErrorBanner(message: String, actions: UiActions) {
    Banner(
        kind = BannerKind.DANGER,
        icon = Icons.Default.Warning,
        title = "Niečo sa nepodarilo",
        text = message,
        actionLabel = "Skúsiť znova",
        onAction = actions::retry,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainCard(train: TrainOption, state: UiState, actions: UiActions) {
    val comfort = state.comfort[train.routeId]
    RjCard(onClick = { actions.selectTrain(train) }) {
        // casy a cena
        Row(verticalAlignment = Alignment.Top) {
            TimeBlock(train.departure, shortStation(state.from?.name.orEmpty()), Alignment.Start)
            Column(
                Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    durationLabel(train.travelTime) ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
                    HorizontalDivider(Modifier.weight(1f), thickness = 1.5.dp, color = MaterialTheme.colorScheme.outline)
                    Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
                }
            }
            TimeBlock(train.arrival, shortStation(state.to?.name.orEmpty()), Alignment.End)
        }

        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            train.priceFrom?.let {
                Pill("od ${Format.price(it)}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, icon = RjIcons.Euro)
            }
            if (train.actionPrice) Pill("akcia", Rj.colors.yellowSoft, Rj.colors.onYellowSoft)
            Pill("${train.freeSeats} voľných", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, icon = RjIcons.Seat)
            val status = comfort?.status
            status?.delay?.let { Pill("mešká $it", Rj.colors.warnSoft, Rj.colors.warn, icon = RjIcons.Schedule) }
            if (status?.hasNotices == true || (status == null && train.notices)) {
                Pill("výluka na trase", Rj.colors.warnSoft, Rj.colors.warn, icon = Icons.Default.Warning)
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Rj.colors.hairline)
        Spacer(Modifier.height(8.dp))
        ComfortBlock(comfort, state, train, actions)
    }
}

@Composable
private fun TimeBlock(time: String, station: String, align: Alignment.Horizontal) {
    Column(horizontalAlignment = align) {
        Text(time, style = MaterialTheme.typography.headlineSmall)
        Text(
            station,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = if (align == Alignment.End) TextAlign.End else TextAlign.Start,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComfortBlock(comfort: ComfortSummary?, state: UiState, train: TrainOption, actions: UiActions) {
    if (comfort == null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
            if (state.comfortLoading) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                if (state.comfortLoading) "Zisťujem obsadenosť a ceny tried…" else "Obsadenosť sa nepodarilo zistiť – klepni pre detail.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    if (comfort.emptyCompartments > 0 || comfort.emptyPairs > 0) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 6.dp),
        ) {
            if (comfort.emptyCompartments > 0) {
                Pill("${comfort.emptyCompartments}× prázdne kupé", Rj.colors.freeSoft, Rj.colors.free)
            }
            if (comfort.emptyPairs > 0) {
                Pill("${comfort.emptyPairs}× prázdna dvojica", Rj.colors.freeSoft, Rj.colors.free)
            }
        }
    }

    comfort.byClass.filterNot { it.soldOut }.forEach { row -> ClassRow(row, state, train, actions) }

    // Vypredane triedy ako kompaktne cipy so zvonckom - nocny vlak ich ma aj
    // pat a po riadku na kazdu by zoznam zaplnili. Prave tieto sa vsak oplati
    // strazit, preto sa daju zapnut jednym klepnutim.
    val soldOut = comfort.byClass.filter { it.soldOut }
    if (soldOut.isNotEmpty()) {
        Text(
            "Vypredané – klepni a ozvem sa, keď sa uvoľnia:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            soldOut.forEach { row ->
                val watched = state.isClassWatched(train.routeId, row.seatClass)
                val style = classStyle(row.seatClass, state.seatClassTitles[row.seatClass])
                Pill(
                    text = style.label,
                    background = if (watched) RjYellow else MaterialTheme.colorScheme.surfaceVariant,
                    foreground = if (watched) RjInk else MaterialTheme.colorScheme.onSurface,
                    icon = if (watched) RjIcons.BellRinging else RjIcons.BellOutline,
                    onClick = { actions.toggleClassWatch(train, row.seatClass) },
                )
            }
        }
    }

    comfort.best?.let { best ->
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).clip(MaterialTheme.shapes.small)
                .background(Rj.colors.yellowSoft).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Star, null, tint = Rj.colors.onYellowSoft, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Najpokojnejšie: vozeň ${best.coach}, miesto ${best.seat}" +
                    if (best.takenNeighbours.isEmpty()) " – celý oddiel voľný" else "",
                style = MaterialTheme.typography.labelMedium,
                color = Rj.colors.onYellowSoft,
            )
        }
    }
}

@Composable
private fun ClassRow(row: ClassAvailability, state: UiState, train: TrainOption, actions: UiActions) {
    val watched = state.isClassWatched(train.routeId, row.seatClass)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            // tag a pocet v prvom riadku, cena vpravo - stlpce sa zarovnaju bez ohladu na dlzku nazvu
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClassTag(row.seatClass, state.seatClassTitles[row.seatClass], onClick = { actions.showClassInfo(row.seatClass) })
                Spacer(Modifier.width(8.dp))
                Text(
                    "${row.freeSeats} voľných",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                row.price?.price?.let {
                    Text(
                        "od ${Format.price(it)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (row.price?.actionPrice == true) Rj.colors.warn else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            val kinds = row.byKind.entries.sortedByDescending { it.value }.joinToString(" · ") { kindShort(it.key, it.value) }
            val sub = listOfNotNull("akciová cena".takeIf { row.price?.actionPrice == true }, kinds.takeIf { it.isNotEmpty() })
                .joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        RoundIconButton(
            icon = if (watched) RjIcons.BellRinging else RjIcons.BellOutline,
            contentDescription = if (watched) "Prestať strážiť triedu" else "Strážiť triedu",
            onClick = { actions.toggleClassWatch(train, row.seatClass) },
            active = watched,
        )
    }
}
