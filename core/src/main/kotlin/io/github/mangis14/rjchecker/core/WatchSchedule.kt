package io.github.mangis14.rjchecker.core

import java.time.Instant
import java.time.ZoneId

/** Co sa ma stat so sledovanym spojom pri tomto prebudeni. */
enum class WatchDecision {
    /** siahnut na siet a porovnat stav */
    CHECK,

    /** teraz netreba - prebudenie sa preskoci bez volania API */
    SKIP,

    /** cesta uz skoncila, sledovanie zrusit */
    STOP,
}

/**
 * Kedy sa ma sledovany spoj kontrolovat.
 *
 * Rozhoduje sa podla CASU od poslednej kontroly, nie podla poctu prebudeni.
 * Kontrolu spustaju dva nezavisle mechanizmy (budik, ktory prezije uspavanie
 * telefonu, a WorkManager ako zaloha) - pocitadlo prebudeni by sa pri dvoch
 * zdrojoch rozbilo, cas od poslednej kontroly nie.
 *
 * Jedna kontrola stiahne cca 135 kB a server neposiela gzip, preto sa frekvencia
 * odstupnuje podla toho, ako blizko je cesta:
 *
 *  - viac ako den pred odjazdom: kazdych 30 minut, v noci vobec (tiche hodiny)
 *  - den pred odjazdom: kazdych 15 minut, aj v noci (storna na poslednu chvilu)
 *  - pocas cesty: kazdych 10 minut - vtedy je informacia o susedovi najcennejsia
 *  - 10 h po odjazde sa sledovanie ukonci
 */
object WatchSchedule {

    /** Po tomto case od odjazdu sa cesta povazuje za skoncenu. */
    const val JOURNEY_LENGTH_MINUTES = 10L * 60

    /** Do tejto vzdialenosti od odjazdu plati "blizko odjazdu". */
    const val NEAR_DEPARTURE_MINUTES = 24L * 60

    const val FAR_INTERVAL_MINUTES = 30L
    const val NEAR_INTERVAL_MINUTES = 15L
    const val ON_TRIP_INTERVAL_MINUTES = 10L

    /**
     * Tolerancia: prebudenie pride casto o minutu-dve skor (Android budiky
     * zoskupuje). Bez nej by sa kontrola posunula o cely dalsi interval.
     */
    const val SLACK_MINUTES = 3L

    /** Tiche hodiny pre vzdialene spoje: od 22:00 ... */
    const val QUIET_FROM_HOUR = 22

    /** ... do 07:00. */
    const val QUIET_TO_HOUR = 7

    /** Ako casto kontrolovat spoj v tomto okamihu. */
    fun intervalMinutes(nowMinutes: Long, departureMinutes: Long?): Long = when {
        departureMinutes == null -> NEAR_INTERVAL_MINUTES
        nowMinutes >= departureMinutes -> ON_TRIP_INTERVAL_MINUTES
        departureMinutes - nowMinutes <= NEAR_DEPARTURE_MINUTES -> NEAR_INTERVAL_MINUTES
        else -> FAR_INTERVAL_MINUTES
    }

    private fun hourAt(minutes: Long, zone: ZoneId): Int =
        Instant.ofEpochSecond(minutes * 60).atZone(zone).hour

    /**
     * V noci sa vzdialeny spoj nekontroluje - ziadna siet, ziadna notifikacia
     * o tretej rano. Den pred odjazdom a pocas cesty tiche hodiny neplatia.
     */
    fun isQuiet(atMinutes: Long, departureMinutes: Long?, zone: ZoneId): Boolean {
        if (departureMinutes == null) return false
        if (departureMinutes - atMinutes <= NEAR_DEPARTURE_MINUTES) return false
        val h = hourAt(atMinutes, zone)
        return h >= QUIET_FROM_HOUR || h < QUIET_TO_HOUR
    }

    fun isOver(nowMinutes: Long, departureMinutes: Long?): Boolean =
        departureMinutes != null && nowMinutes - departureMinutes >= JOURNEY_LENGTH_MINUTES

    /**
     * @param lastCheckMinutes posledna uspesna kontrola; null = este nebola,
     *   vtedy sa kontroluje hned (zaklad pre porovnanie a potvrdenie, ze
     *   sledovanie bezi)
     */
    fun decide(
        nowMinutes: Long,
        departureMinutes: Long?,
        lastCheckMinutes: Long?,
        zone: ZoneId,
    ): WatchDecision {
        if (isOver(nowMinutes, departureMinutes)) return WatchDecision.STOP
        // prva kontrola ide vzdy - bez nej uzivatel nevie, ci sledovanie bezi
        if (lastCheckMinutes == null) return WatchDecision.CHECK
        if (isQuiet(nowMinutes, departureMinutes, zone)) return WatchDecision.SKIP
        val due = nowMinutes - lastCheckMinutes >= intervalMinutes(nowMinutes, departureMinutes) - SLACK_MINUTES
        return if (due) WatchDecision.CHECK else WatchDecision.SKIP
    }

    /**
     * Kedy treba spoj najblizsie skontrolovat (minuty od epochy) - podla toho
     * sa nastavi budik. Null = sledovanie uz skoncilo.
     *
     * Termin, ktory padne do tichych hodin, sa posunie na ich koniec, aby budik
     * zbytocne nebudil telefon cez noc.
     */
    fun nextDueMinutes(
        nowMinutes: Long,
        departureMinutes: Long?,
        lastCheckMinutes: Long?,
        zone: ZoneId,
    ): Long? {
        if (isOver(nowMinutes, departureMinutes)) return null
        // prva kontrola ide hned, aj v tichych hodinach - rovnako ako v [decide]
        if (lastCheckMinutes == null) return nowMinutes
        var due = maxOf(nowMinutes, lastCheckMinutes + intervalMinutes(nowMinutes, departureMinutes))
        if (isQuiet(due, departureMinutes, zone)) {
            val local = Instant.ofEpochSecond(due * 60).atZone(zone)
            var morning = local.withHour(QUIET_TO_HOUR).withMinute(0).withSecond(0).withNano(0)
            if (!morning.isAfter(local)) morning = morning.plusDays(1)
            due = morning.toEpochSecond() / 60
            // do rana sa spoj mohol priblizit pod 24 h - vtedy uz ticho neplati
            departureMinutes?.let { dep ->
                val nearFrom = dep - NEAR_DEPARTURE_MINUTES
                if (nearFrom in (nowMinutes + 1) until due) due = nearFrom
            }
        }
        return due
    }
}
