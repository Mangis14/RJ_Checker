package io.github.mangis14.rjchecker.core

/** Druh upozornenia - podla neho appka vyberie kanal a ID notifikacie. */
enum class AlertKind {
    /** prva kontrola po zapnuti sledovania - potvrdenie, ze to bezi */
    STARTED,

    /** uvolnene / obsadene miesto - hlavny dovod appky */
    SEATS,

    /** pokles ceny alebo akciova cena */
    PRICE,

    /** nova vyluka alebo mimoriadnost na trase */
    NOTICE,
}

data class WatchAlert(val kind: AlertKind, val title: String, val text: String)

/**
 * Vysledok jednej kontroly sledovaneho spoja.
 *
 * @param snapshot stav, ktory sa ulozi na porovnanie v dalsom kole
 * @param summary kratky stav pre zoznam sledovanych, napr. "12 voľných · od 19,90 €"
 * @param freeSeats pocet volnych miest (trieda) alebo volnych susedov (miesto)
 */
data class WatchEvaluation(
    val snapshot: SeatSnapshot,
    val alerts: List<WatchAlert>,
    val summary: String,
    val freeSeats: Int,
)

/**
 * Rozhoduje, co sa ma po kontrole ohlasit.
 *
 * Cista logika bez Androidu - worker len stiahne data, zavola [evaluate] a
 * vysledne upozornenia zobrazi. Vdaka tomu sa cele rozhodovanie o notifikaciach
 * da otestovat nad realnymi odpovedami API.
 *
 * Pravidla:
 *  - prva kontrola posle potvrdenie (AlertKind.STARTED) - uzivatel tak hned
 *    vidi, ze notifikacie funguju, a nie az pri prvej zmene o par dni
 *  - dalej sa hlasi len skutocna zmena voci poslednemu stavu
 *  - uvolnene miesto sa hlasi, len ked je miest malo ([SCARCE_SEATS]) - pri
 *    triede so 150 volnymi miestami nie je dalsie volne miesto sprava, ale spam
 *  - nerezervovatelna trieda sa nehlasi (falosny poplach), jej miesta sa
 *    ohlasia az ked sa trieda otvori
 */
object WatchEvaluator {

    /** Do tohto poctu volnych miest je kazde dalsie uvolnene miesto sprava. */
    const val SCARCE_SEATS = 10

    /**
     * @param classTitles nazvy tried z API - pre triedy, ktore appka nepozna
     * @return null ak sledovane miesto vo vlaku nie je (zmenena suprava)
     */
    fun evaluate(
        trip: WatchedTrip,
        journey: Journey,
        previous: SeatSnapshot?,
        classTitles: Map<String, String> = emptyMap(),
    ): WatchEvaluation? =
        if (trip.isClassWatch) evaluateClass(trip, journey, previous, classTitles)
        else evaluateSeat(trip, journey, previous)

    private fun delayNote(journey: Journey): String =
        journey.status?.delay?.let { " Vlak mešká $it." }.orEmpty()

    private fun routeLine(trip: WatchedTrip): String =
        "${trip.departure} ${trip.fromName} → ${trip.toName}"

    private fun noticeAlerts(previous: SeatSnapshot?, current: SeatSnapshot): List<WatchAlert> {
        val fresh = SeatWatcher.newNotices(previous, current)
        if (fresh.isEmpty()) return emptyList()
        return listOf(WatchAlert(AlertKind.NOTICE, "Mimoriadnosť na trase", fresh.joinToString(" ")))
    }

    // ------------------------------------------------------------- trieda

    private fun evaluateClass(
        trip: WatchedTrip,
        journey: Journey,
        previous: SeatSnapshot?,
        classTitles: Map<String, String>,
    ): WatchEvaluation {
        val seatClass = requireNotNull(trip.seatClass)
        val name = SeatClassNames.label(seatClass, classTitles[seatClass])
        val free = journey.freeSeatsInClass(seatClass, trip.onlyComfortable)
        val price = journey.classPrices[seatClass]
        val freeKeys = free.map { "${it.coach}-${it.seat}" }.toSet()

        var current = SeatSnapshot(
            seats = emptyMap(),
            freeInCoach = free.size,
            classFreeSeats = freeKeys,
            classPrice = price?.price,
            actionPrice = price?.actionPrice == true,
            notices = journey.status?.notices?.toSet() ?: emptySet(),
        )
        val summary = buildString {
            append(if (free.isEmpty()) "vypredané" else "${free.size} voľných")
            price?.price?.takeIf { free.isNotEmpty() }?.let { append(" · od ${Format.price(it)}") }
        }

        if (previous == null) {
            return WatchEvaluation(
                snapshot = current,
                alerts = listOf(
                    WatchAlert(
                        AlertKind.STARTED,
                        "Sledujem $name",
                        "${routeLine(trip)}. Teraz: $summary. Dám vedieť, keď sa niečo zmení.",
                    ),
                ),
                summary = summary,
                freeSeats = free.size,
            )
        }

        val alerts = mutableListOf<WatchAlert>()
        val freed = SeatWatcher.classSeatsFreed(previous, current)

        if (freed.isNotEmpty() && price?.bookable == false) {
            // Trieda sa neda kupit: miesta sa do snapshotu nezapisu, aby sa
            // ohlasili az ked sa trieda otvori. Ostatne (cena, vyluky) ano.
            current = current.copy(
                classFreeSeats = previous.classFreeSeats,
                freeInCoach = previous.freeInCoach,
            )
        } else if (freed.isNotEmpty() && previous.classFreeSeats.size <= SCARCE_SEATS) {
            val comfortable = free.filter { it.comfortable }.map { "${it.coach}-${it.seat}" }.toSet()
            val wasSoldOut = previous.classFreeSeats.isEmpty()
            val priceNote = price?.price?.let { " Od ${Format.price(it)}." }.orEmpty()
            alerts += WatchAlert(
                AlertKind.SEATS,
                if (wasSoldOut) "$name je znova v predaji" else "$name: uvoľnilo sa miesto",
                SeatWatcher.describeClassSeats(freed, comfortable = comfortable) +
                    ". Spolu ${free.size} voľných.$priceNote${delayNote(journey)}",
            )
        } else if (free.isNotEmpty()) {
            // cena ma zmysel len pri triede, kde sa da kupit
            val drop = SeatWatcher.priceDropped(previous, current)
            if (drop != null) {
                alerts += WatchAlert(
                    AlertKind.PRICE,
                    "$name zlacnel",
                    "Z ${Format.price(drop.from)} na ${Format.price(drop.to)} · ${free.size} voľných.",
                )
            } else if (SeatWatcher.actionPriceAppeared(previous, current)) {
                alerts += WatchAlert(
                    AlertKind.PRICE,
                    "Akciová cena: $name",
                    "Platí akciová cena" +
                        (price?.price?.let { " od ${Format.price(it)}" } ?: "") +
                        " · ${free.size} voľných.",
                )
            }
        }
        alerts += noticeAlerts(previous, current)
        return WatchEvaluation(current, alerts, summary, free.size)
    }

