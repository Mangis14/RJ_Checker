package io.github.mangis14.rjchecker.core

/** Smer zmeny obsadenosti miesta medzi dvoma kolami sledovania. */
enum class SeatChange { FREED, TAKEN }

/** Jedna ohlasitelna zmena: ktore miesto a ktorym smerom. */
data class SeatAlert(val seat: Int, val change: SeatChange)

/**
 * Stav v jednom okamihu - vstup pre porovnanie medzi kolami.
 *
 * @param seats obsadenost susedov sledovaneho miesta
 * @param coachFreeSeats vsetky volne miesta vo vozni. Drzi sa cely zoznam, nie
 *   len pocet, aby notifikacia vedela povedat KTORE miesto sa uvolnilo - samotny
 *   pocet cloveku nepovie, kam si ma sadnut.
 */
data class SeatSnapshot(
    val seats: Map<Int, Boolean>,
    val freeInCoach: Int = 0,
    val coachFreeSeats: Set<Int> = emptySet(),
    /** oddiely s volnym kazdym miestom, zapisane ako "31,32,33,34,35,36" */
    val emptyBays: Set<String> = emptySet(),
    /** volne miesta sledovanej triedy v celom vlaku, zapisane ako "5-32" */
    val classFreeSeats: Set<String> = emptySet(),
    /** cena sledovanej triedy; null = nezname (starsi snapshot, chyba v API) */
    val classPrice: Double? = null,
    /** akciova cena prave platila */
    val actionPrice: Boolean = false,
    /** texty vyluk a mimoriadnosti na trase - hlasia sa len NOVE */
    val notices: Set<String> = emptySet(),
) {
    companion object {
        fun of(
            analysis: SeatAnalysis,
            coachFreeSeats: Set<Int> = emptySet(),
            emptyBays: Set<String> = emptySet(),
            notices: Set<String> = emptySet(),
        ): SeatSnapshot = SeatSnapshot(
            seats = analysis.neighbours.associate { it.seat to it.freeWholeWay },
            freeInCoach = analysis.freeInCoach,
            coachFreeSeats = coachFreeSeats,
            emptyBays = emptyBays,
            notices = notices,
        )
    }
}

/**
 * Porovnanie dvoch kol sledovania - z toho vznikaju notifikacie v appke.
 *
 * Plati jedno pravidlo: prve kolo nesmie ohlasit nic. Inak by appka pri kazdom
 * spusteni vypalila notifikaciu o zmene, ktora sa nestala.
 */
object SeatWatcher {

    /**
     * Zmeny na sledovanych susednych miestach.
     *
     * Miesto, ktore v predchadzajucom stave nebolo, sa neberie ako zmena -
     * vozen sa mohol vymenit alebo API vratilo iny rozsah miest, a to nie je
     * udalost, kvoli ktorej ma zmysel budit uzivatela.
     */
    fun diff(previous: SeatSnapshot?, current: SeatSnapshot): List<SeatAlert> {
        if (previous == null) return emptyList()
        return current.seats.mapNotNull { (seat, free) ->
            val before = previous.seats[seat] ?: return@mapNotNull null   // nove miesto nie je zmena
            when {
                before == free -> null
                free -> SeatAlert(seat, SeatChange.FREED)
                else -> SeatAlert(seat, SeatChange.TAKEN)
            }
        }.sortedBy { it.seat }
    }

    /** Vypredany spoj, v ktorom sa nieco uvolnilo (storno). */
    fun soldOutOpenedUp(previous: SeatSnapshot, current: SeatSnapshot): Boolean =
        previous.freeInCoach == 0 && current.freeInCoach > 0

    /**
     * Ktore miesta vo vozni sa oproti minulemu kolu uvolnili.
     *
     * Bez predchadzajuceho stavu nevraca nic - inak by prve kolo ohlasilo ako
     * "uvolnene" vsetky volne miesta vo vozni.
     */
    fun coachFreed(previous: SeatSnapshot?, current: SeatSnapshot): List<Int> {
        if (previous == null) return emptyList()
        return (current.coachFreeSeats - previous.coachFreeSeats).sorted()
    }

