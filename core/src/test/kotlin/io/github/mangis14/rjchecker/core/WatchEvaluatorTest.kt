package io.github.mangis14.rjchecker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Co sa po kontrole ohlasi - nad realnou odpovedou API (nocny vlak Praha - Kosice).
 *
 * Toto je presne logika, ktora rozhoduje o notifikaciach na telefone. Android
 * worker uz len stiahne data a zobrazi, co odtialto vypadne.
 */
class WatchEvaluatorTest {

    private fun journey(): Journey {
        val section = assertNotNull(FreeSeatsParser.parse(Fixtures.freeSeatsPraha()))
        return Journey(listOf(JourneyStop(1, "Praha", "21:45", 0, section))).apply {
            layoutProvider = { deck ->
                deck.layoutUrl?.substringAfterLast('/')?.let { file ->
                    runCatching { SeatGeometry.parse(Fixtures.layoutSvg(file), deck.seats.map { it.index }) }
                        .getOrNull()
                }
            }
        }
    }

    private fun classTrip(seatClass: String) = WatchedTrip(
        date = "2026-08-01", fromId = 1, toId = 2, fromName = "Praha", toName = "Košice",
        routeId = "8551447269", departure = "21:45", coach = 0, seat = 0, seatClass = seatClass,
    )

    private fun seatTrip(coach: Int, seat: Int) = classTrip("x").copy(seatClass = null, coach = coach, seat = seat)

    /** Trieda s viac ako [WatchEvaluator.SCARCE_SEATS] volnymi miestami. */
    private fun plentifulClass(j: Journey): String =
        j.availabilityByClass().first { it.freeSeats > WatchEvaluator.SCARCE_SEATS + 1 }.seatClass

    @Test
    fun `prva kontrola posle potvrdenie, ze sledovanie bezi`() {
        val j = journey()
        val cls = plentifulClass(j)
        val result = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, previous = null))
        assertEquals(listOf(AlertKind.STARTED), result.alerts.map { it.kind })
        assertTrue(result.alerts.single().title.contains(SeatClassNames.label(cls)))
        assertTrue(result.summary.contains("voľných"), result.summary)
    }

    @Test
    fun `bez zmeny sa nehlasi nic`() {
        val j = journey()
        val trip = classTrip(plentifulClass(j))
        val first = assertNotNull(WatchEvaluator.evaluate(trip, j, null))
        val second = assertNotNull(WatchEvaluator.evaluate(trip, j, first.snapshot))
        assertTrue(second.alerts.isEmpty(), "rovnaky stav nesmie budit: ${second.alerts}")
    }

    @Test
    fun `uvolnenie vo vypredanej triede sa ohlasi s cislom miesta`() {
        val j = journey()
        val cls = plentifulClass(j)
        val first = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, null))
        val soldOut = first.snapshot.copy(classFreeSeats = emptySet(), freeInCoach = 0)

        val result = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, soldOut))
        val alert = result.alerts.single { it.kind == AlertKind.SEATS }
        assertTrue(alert.title.contains("znova v predaji"), alert.title)
        assertTrue(alert.text.contains("vozeň"), "notifikacia musi povedat kam si sadnut: ${alert.text}")
    }

    @Test
    fun `pri triede s kopou volnych miest dalsie volne miesto nie je sprava`() {
        val j = journey()
        val cls = plentifulClass(j)
        val first = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, null))
        val oneLess = first.snapshot.copy(classFreeSeats = first.snapshot.classFreeSeats.drop(1).toSet())

        val result = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, oneLess))
        assertTrue(result.alerts.none { it.kind == AlertKind.SEATS }, "spam: ${result.alerts}")
    }

    @Test
    fun `nerezervovatelna trieda nehlasi falosny poplach a miesta si podrzi na neskor`() {
        val j = journey()
        val cls = plentifulClass(j)
        val first = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, null))
        val soldOut = first.snapshot.copy(classFreeSeats = emptySet(), freeInCoach = 0)
        j.classPrices = mapOf(cls to ClassPrice(cls, 19.9, 19.7, 5, actionPrice = false, bookable = false))

        val result = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, soldOut))
        assertTrue(result.alerts.none { it.kind == AlertKind.SEATS })
        assertEquals(emptySet(), result.snapshot.classFreeSeats, "miesta sa ohlasia, az sa trieda otvori")
    }

    @Test
    fun `pokles ceny sa ohlasi`() {
        val j = journey()
        val cls = plentifulClass(j)
        j.classPrices = mapOf(cls to ClassPrice(cls, 19.9, 19.7, 5, actionPrice = false, bookable = true))
        val first = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, null))
        val pricier = first.snapshot.copy(classPrice = 24.9)

        val alert = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, pricier)).alerts
            .single { it.kind == AlertKind.PRICE }
        assertTrue(alert.text.contains("24,90") && alert.text.contains("19,90"), alert.text)
    }

    @Test
    fun `nova vyluka sa ohlasi, znama nie`() {
        val j = journey()
        val cls = plentifulClass(j)
        j.status = RouteStatus(null, null, null, null, listOf("Výluka Kolín – Pardubice"))
        val first = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, null))
        assertTrue(first.alerts.none { it.kind == AlertKind.NOTICE }, "existujuca vyluka pri zapnuti nie je novinka")

        val noNotice = first.snapshot.copy(notices = emptySet())
        val alert = assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, noNotice)).alerts
            .single { it.kind == AlertKind.NOTICE }
        assertTrue(alert.text.contains("Kolín"))
        assertTrue(assertNotNull(WatchEvaluator.evaluate(classTrip(cls), j, first.snapshot)).alerts.isEmpty())
    }

    @Test
    fun `sledovane miesto - potvrdenie a potom uvolneny sused`() {
        val j = journey()
        // miesto, ktore ma aspon jedneho volneho suseda
        val section = j.stops.first().section
        val (coach, seat) = section.vehicles.asSequence().flatMap { v ->
            v.decks.first().seats.asSequence().map { v.number to it.index }
        }.first { (c, s) -> j.analyseSeat(c, s)?.neighbours?.any { it.freeWholeWay } == true }

        val trip = seatTrip(coach, seat)
        val first = assertNotNull(WatchEvaluator.evaluate(trip, j, null))
        assertEquals(AlertKind.STARTED, first.alerts.single().kind)
        assertTrue(first.alerts.single().title.contains("miesto $seat"))

        val allTaken = first.snapshot.copy(seats = first.snapshot.seats.mapValues { false })
        val alert = assertNotNull(WatchEvaluator.evaluate(trip, j, allTaken)).alerts
            .first { it.kind == AlertKind.SEATS }
        assertTrue(alert.title.contains("uvoľnilo"), alert.title)
    }

    @Test
    fun `chybajuce miesto vrati null namiesto padu`() {
        assertEquals(null, WatchEvaluator.evaluate(seatTrip(99, 999), journey(), null))
    }
}