    // ------------------------------------------------------------- miesto

    private fun evaluateSeat(trip: WatchedTrip, journey: Journey, previous: SeatSnapshot?): WatchEvaluation? {
        val analysis = journey.analyseSeat(trip.coach, trip.seat) ?: return null
        val coachFree = journey.stops.minByOrNull { it.order }
            ?.section?.vehicle(trip.coach)?.decks?.firstOrNull()
            ?.freeSeats?.toSet() ?: emptySet()
        val current = SeatSnapshot.of(
            analysis = analysis,
            coachFreeSeats = coachFree,
            emptyBays = journey.emptyBaysInCoach(trip.coach),
            notices = journey.status?.notices?.toSet() ?: emptySet(),
        )
        val freeNeighbours = analysis.neighbours.count { it.freeWholeWay }
        val summary = if (analysis.neighbours.isEmpty()) {
            "vo vozni ${analysis.freeInCoach} voľných"
        } else {
            "okolo teba voľné $freeNeighbours z ${analysis.neighbours.size}"
        }

        if (previous == null) {
            return WatchEvaluation(
                snapshot = current,
                alerts = listOf(
                    WatchAlert(
                        AlertKind.STARTED,
                        "Sledujem vozeň ${trip.coach}, miesto ${trip.seat}",
                        "${routeLine(trip)}. Teraz: $summary. Dám vedieť, keď sa niečo zmení.",
                    ),
                ),
                summary = summary,
                freeSeats = freeNeighbours,
            )
        }

        val alerts = mutableListOf<WatchAlert>()
        val neighbourChanges = SeatWatcher.diff(previous, current)
        val baysFreed = SeatWatcher.baysBecameEmpty(previous, current)
        val freedInCoach = SeatWatcher.coachFreed(previous, current)
        val delay = delayNote(journey)

        // Poradie dolezitosti: cely prazdny oddiel je najsilnejsi signal (da sa
        // presunut a cestovat sam), potom zmena vedla teba, az potom zvysok vozna.
        when {
            baysFreed.isNotEmpty() -> alerts += WatchAlert(
                AlertKind.SEATS,
                "Uvoľnil sa celý oddiel",
                "Vozeň ${trip.coach}: miesta ${baysFreed.first().replace(",", ", ")} sú voľné všetky.$delay",
            )

            neighbourChanges.isNotEmpty() -> {
                val freed = neighbourChanges.filter { it.change == SeatChange.FREED }.map { it.seat }
                val taken = neighbourChanges.filter { it.change == SeatChange.TAKEN }.map { it.seat }
                val parts = buildList {
                    if (freed.isNotEmpty()) add("uvoľnilo sa ${SeatWatcher.describeSeats(freed)}")
                    if (taken.isNotEmpty()) add("obsadilo sa ${SeatWatcher.describeSeats(taken)}")
                }
                alerts += WatchAlert(
                    AlertKind.SEATS,
                    if (freed.isNotEmpty()) "Vedľa teba sa uvoľnilo miesto" else "Vedľa teba si niekto kúpil miesto",
                    "Vozeň ${trip.coach}, tvoje miesto ${trip.seat}: ${parts.joinToString("; ")}.$delay",
                )
            }

            // vo vozni s kopou volnych miest nie je dalsie volne miesto sprava
            freedInCoach.isNotEmpty() && previous.coachFreeSeats.size <= SCARCE_SEATS -> alerts += WatchAlert(
                AlertKind.SEATS,
                "Vo vozni ${trip.coach} sa uvoľnilo miesto",
                "Voľné je teraz ${SeatWatcher.describeSeats(freedInCoach)} " +
                    "(vo vozni spolu ${current.freeInCoach}).$delay",
            )
        }
        alerts += noticeAlerts(previous, current)
        return WatchEvaluation(current, alerts, summary, freeNeighbours)
    }
}
