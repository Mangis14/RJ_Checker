package io.github.mangis14.rjchecker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Parsovanie cien a prevadzkoveho stavu z GET /routes/{id}/simple.
 *
 * Tieto data appka aj tak stahuje kvoli sectionId, takze ceny, meskanie a
 * vyluky su zadarmo - dolezite je len precitat ich spravne.
 */
class RouteDetailParserTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val fixture by lazy {
        json.parseToJsonElement(Fixtures.text("routeDetail.json")).jsonObject
    }

    @Test
    fun `ceny sa rozparsuju po triedach`() {
        val prices = RouteDetailParser.prices(fixture)
        assertTrue(prices.isNotEmpty(), "fixture ma priceClasses")
        val lowCost = assertNotNull(prices["TRAIN_LOW_COST"], "Low cost trieda chyba")
        assertEquals(24.9, lowCost.price)
        assertEquals(24.7, lowCost.creditPrice)
        assertEquals(8, lowCost.freeSeats)
        assertTrue(lowCost.bookable)
        assertFalse(lowCost.actionPrice, "actionPrice je null = akcia neplati")
    }

    @Test
    fun `stav spoja bez mimoriadnosti je prazdny`() {
        val status = RouteDetailParser.status(fixture)
        assertNull(status.delay, "fixture nema meskanie")
        assertNull(status.departurePlatform)
        assertFalse(status.hasNotices)
        assertNotNull(status.travelTime)
    }

    @Test
    fun `meskanie, nastupiste a vyluky sa cita z useku`() {
        val detail = json.parseToJsonElement(
            """
            {
              "delay": "15 min",
              "priceClasses": [
                {"seatClassKey": "C1", "price": 19.9, "creditPrice": 19.7,
                 "freeSeatsCount": 3, "bookable": false,
                 "actionPrice": {"id": 1, "code": "FIRST_MINUTE", "name": "First minute"}}
              ],
              "sections": [
                {"departurePlatform": "3", "arrivalPlatform": "1S",
                 "notices": ["Vyluka Kolin - Pardubice, meskanie do 20 minut."],
                 "travelTime": "08:27 h"}
              ]
            }
            """.trimIndent(),
        ).jsonObject

        val status = RouteDetailParser.status(detail)
        assertEquals("15 min", status.delay)
        assertEquals("3", status.departurePlatform)
        assertEquals("1S", status.arrivalPlatform)
        assertEquals(listOf("Vyluka Kolin - Pardubice, meskanie do 20 minut."), status.notices)

        val relax = assertNotNull(RouteDetailParser.prices(detail)["C1"])
        assertEquals(19.9, relax.price)
        assertTrue(relax.actionPrice, "objekt akcie znamena platnu akciu")
        assertFalse(relax.bookable, "bookable false sa musi zachovat - gating notifikacii")
    }

    @Test
    fun `chybajuce polia nezhodia parser`() {
        val detail = json.parseToJsonElement("""{"id": "123"}""").jsonObject
        assertTrue(RouteDetailParser.prices(detail).isEmpty())
        val status = RouteDetailParser.status(detail)
        assertNull(status.delay)
        assertTrue(status.notices.isEmpty())
    }
}
