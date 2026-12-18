package io.github.mangis14.rjchecker.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Ulozeny stav sledovania musi prezit cestu do SharedPreferences a spat. */
class SeatSnapshotCodecTest {

    @Test
    fun `plny snapshot prezije cestu tam a spat`() {
        val s = SeatSnapshot(
            seats = mapOf(31 to true, 33 to false),
            freeInCoach = 7,
            coachFreeSeats = setOf(12, 31, 45),
            emptyBays = setOf("1,2,3,4,5,6", "11,12"),
            classFreeSeats = setOf("5-32", "3-11"),
            classPrice = 19.9,
            actionPrice = true,
            notices = setOf("Výluka Kolín | Pardubice; náhradná doprava 50 %"),
        )
        assertEquals(s, SeatSnapshotCodec.decode(SeatSnapshotCodec.encode(s)))
    }

    @Test
    fun `prazdny snapshot prezije cestu tam a spat`() {
        val s = SeatSnapshot(seats = emptyMap())
        assertEquals(s, SeatSnapshotCodec.decode(SeatSnapshotCodec.encode(s)))
    }

    @Test
    fun `stary zaznam so 4 polami sa nacita`() {
        // format pred pridanim tried a cien - sledovanie po update nesmie zmiznut
        val s = assertNotNull(SeatSnapshotCodec.decode("31=true,33=false|3|12,31|1,2,3,4"))
        assertEquals(mapOf(31 to true, 33 to false), s.seats)
        assertEquals(setOf(12, 31), s.coachFreeSeats)
        assertNull(s.classPrice)
        assertEquals(emptySet(), s.notices)
    }

    @Test
    fun `poskodeny zaznam vrati null`() {
        assertNull(SeatSnapshotCodec.decode(null))
        assertNull(SeatSnapshotCodec.decode(""))
        assertNull(SeatSnapshotCodec.decode("nieco|ine"))
    }
}
