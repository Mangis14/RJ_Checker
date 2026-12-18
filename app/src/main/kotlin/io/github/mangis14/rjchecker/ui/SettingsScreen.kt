package io.github.mangis14.rjchecker.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mangis14.rjchecker.SystemHealth
import io.github.mangis14.rjchecker.core.Format
import io.github.mangis14.rjchecker.core.WatchSchedule
import io.github.mangis14.rjchecker.nowEpochMinutes

/** Otvori systemove nastavenie; ked ho telefon nepozna, otvori aspon detail appky. */
fun Context.openSettings(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { startActivity(SystemHealth.appDetails(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/**
 * Kontrolny zoznam "preco mi nechodia notifikacie" - kazdy dovod zvlast,
 * s tlacidlom, ktore ho priamo opravi.
 */
@Composable
fun SettingsScreen(state: UiState, actions: UiActions, requestNotificationPermission: () -> Unit) {
    val context = LocalContext.current
    val health = state.health

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        RjTopBar(title = "Notifikácie", subtitle = "Aby ti upozornenie naozaj prišlo", onBack = actions::back)
        LazyColumn(
            contentPadding = PaddingValues(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (health != null) {
                item {
                    when {
                        health.allGood -> Banner(
                            BannerKind.SUCCESS, "Všetko je nastavené",
                            "Upozornenia budú vyskakovať a kontrola na pozadí beží aj keď je telefón uspatý.",
                            icon = Icons.Default.CheckCircle,
                        )
                        health.critical -> Banner(
                            BannerKind.DANGER, "Notifikácie ti teraz nebudú chodiť",
                            "Oprav červené položky nižšie – stačí klepnúť na Opraviť.",
                            icon = Icons.Default.Warning,
                        )
                        else -> Banner(
                            BannerKind.WARN, "Notifikácie môžu meškať alebo len ticho pribudnúť",
                            "Oprav položky nižšie a upozornenia budú spoľahlivé.",
                            icon = Icons.Default.Warning,
                        )
                    }
                }
                item {
                    RjCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        CheckRow(
                            icon = Icons.Default.Notifications,
                            title = "Povolené notifikácie",
                            text = "Bez povolenia Android každé upozornenie zahodí.",
                            ok = health.permission,
                            critical = true,
                            // ziadost o povolenie; ked ju system uz nezobrazi, otvoria sa nastavenia
                            onFix = requestNotificationPermission,
                        )
                        HorizontalDivider(color = Rj.colors.hairline)
                        CheckRow(
                            icon = RjIcons.BellRinging,
                            title = "Vyskakovacie upozornenia",
                            text = "Uvoľnené miesto sa ukáže navrchu obrazovky so zvukom, nie len ticho v lište.",
                            ok = health.popUp,
                            critical = false,
                            onFix = { context.openSettings(SystemHealth.alertChannelSettings(context)) },
                        )
                        HorizontalDivider(color = Rj.colors.hairline)
                        CheckRow(
                            icon = RjIcons.Battery,
                            title = "Beh na pozadí bez obmedzení",
                            text = "Inak šetrič batérie kontrolu uspí a notifikácia príde o hodiny neskôr alebo vôbec.",
                            ok = health.batteryUnrestricted,
                            critical = true,
                            onFix = { context.openSettings(SystemHealth.batteryExemption(context)) },
                        )
                        HorizontalDivider(color = Rj.colors.hairline)
                        CheckRow(
                            icon = RjIcons.Alarm,
                            title = "Presné budíky",
                            text = "Kontrola príde presne v čase, aj keď je telefón uspatý.",
                            ok = health.exactAlarms,
                            critical = false,
                            onFix = { context.openSettings(SystemHealth.exactAlarmSettings(context)) },
                        )
                    }
                }
                health.vendorHint?.let { hint ->
                    item {
                        Banner(
                            BannerKind.INFO, "Tvoj telefón uspáva aplikácie navyše",
                            hint,
                            icon = Icons.Default.Info,
                            actionLabel = "Otvoriť nastavenia appky",
                            onAction = { context.openSettings(SystemHealth.appDetails(context)) },
                        )
                    }
                }
            }

            item {
                RjCard {
                    Text("Vyskúšaj to", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Skúšobná notifikácia overí povolenie aj vyskakovanie naraz. Kontrola teraz hneď stiahne aktuálny stav sledovaných spojov.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                    )
                    SecondaryButton("Poslať skúšobnú notifikáciu", actions::sendTestNotification, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Filled.Send)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        if (state.checkingNow) "Kontrolujem…" else "Skontrolovať sledované teraz",
                        actions::checkWatchedNow,
                        Modifier.fillMaxWidth(),
                        icon = Icons.Default.Refresh,
                    )
                    val last = health?.lastBackgroundRunMinutes
                    Text(
                        if (last != null) "Posledná kontrola na pozadí ${Format.ago(nowEpochMinutes() - last)}."
                        else "Kontrola na pozadí ešte nebežala.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }

            item {
                RjCard {
                    Text("Ako často kontrolujem", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    IntervalRow("Viac ako deň pred odchodom", "každých ${WatchSchedule.FAR_INTERVAL_MINUTES} min, v noci (22–7) nie")
                    IntervalRow("Deň pred odchodom", "každých ${WatchSchedule.NEAR_INTERVAL_MINUTES} min, aj v noci")
                    IntervalRow("Počas cesty", "každých ${WatchSchedule.ON_TRIP_INTERVAL_MINUTES} min")
                    Text(
                        "Po zapnutí sledovania hneď príde potvrdenie, že to beží. Potom ozvem len pri skutočnej zmene. " +
                            "Sledovanie sa samo vypne 10 hodín po odchode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
private fun CheckRow(icon: ImageVector, title: String, text: String, ok: Boolean, critical: Boolean, onFix: () -> Unit) {
    val bad = if (critical) Rj.colors.danger else Rj.colors.warn
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (ok) Rj.colors.freeSoft else if (critical) Rj.colors.dangerSoft else Rj.colors.warnSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (ok) Rj.colors.free else bad, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        if (ok) {
            Icon(Icons.Default.Check, "V poriadku", tint = Rj.colors.free)
        } else {
            Pill("Opraviť", bad, MaterialTheme.colorScheme.surface, onClick = onFix)
        }
    }
}

@Composable
private fun IntervalRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
