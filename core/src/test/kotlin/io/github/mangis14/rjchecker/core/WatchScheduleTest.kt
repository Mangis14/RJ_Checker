package io.github.mangis14.rjchecker.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Kedy ma kontrola na pozadi siahnut na siet.
 *
 * Rozhoduje cas od poslednej kontroly - kontrolu spustaju dva mechanizmy
 * (budik a WorkManager), takze pocitadlo prebudeni by nefungovalo.
 */
class WatchScheduleTest {

    private val utc = ZoneOffset.UTC
    private val hour = 60L

    /** minuty od epochy pre dany cas v UTC */
    private fun at(day: Int, h: Int, m: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, h, m).toEpochSecond(utc) / 60

    @Test
    fun `po skonceni cesty sa sledovanie ukonci`() {
        val dep = at(10, 21, 45)
        assertEquals(WatchDecision.STOP, WatchSchedule.decide(dep + 11 * hour, dep, dep, utc))
        assertNull(WatchSchedule.nextDueMinutes(dep + 11 * hour, dep, dep, utc))
    }

    @Test
    fun `nocny vlak sa sleduje aj 5 hodin po odjazde`() {
        val dep = at(10, 21, 45)
        val now = dep + 5 * hour
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(now, dep, now - 12, utc))
    }

    @Test
    fun `prva kontrola ide hned - aj v tichych hodinach`() {
        // bez nej by uzivatel do rana nevedel, ci sledovanie vobec bezi
        val dep = at(20, 8)
        val now = at(10, 23)
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(now, dep, null, utc))
        assertEquals(now, WatchSchedule.nextDueMinutes(now, dep, null, utc))
    }

    @Test
    fun `interval sa skracuje s blizkostou cesty`() {
        val dep = at(10, 12)
        assertEquals(30L, WatchSchedule.intervalMinutes(dep - 48 * hour, dep))
        assertEquals(15L, WatchSchedule.intervalMinutes(dep - 2 * hour, dep))
        assertEquals(10L, WatchSchedule.intervalMinutes(dep + 1 * hour, dep))
    }

    @Test
    fun `kontrola sa nezopakuje skor ako je interval`() {
        val dep = at(10, 12)
        val now = dep - 2 * hour                      // 15-minutovy interval
        assertEquals(WatchDecision.SKIP, WatchSchedule.decide(now, dep, now - 5, utc))
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(now, dep, now - 15, utc))
    }

    @Test
    fun `prebudenie o par minut skor stale kontroluje`() {
        // Android budiky zoskupuje - bez tolerancie by sa kontrola posunula o cely interval
        val dep = at(10, 12)
        val now = dep - 2 * hour
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(now, dep, now - 13, utc))
    }

    @Test
    fun `v noci sa vzdialeny spoj nekontroluje`() {
        val dep = at(20, 8)
        for (h in listOf(22, 23, 0, 3, 6)) {
            val day = if (h >= 22) 10 else 11
            val now = at(day, h)
            assertEquals(WatchDecision.SKIP, WatchSchedule.decide(now, dep, now - 60, utc), "o $h h")
        }
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(at(11, 7), dep, at(11, 6), utc))
    }

    @Test
    fun `tiche hodiny neplatia den pred odjazdom ani pocas cesty`() {
        val dep = at(11, 21, 45)
        // nocny vlak, 2 h po odjazde
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(dep + 2 * hour, dep, dep + 100, utc))
        // 12 h pred odjazdom o 9:45 - storna na poslednu chvilu treba chytit
        val now = at(11, 9, 45)
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(now, dep, now - 20, utc))
        // a v noci pred dnom odjazdu (menej ako 24 h)
        val night = at(11, 2)
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(night, dep, night - 20, utc))
    }

    @Test
    fun `budik sa cez tiche hodiny presunie na rano`() {
        val dep = at(20, 8)
        val last = at(10, 21, 50)
        val due = assertNotNull(WatchSchedule.nextDueMinutes(at(10, 21, 55), dep, last, utc))
        assertEquals(at(11, 7), due, "termin 22:20 padne do ticha - posunie sa na 7:00")
    }

    @Test
    fun `budik v tichu sa neposunie za zaciatok poslednych 24 hodin`() {
        // odjazd o 3:00 - 24 h pred nim je 3:00 predosleho dna, este v noci
        val dep = at(12, 3)
        val last = at(10, 23, 50)
        val due = assertNotNull(WatchSchedule.nextDueMinutes(at(10, 23, 55), dep, last, utc))
        assertEquals(at(11, 3), due, "od 3:00 uz plati blizko odjazdu, ticho konci skor ako rano")
    }

    @Test
    fun `dalsi termin je posledna kontrola plus interval`() {
        val dep = at(10, 12)
        val last = dep - 2 * hour
        assertEquals(last + 15, WatchSchedule.nextDueMinutes(last + 1, dep, last, utc))
    }

    @Test
    fun `zmeskany termin sa dobehne hned`() {
        val dep = at(10, 12)
        val now = dep - 2 * hour
        val due = assertNotNull(WatchSchedule.nextDueMinutes(now, dep, now - 120, utc))
        assertTrue(due <= now, "kontrola mala byt uz davno - ide hned")
    }

    @Test
    fun `neznamy odjazd sa kontroluje normalne`() {
        assertEquals(WatchDecision.CHECK, WatchSchedule.decide(1000, null, 900, utc))
    }
}
