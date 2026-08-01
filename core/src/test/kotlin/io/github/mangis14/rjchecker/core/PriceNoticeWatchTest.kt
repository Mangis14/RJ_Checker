package io.github.mangis14.rjchecker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Sledovanie ceny a vyluk medzi kolami kontroly.
 *
 * Plati rovnake pravidlo ako pri miestach: prve kolo nesmie ohlasit nic -
 * inak by sa "poklesom ceny" stala uz prva zistena cena a "novou vylukou"
 * kazda existujuca.
 */
class PriceNoticeWatchTest {

    private fun snap(
        price: Double? = null,
        action: Boolean = false,
        notices: Set<String> = emptySet(),
    ) = SeatSnapshot(seats = emptyMap(), classPrice = price, actionPrice = action, notices = notices)

    @Test
    fun `pokles ceny sa ohlasi s oboma hodnotami`() {
        val drop = assertNotNull(
            SeatWatcher.priceDropped(snap(price = 24.9), snap(price = 19.9)),
        )
        assertEquals(24.9, drop.from)
        assertEquals(19.9, drop.to)
    }

    @Test
    fun `rast ani rovnaka cena nie su pokles`() {
        assertNull(SeatWatcher.priceDropped(snap(price = 19.9), snap(price = 24.9)))
        assertNull(SeatWatcher.priceDropped(snap(price = 19.9), snap(price = 19.9)))
    }

    @Test
    fun `prve kolo a neznama cena nehlasia nic`() {
        assertNull(SeatWatcher.priceDropped(null, snap(price = 19.9)))
        assertNull(SeatWatcher.priceDropped(snap(price = null), snap(price = 19.9)))
        assertNull(SeatWatcher.priceDropped(snap(price = 24.9), snap(price = null)))
    }

    @Test
    fun `akcia sa ohlasi len ked sa objavi`() {
        assertTrue(SeatWatcher.actionPriceAppeared(snap(action = false), snap(action = true)))
        assertFalse(SeatWatcher.actionPriceAppeared(snap(action = true), snap(action = true)))
        assertFalse(
            SeatWatcher.actionPriceAppeared(null, snap(action = true)),
            "prve kolo nesmie ohlasit nic",
        )
    }

    @Test
    fun `hlasia sa len nove vyluky`() {
        val old = snap(notices = setOf("Vyluka A"))
        val new = snap(notices = setOf("Vyluka A", "Vyluka B"))
        assertEquals(listOf("Vyluka B"), SeatWatcher.newNotices(old, new))
        assertTrue(
            SeatWatcher.newNotices(null, new).isEmpty(),
            "prve kolo nesmie ohlasit existujuce vyluky",
        )
        assertTrue(
            SeatWatcher.newNotices(new, old).isEmpty(),
            "zrusena vyluka nie je nova",
        )
    }
}