    /**
     * Oddiely, ktore sa oproti minulemu kolu uplne vyprazdnili.
     *
     * Toto je najsilnejsi signal: cele prazdne kupe alebo stolik znamena, ze sa
     * da presunut a cestovat sam. Ma preto prednost pred jednotlivymi miestami.
     */
    fun baysBecameEmpty(previous: SeatSnapshot?, current: SeatSnapshot): List<String> {
        if (previous == null) return emptyList()
        return (current.emptyBays - previous.emptyBays).sorted()
    }

    /**
     * Miesta sledovanej triedy, ktore sa oproti minulemu kolu uvolnili.
     *
     * Vracia zapisy "vozen-miesto", zoradene, aby sa dali priamo vypisat.
     */
    fun classSeatsFreed(previous: SeatSnapshot?, current: SeatSnapshot): List<String> {
        if (previous == null) return emptyList()
        return (current.classFreeSeats - previous.classFreeSeats).sortedWith(
            compareBy(
                { it.substringBefore('-').toIntOrNull() ?: 0 },
                { it.substringAfter('-').toIntOrNull() ?: 0 },
            ),
        )
    }

    /**
     * "5-32" -> "vozeň 5, miesto 32", pripadne s poznamkou o volnom susedovi.
     *
     * Pohodlie sa oznacuje, NEfiltruje: pri vypredanej triede clovek potrebuje
     * vediet o kazdom uvolnenom mieste, aj keby vedla neho niekto sedel.
     */
    fun describeClassSeats(
        keys: List<String>,
        max: Int = 4,
        comfortable: Set<String> = emptySet(),
    ): String {
        if (keys.isEmpty()) return ""
        val shown = keys.take(max).joinToString("; ") { key ->
            val coach = key.substringBefore('-')
            val seat = key.substringAfter('-')
            val note = if (key in comfortable) " (aj vedľa voľné)" else ""
            "vozeň $coach, miesto $seat$note"
        }
        return if (keys.size <= max) shown else "$shown +${keys.size - max} ďalších"
    }

    /** Pokles ceny sledovanej triedy medzi dvoma kolami. */
    data class PriceDrop(val from: Double, val to: Double)

    /**
     * Klesla cena triedy oproti minulemu kolu?
     *
     * Prve kolo (previous == null) ani kolo bez znamej predoslej ceny nehlasi
     * nic - inak by sa "poklesom" stala uz prva zistena cena.
     */
    fun priceDropped(previous: SeatSnapshot?, current: SeatSnapshot): PriceDrop? {
        val before = previous?.classPrice ?: return null
        val now = current.classPrice ?: return null
        return if (now < before) PriceDrop(before, now) else null
    }

    /** Akciova cena sa objavila (v minulom kole nebola). */
    fun actionPriceAppeared(previous: SeatSnapshot?, current: SeatSnapshot): Boolean =
        previous != null && !previous.actionPrice && current.actionPrice

    /**
     * Vyluky a mimoriadnosti, ktore v minulom kole neboli.
     *
     * Porovnavaju sa cele texty - API neposiela ziadne id, ale texty su
     * stabilne, takze rovnaka vyluka sa druhykrat nehlasi.
     */
    fun newNotices(previous: SeatSnapshot?, current: SeatSnapshot): List<String> {
        if (previous == null) return emptyList()
        return (current.notices - previous.notices).sorted()
    }

    /** Cisla miest do textu notifikacie, dlhy zoznam sa skrati. */
    fun describeSeats(seats: List<Int>, max: Int = 6): String {
        if (seats.isEmpty()) return ""
        if (seats.size <= max) return seats.joinToString(", ")
        return seats.take(max).joinToString(", ") + " +${seats.size - max} ďalších"
    }
}
