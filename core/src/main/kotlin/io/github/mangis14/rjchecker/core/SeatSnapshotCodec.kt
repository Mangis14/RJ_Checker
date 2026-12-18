package io.github.mangis14.rjchecker.core

/**
 * Prevod [SeatSnapshot] na jeden riadok textu a spat (pre SharedPreferences).
 *
 * Format je spatne kompatibilny: starsie zaznamy maju len 4 alebo 5 poli a
 * nacitaju sa s prazdnymi hodnotami namiesto chyby - uzivatel tak po update
 * appky neprisiel o rozbehnute sledovanie.
 *
 * Polia oddeluje "|":
 *  0 susedia "31=true,33=false"
 *  1 pocet volnych vo vozni
 *  2 volne miesta vo vozni "12,31"
 *  3 prazdne oddiely "1,2,3,4,5,6;11,12"
 *  4 volne miesta triedy "5-32;3-11"
 *  5 cena triedy
 *  6 akciova cena "1"/"0"
 *  7 texty vyluk (escapovane)
 */
object SeatSnapshotCodec {

    private fun escNotice(text: String) = text
        .replace("%", "%25").replace("|", "%7C").replace(";", "%3B")

    private fun unescNotice(text: String) = text
        .replace("%3B", ";").replace("%7C", "|").replace("%25", "%")

    fun encode(snapshot: SeatSnapshot): String = listOf(
        snapshot.seats.entries.joinToString(",") { "${it.key}=${it.value}" },
        snapshot.freeInCoach.toString(),
        snapshot.coachFreeSeats.sorted().joinToString(","),
        snapshot.emptyBays.joinToString(";"),
        snapshot.classFreeSeats.joinToString(";"),
        snapshot.classPrice?.toString().orEmpty(),
        if (snapshot.actionPrice) "1" else "0",
        snapshot.notices.joinToString(";") { escNotice(it) },
    ).joinToString("|")

    /** @return null pre poskodeny alebo prilis kratky zaznam */
    fun decode(raw: String?): SeatSnapshot? {
        if (raw.isNullOrEmpty()) return null
        val parts = raw.split("|")
        if (parts.size < 4) return null
        val seats = parts[0].split(",").mapNotNull { part ->
            val kv = part.split("=").takeIf { it.size == 2 } ?: return@mapNotNull null
            kv[0].toIntOrNull()?.let { it to (kv[1] == "true") }
        }.toMap()
        return SeatSnapshot(
            seats = seats,
            freeInCoach = parts[1].toIntOrNull() ?: 0,
            coachFreeSeats = parts[2].split(",").mapNotNull { it.trim().toIntOrNull() }.toSet(),
            emptyBays = parts[3].split(";").filter { it.isNotBlank() }.toSet(),
            classFreeSeats = parts.getOrNull(4)
                ?.split(";")?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
            classPrice = parts.getOrNull(5)?.toDoubleOrNull(),
            actionPrice = parts.getOrNull(6) == "1",
            notices = parts.getOrNull(7)
                ?.split(";")?.filter { it.isNotBlank() }?.map { unescNotice(it) }?.toSet()
                ?: emptySet(),
        )
    }
}
