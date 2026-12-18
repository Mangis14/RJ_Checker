package io.github.mangis14.rjchecker

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import io.github.mangis14.rjchecker.watch.WatchScheduler

/**
 * Co vsetko musi byt splnene, aby notifikacie naozaj prisli.
 *
 * Kazda polozka je samostatny dovod, preco moze notifikacia nepriist - appka
 * ich ukaze ako kontrolny zoznam s tlacidlom na opravu, namiesto toho aby
 * pouzivatel hadal, preco "nic nechodi".
 */
data class NotificationHealth(
    /** povolenie zobrazovat notifikacie (Android 13+) a nie su vypnute */
    val permission: Boolean,
    /** kanal s upozorneniami vyskakuje - pouzivatel mu neznizil dolezitost */
    val popUp: Boolean,
    /** appka nie je obmedzena setricom baterie - inak ju Android uspava */
    val batteryUnrestricted: Boolean,
    /** presne budiky su povolene - kontrola pride v case, nie o hodinu neskor */
    val exactAlarms: Boolean,
    /** kedy naposledy bezala kontrola na pozadi (minuty od epochy) */
    val lastBackgroundRunMinutes: Long?,
    /** rada pre telefony, ktore appky na pozadi zabijaju nad ramec Androidu */
    val vendorHint: String?,
) {
    /** Bez tychto dvoch notifikacia nepride vobec alebo sa zahodi. */
    val critical: Boolean get() = !permission || !batteryUnrestricted

    val allGood: Boolean get() = permission && popUp && batteryUnrestricted && exactAlarms
}

object SystemHealth {

    fun read(context: Context): NotificationHealth {
        val power = context.getSystemService(PowerManager::class.java)
        return NotificationHealth(
            permission = Notifier.notificationsEnabled(context),
            popUp = Notifier.alertsPopUp(context),
            batteryUnrestricted = power.isIgnoringBatteryOptimizations(context.packageName),
            exactAlarms = WatchScheduler.canUseExactAlarms(context),
            lastBackgroundRunMinutes = TripPrefs(context).lastWorkerRunMinutes,
            vendorHint = vendorHint(),
        )
    }

    /**
     * Vyrobcovia, ktori nad ramec Androidu zabijaju appky na pozadi. Tam samotna
     * vynimka zo setrica baterie nestaci a treba zapnut aj ich vlastne nastavenie.
     */
    private fun vendorHint(): String? = when (Build.MANUFACTURER.lowercase()) {
        "xiaomi", "redmi", "poco" ->
            "Na Xiaomi otvor Nastavenia → Aplikácie → RJ Seat a zapni Autoštart. V časti Šetrič batérie zvoľ Bez obmedzení."
        "huawei", "honor" ->
            "Na Huawei/Honor otvor Batéria → Spúšťanie aplikácií, nájdi RJ Seat a prepni na Spravovať manuálne (všetko zapnuté)."
        "samsung" ->
            "Na Samsungu otvor Nastavenia → Starostlivosť o zariadenie → Batéria a skontroluj, že RJ Seat nie je medzi uspávanými aplikáciami."
        "oneplus", "oppo", "realme", "vivo" ->
            "Na tomto telefóne povoľ pre RJ Seat aj Autoštart a beh na pozadí v nastaveniach batérie."
        else -> null
    }

    /** Nastavenia notifikacii appky - na zapnutie, ak ich pouzivatel vypol. */
    fun notificationSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            appDetails(context)
        }

    /** Nastavenia kanala s upozorneniami - na zapnutie vyskakovania. */
    fun alertChannelSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CHANNEL_ALERTS)
        } else {
            appDetails(context)
        }

    /** Systemovy dialog "Povoliť beh na pozadí" - jedno klepnutie, bez hladania v nastaveniach. */
    @SuppressLint("BatteryLife")
    fun batteryExemption(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    /** Povolenie presnych budikov (Android 12; od 13 sa udeli samo). */
    fun exactAlarmSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        } else {
            appDetails(context)
        }

    fun appDetails(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
}
