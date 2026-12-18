package io.github.mangis14.rjchecker.core

/** Jedno miesto v mriezke mapy vozna. Rady idu pozdlz vozna, stlpce naprieč. */
data class SeatCell(val seat: Int, val row: Int, val column: Int)

/**
 * Mapa vozna na vykreslenie - realne rozlozenie miest odvodene zo SVG layoutu.
 *
 * Cisty datovy typ bez Androidu: UI z neho len kresli stvorceky. Vdaka tomu sa
 * da otestovat, ze sa ziadne dve miesta neprekryvaju a ze sa nestratilo
 * ziadne miesto, ktore hlasi API.
 *
 * @param aisleAfterColumn stlpec, za ktorym ide ulicka; null = vozen bez ulicky
 *   medzi miestami (kupe - chodbicka vedie vedla oddielov)
 * @param rowGroup pre kazdy rad cislo skupiny; susedne rady s rovnakym cislom
 *   patria do jedneho oddielu (kupe, stolik) a kreslia sa tesne pri sebe
 * @param hasBays vozen ma oddiely - medzi skupinami sa kresli medzera
 * @param unplaced miesta, ktore sa do mriezky nezmestili (layout ich nema,
 *   alebo by sa prekryli). UI ich ukaze zvlast, aby sa nestratili.
 */
data class CoachMap(
    val rowCount: Int,
    val columnCount: Int,
    val aisleAfterColumn: Int?,
    val cells: List<SeatCell>,
    val rowGroup: List<Int>,
    val hasBays: Boolean,
    val unplaced: List<Int>,
) {
    private val bySeat: Map<Int, SeatCell> by lazy { cells.associateBy { it.seat } }

    fun cell(seat: Int): SeatCell? = bySeat[seat]

    /**
     * Vyrez mapy len s danymi miestami - napr. oddiel okolo vlastneho miesta.
     * Rady a stlpce sa precisluju od nuly, ulicka sa zachova, ak padne dovnutra.
     */
    fun subMap(seats: Set<Int>): CoachMap {
        val kept = cells.filter { it.seat in seats }
        if (kept.isEmpty()) return CoachMap(0, 0, null, emptyList(), emptyList(), false, seats.sorted())
        val rows = kept.map { it.row }.distinct().sorted()
        val cols = kept.map { it.column }.distinct().sorted()
        val rowIndex = rows.withIndex().associate { (i, r) -> r to i }
        val colIndex = cols.withIndex().associate { (i, c) -> c to i }
        val aisle = aisleAfterColumn?.let { a ->
            // ulicka ostava, len ked su miesta na oboch jej stranach
            if (cols.any { it <= a } && cols.any { it > a }) cols.indexOfLast { it <= a } else null
        }
        return CoachMap(
            rowCount = rows.size,
            columnCount = cols.size,
            aisleAfterColumn = aisle,
            cells = kept.map { SeatCell(it.seat, rowIndex.getValue(it.row), colIndex.getValue(it.column)) },
            rowGroup = rows.map { rowGroup[it] },
            hasBays = hasBays,
            unplaced = (seats - kept.map { it.seat }.toSet()).sorted(),
        )
    }

    companion object {

        /**
         * Postavi mapu z odvodenej topologie.
         *
         * @param apiSeats miesta, ktore hlasi API - kazde musi skoncit bud
         *   v mriezke, alebo v [unplaced]
         */
        fun of(layout: CoachLayout, apiSeats: List<Int>): CoachMap {
            val taken = HashSet<Pair<Int, Int>>()
            val cells = mutableListOf<SeatCell>()
            val unplaced = mutableListOf<Int>()
            for (seat in apiSeats.distinct().sorted()) {
                val row = layout.seatRow[seat]
                val col = layout.seatColumn[seat]
                if (row == null || col == null || !taken.add(row to col)) {
                    unplaced.add(seat)
                    continue
                }
                cells.add(SeatCell(seat, row, col))
            }

            // Skupiny radov: rady, ktorych miesta patria do toho isteho oddielu,
            // dostanu rovnake cislo. Rady bez oddielu maju kazdy vlastnu skupinu.
            val rowCount = layout.rows.size
            val groups = IntArray(rowCount)
            var group = -1
            var previousBay: List<Int>? = null
            for (r in 0 until rowCount) {
                val bay = layout.seatRow.entries
                    .firstOrNull { it.value == r && layout.seatBay[it.key] != null }
                    ?.let { layout.seatBay[it.key] }
                if (bay == null || bay != previousBay) group++
                groups[r] = group
                previousBay = bay
            }

            return CoachMap(
                rowCount = rowCount,
                columnCount = layout.columns.size,
                aisleAfterColumn = layout.aisleAfterColumn,
                cells = cells,
                rowGroup = groups.toList(),
                hasBays = layout.seatBay.isNotEmpty(),
                unplaced = unplaced,
            )
        }
    }
}
