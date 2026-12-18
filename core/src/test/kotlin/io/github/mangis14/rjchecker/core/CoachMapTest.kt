package io.github.mangis14.rjchecker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Mapa vozna na vykreslenie - nad vsetkymi odchytenymi layoutmi.
 *
 * Dve veci nesmu nastat nikdy: dve miesta na tom istom policku (prekryli by
 * sa) a miesto z API, ktore sa na mape strati (nedalo by sa vybrat).
 */
class CoachMapTest {

    private fun mapOf(case: Fixtures.LayoutCase): CoachMap {
        val layout = assertNotNull(
            SeatGeometry.parse(Fixtures.layoutSvg(case.file), case.seats),
            "layout ${case.file} sa ma dat precitat",
        )
        return CoachMap.of(layout, case.seats)
    }

    @Test
    fun `ziadne dve miesta sa neprekryvaju`() {
        for (case in Fixtures.layoutCases()) {
            val map = mapOf(case)
            val cells = map.cells.map { it.row to it.column }
            assertEquals(cells.size, cells.toSet().size, "${case.deckName}: prekryv miest")
        }
    }

    @Test
    fun `kazde miesto z API je bud na mape alebo zvlast`() {
        for (case in Fixtures.layoutCases()) {
            val map = mapOf(case)
            val all = map.cells.map { it.seat } + map.unplaced
            assertEquals(case.seats.toSet(), all.toSet(), "${case.deckName}: stratene miesto")
            assertEquals(all.size, all.toSet().size, "${case.deckName}: miesto dvakrat")
        }
    }

    @Test
    fun `vacsina miest je na mape`() {
        // inak by mapa nemala zmysel a UI by ukazalo len zoznam
        for (case in Fixtures.layoutCases()) {
            val map = mapOf(case)
            assertTrue(
                map.cells.size >= case.seats.size * 0.8,
                "${case.deckName}: na mape len ${map.cells.size} z ${case.seats.size}",
            )
        }
    }

    @Test
    fun `bunky su v rozsahu mriezky`() {
        for (case in Fixtures.layoutCases()) {
            val map = mapOf(case)
            assertEquals(map.rowCount, map.rowGroup.size, case.deckName)
            for (c in map.cells) {
                assertTrue(c.row in 0 until map.rowCount, "${case.deckName}: rad ${c.row}")
                assertTrue(c.column in 0 until map.columnCount, "${case.deckName}: stlpec ${c.column}")
            }
        }
    }

    @Test
    fun `kupe drzi pokope - miesta jedneho oddielu su v jednej skupine radov`() {
        val bk = Fixtures.layoutCases().first { it.file.contains("bk-42") }
        val map = mapOf(bk)
        assertTrue(map.hasBays, "Bk je kupejovy vozen")
        assertEquals(null, map.aisleAfterColumn, "kupe nema ulicku medzi miestami")
        val bay = (31..36).mapNotNull { map.cell(it) }
        assertEquals(6, bay.size, "kupe 31-36 ma byt cele na mape")
        assertEquals(1, bay.map { map.rowGroup[it.row] }.distinct().size, "kupe 31-36 je jedna skupina")
        val other = assertNotNull(map.cell(21))
        assertTrue(map.rowGroup[other.row] != map.rowGroup[bay.first().row], "ine kupe je ina skupina")
    }

    @Test
    fun `velkopriestorovy vozen ma ulicku`() {
        val astra = Fixtures.layoutCases().first { it.file.contains("astra") }
        val map = mapOf(astra)
        val aisle = assertNotNull(map.aisleAfterColumn, "Astra ma ulicku")
        assertTrue(map.cells.any { it.column <= aisle } && map.cells.any { it.column > aisle })
    }

    @Test
    fun `vyrez oddielu precisluje mriezku od nuly`() {
        val bk = Fixtures.layoutCases().first { it.file.contains("bk-42") }
        val sub = mapOf(bk).subMap((31..36).toSet())
        assertEquals(6, sub.cells.size)
        assertEquals(0, sub.cells.minOf { it.row })
        assertEquals(0, sub.cells.minOf { it.column })
        assertEquals(sub.rowCount, sub.cells.maxOf { it.row } + 1)
        assertTrue(sub.unplaced.isEmpty())
    }
}
