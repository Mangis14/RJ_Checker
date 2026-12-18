package io.github.mangis14.rjchecker.core

import kotlin.test.Test
import kotlin.test.assertEquals

/** Nazvy tried - kazda trieda vo vlaku musi mat iny nazov, inak sa nedaju rozlisit. */
class SeatClassNamesTest {

    @Test
    fun `zakladne triedy`() {
        assertEquals("Standard", SeatClassNames.label("C0"))
        assertEquals("Relax", SeatClassNames.label("C1"))
        assertEquals("Business", SeatClassNames.label("C2"))
        assertEquals("Low cost", SeatClassNames.label("TRAIN_LOW_COST"))
    }

    @Test
    fun `lozkove triedy z realneho nocneho vlaku su kazda ina`() {
        val keys = listOf(
            "TRAIN_COUCHETTE_BUSINESS", "TRAIN_COUCHETTE_BUSINESS_4", "TRAIN_COUCHETTE_RELAX",
            "TRAIN_COUCHETTE_RELAX_3", "TRAIN_COUCHETTE_RELAX_3_WOMEN", "TRAIN_COUCHETTE_RELAX_FOR_WOMEN",
            "TRAIN_COUCHETTE_STANDARD",
        )
        val labels = keys.map { SeatClassNames.label(it) }
        assertEquals(keys.size, labels.toSet().size, "duplicitne nazvy: $labels")
        assertEquals("Lôžko · 3 lôžka · ženy", SeatClassNames.label("TRAIN_COUCHETTE_RELAX_3_WOMEN"))
        assertEquals("Vlastné kupé · 4 lôžka", SeatClassNames.label("TRAIN_COUCHETTE_BUSINESS_4"))
        assertEquals("Ležadlo", SeatClassNames.label("TRAIN_COUCHETTE_STANDARD"))
    }

    @Test
    fun `nezname triedy berie z API, inak surovy kluc`() {
        assertEquals("Nová trieda", SeatClassNames.label("XYZ", " Nová trieda "))
        assertEquals("XYZ", SeatClassNames.label("XYZ"))
    }
}
