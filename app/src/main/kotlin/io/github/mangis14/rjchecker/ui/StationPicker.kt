package io.github.mangis14.rjchecker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangis14.rjchecker.core.StationRef
import java.text.Normalizer

/** "Košice - žst." -> "kosice - zst." - hladanie nezavisle od diakritiky. */
fun searchKey(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

/**
 * Filtrovanie stanic: najprv tie, ktorych nazov zacina hladanym textom, potom
 * tie, kde je hladany text kdekolvek. "kos" tak da Kosice pred Moravskou Kosovou.
 */
fun filterStations(all: List<StationRef>, query: String, limit: Int = 60): List<StationRef> {
    val q = searchKey(query.trim())
    if (q.isEmpty()) return all.take(limit)
    val keyed = all.map { it to searchKey(it.name) }
    val starts = keyed.filter { (_, k) -> k.startsWith(q) }.map { it.first }
    val contains = keyed.filter { (_, k) -> !k.startsWith(q) && k.contains(q) }.map { it.first }
    return (starts + contains).take(limit)
}

/** Vyber stanice na celu obrazovku - s hladanim a poslednymi stanicami navrchu. */
@Composable
fun StationPickerDialog(
    title: String,
    stations: List<StationRef>,
    recent: List<StationRef>,
    onPick: (StationRef) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val results = remember(query, stations) { filterStations(stations, query) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                RjTopBar(title = title, onBack = onDismiss)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Hľadaj stanicu, napr. Košice") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "Vymazať") }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(ScreenPadding).focusRequester(focus),
                )
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (query.isBlank() && recent.isNotEmpty()) {
                        item { PickerHeader("Naposledy") }
                        items(recent, key = { "r${it.id}" }) { StationRow(it, recentIcon = true) { onPick(it) } }
                        item { PickerHeader("Všetky stanice") }
                    }
                    items(results, key = { it.id }) { StationRow(it) { onPick(it) } }
                    if (results.isEmpty()) {
                        item {
                            Text(
                                "Žiadna vlaková stanica RegioJetu sa nevolá „$query“.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(ScreenPadding),
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun PickerHeader(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = ScreenPadding, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun StationRow(station: StationRef, recentIcon: Boolean = false, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = onClick).padding(horizontal = ScreenPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (recentIcon) RjIcons.Schedule else Icons.Default.LocationOn,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(station.name, style = MaterialTheme.typography.bodyLarge)
        }
        HorizontalDivider(Modifier.padding(start = 50.dp), color = Rj.colors.hairline)
    }
}

/** Bodka trasy v karte trasy: kruzok = odkial, plna = kam. */
@Composable
fun RouteDot(filled: Boolean) {
    val ink = MaterialTheme.colorScheme.onSurface
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(if (filled) ink else MaterialTheme.colorScheme.surface)
            .border(2.5.dp, ink, CircleShape),
    )
}
