package io.github.mangis14.rjchecker

import io.github.mangis14.rjchecker.core.ClassPrice
import io.github.mangis14.rjchecker.core.ComfortSummary
import io.github.mangis14.rjchecker.core.DayOverview
import io.github.mangis14.rjchecker.core.Deck
import io.github.mangis14.rjchecker.core.FreeClassSeat
import io.github.mangis14.rjchecker.core.FreeSeatsSection
import io.github.mangis14.rjchecker.core.Journey
import io.github.mangis14.rjchecker.core.JourneyLoader
import io.github.mangis14.rjchecker.core.JourneyStop
import io.github.mangis14.rjchecker.core.RjClient
import io.github.mangis14.rjchecker.core.RouteStatus
import io.github.mangis14.rjchecker.core.SeatAnalysis
import io.github.mangis14.rjchecker.core.SeatClassInfo
import io.github.mangis14.rjchecker.core.SeatPick
import io.github.mangis14.rjchecker.core.SeatSnapshot
import io.github.mangis14.rjchecker.core.StationRef
import io.github.mangis14.rjchecker.core.TrainOption
import io.github.mangis14.rjchecker.core.VehicleStandardInfo
import io.github.mangis14.rjchecker.core.WatchedTrip
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Krok, v ktorom sa uzivatel nachadza. */
enum class Step { PICK_TRIP, PICK_TRAIN, PICK_SEAT, RESULT }

data class UiState(
    val step: Step = Step.PICK_TRIP,
    val busy: Boolean = false,
    val progress: String? = null,
    val error: String? = null,

    val stations: List<StationRef> = emptyList(),
    val date: String = LocalDate.now().toString(),
    val from: StationRef? = null,
    val to: StationRef? = null,

    val trains: List<TrainOption> = emptyList(),
    val train: TrainOption? = null,
    /** pohodlie pre kazdy spoj, kluc je routeId - dopluje sa postupne */
    val comfort: Map<String, ComfortSummary> = emptyMap(),
    val comfortLoading: Boolean = false,

    /** Obsadenost pre cely usek - staci na vyber vozna a miesta (1 volanie). */
    val quickSection: FreeSeatsSection? = null,
    val coach: Int? = null,
    val seat: Int? = null,

    /**
     * Obsadene miesto, na ktore uzivatel klikol - caka na potvrdenie.
     *
     * Vlastne zakupene miesto je z pohladu API obsadene (sedi na nom prave on),
     * takze bez tohto sa hlavny scenar "sleduj susedov mojho miesta" neda
     * vobec spustit.
     */
    val pendingOccupiedSeat: Int? = null,

    val analysis: SeatAnalysis? = null,
    val recommendations: List<SeatPick> = emptyList(),
    val seatClassTitles: Map<String, String> = emptyMap(),
    val watching: Boolean = false,
    /** sledovane spoje - da sa k nim vratit jednym klepnutim */
    val watchedTrips: List<WatchedTrip> = emptyList(),
    /** true = plna analyza (vsetky zastavky) uz prebehla */
    val fullScanDone: Boolean = false,

    /** meskanie, vyluky a nastupiste vybraneho spoja */
    val routeStatus: RouteStatus? = null,
    /** popisy tried z /consts/seatClasses - na dialog "co je Relax" */
    val classInfo: Map<String, SeatClassInfo> = emptyMap(),
    /** kluc triedy, ktorej popis je prave otvoreny v dialogu */
    val classInfoShown: String? = null,
    /** nazvy a popisy standardov voznov (YELLOW, ASTRA, ...) */
    val vehicleStandards: Map<String, VehicleStandardInfo> = emptyMap(),
    /** prehlad dni pre datumovy pas: datum -> najnizsia cena a volne miesta */
    val dayOverview: Map<String, DayOverview> = emptyMap(),

    /**
     * Prehlad sledovanej TRIEDY - co sa zobrazi po klepnuti na sledovanie
     * triedy. Trieda nema vozen ani miesto, takze analyza miesta nedava zmysel;
     * namiesto nej sa ukazu volne miesta triedy s moznostou skocit na analyzu
     * konkretneho.
     */
    val classResult: ClassWatchView? = null,
)

/** Data pre obrazovku sledovanej triedy. */
data class ClassWatchView(
    val trip: WatchedTrip,
    val seats: List<FreeClassSeat>,
    val price: ClassPrice?,
)

class SeatViewModel(app: Application) : AndroidViewModel(app) {

    private val client = RjClient(layoutStore = FileLayoutStore(app))
    private val prefs = TripPrefs(app)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var journey: Journey? = null
    private var stationNames: Map<Long, String> = emptyMap()

    init {
        loadStations()
    }

    private fun fail(e: Throwable) = _state.update {
        it.copy(busy = false, progress = null, error = e.message ?: e.toString())
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun loadStations() = viewModelScope.launch {
        _state.update { it.copy(busy = true) }
        runCatching {
            withContext(Dispatchers.IO) {
                Triple(client.stations(), client.seatClassInfo(), client.vehicleStandards())
            }
        }.onSuccess { (stations, classInfo, standards) ->
            stationNames = stations.associate { it.id to it.name }
            val watched = prefs.trips()
            val saved = watched.lastOrNull()
            _state.update {
                it.copy(
                    busy = false,
                    stations = stations,
                    seatClassTitles = classInfo.mapValues { (_, v) -> v.title },
                    classInfo = classInfo,
                    vehicleStandards = standards,
                    // Praha hl.n. -> Kosice zst. ako rozumny default
                    from = stations.firstOrNull { s -> s.id == (saved?.fromId ?: 372825000L) }
                        ?: stations.firstOrNull { s -> s.id == 372825000L },
                    to = stations.firstOrNull { s -> s.id == (saved?.toId ?: 1763018007L) }
                        ?: stations.firstOrNull { s -> s.id == 1763018007L },
                    date = saved?.date ?: it.date,
                    watchedTrips = watched,
                )
            }
            loadDayOverview()
        }.onFailure { fail(it) }
    }

    fun setDate(date: String) = _state.update { it.copy(date = date) }
    fun setFrom(station: StationRef) {
        _state.update { it.copy(from = station) }
        loadDayOverview()
    }
    fun setTo(station: StationRef) {
        _state.update { it.copy(to = station) }
        loadDayOverview()
    }
    fun swapStations() {
        _state.update { it.copy(from = it.to, to = it.from) }
        loadDayOverview()
    }

    /** Popis triedy (dialog "co je Relax") - otvara sa klepnutim na tag triedy. */
    fun showClassInfo(key: String) = _state.update { it.copy(classInfoShown = key) }
    fun dismissClassInfo() = _state.update { it.copy(classInfoShown = null) }

    private var dayOverviewJob: Job? = null

    /**
     * Prehlad 28 dni pre datumovy pas - najnizsia cena a volne miesta v den.
     *
     * Jeden den = jedno vyhladavanie (male JSON), nacitava sa lenivo na pozadi
     * a vysledky pribudaju po jednom, takze pas nikoho nezdrzuje. Pri zmene
     * trasy sa rozbehnuty prechod zrusi a zacne odznova.
     */
    private fun loadDayOverview() {
        dayOverviewJob?.cancel()
        val s = _state.value
        val from = s.from ?: return
        val to = s.to ?: return
        _state.update { it.copy(dayOverview = emptyMap()) }
        dayOverviewJob = viewModelScope.launch {
            val today = LocalDate.now()
            for (offset in 0..27) {
                val date = today.plusDays(offset.toLong()).toString()
                val overview = withContext(Dispatchers.IO) {
                    runCatching { DayOverview.of(client.directTrains(from.id, to.id, date)) }.getOrNull()
                } ?: continue
                _state.update { it.copy(dayOverview = it.dayOverview + (date to overview)) }
                delay(150)      // slusnost voci API - nie 28 volani v jednej salve
            }
        }
    }

    /** Presun na odporucene miesto - z vysledku sa da rovno skocit na iny navrh. */
    fun jumpToSeat(coach: Int, seat: Int) {
        _state.update { it.copy(coach = coach) }
        selectSeat(seat)
    }
    fun back() = _state.update {
        when (it.step) {
            // prehlad triedy sa otvara priamo z prvej obrazovky, tak sa tam aj vracia
            Step.RESULT ->
                if (it.classResult != null) {
                    it.copy(step = Step.PICK_TRIP, classResult = null, analysis = null, recommendations = emptyList())
                } else {
                    it.copy(step = Step.PICK_SEAT, analysis = null, recommendations = emptyList())
                }
            Step.PICK_SEAT -> it.copy(step = Step.PICK_TRAIN, coach = null, seat = null)
            Step.PICK_TRAIN -> it.copy(step = Step.PICK_TRIP, train = null)
            Step.PICK_TRIP -> it
        }
    }

    fun searchTrains() = viewModelScope.launch {
        val s = _state.value
        val from = s.from ?: return@launch
        val to = s.to ?: return@launch
        _state.update { it.copy(busy = true, error = null, progress = "hladam spoje") }
        runCatching {
            withContext(Dispatchers.IO) { client.directTrains(from.id, to.id, s.date) }
        }.onSuccess { trains ->
            _state.update {
                if (trains.isEmpty()) {
                    it.copy(busy = false, progress = null, error = "V ten den nejde priamy vlak.")
                } else {
                    it.copy(
                        busy = false, progress = null, trains = trains,
                        step = Step.PICK_TRAIN, comfort = emptyMap(),
                    )
                }
            }
            if (trains.isNotEmpty()) loadComfort(trains, from.id, to.id, s.date)
        }.onFailure { fail(it) }
    }

    /**
     * Dopocita ku kazdemu spoju, kolko pokoja nabizi, aby sa uzivatel mohol
     * rozhodnut uz pri vybere casu.
     *
     * Bezi na pozadi a vysledky prichadzaju po jednom - zoznam spojov je
     * zobrazeny hned a nezdrzuje sa cakanim. Na jeden spoj staci jedno volanie
     * obsadenosti, layouty voznov sa medzi spojmi zdielaju z cache klienta.
     */
    private fun loadComfort(trains: List<TrainOption>, fromId: Long, toId: Long, date: String) =
        viewModelScope.launch {
            _state.update { it.copy(comfortLoading = true) }
            for (train in trains) {
                val summary = withContext(Dispatchers.IO) {
                    runCatching {
                        JourneyLoader(client, stationNames).load(
                            routeId = train.routeId,
                            fromStationId = fromId, toStationId = toId,
                            date = date, departure = train.departure,
                            pauseMillis = 0, firstStopOnly = true,
                        ).comfortSummary(seatClass = null)
                    }.getOrNull()
                } ?: continue
                _state.update { it.copy(comfort = it.comfort + (train.routeId to summary)) }
            }
            _state.update { it.copy(comfortLoading = false) }
        }

    /**
     * Rychla faza: obsadenost pre cely usek (1 volanie). Staci na vyber vozna
     * a miesta, takze uzivatel necaka na prechod vsetkymi zastavkami.
     */
    fun selectTrain(train: TrainOption) = viewModelScope.launch {
        val s = _state.value
        val from = s.from ?: return@launch
        val to = s.to ?: return@launch
        _state.update { it.copy(busy = true, error = null, progress = "nacitavam suparvu", train = train) }
        runCatching {
            withContext(Dispatchers.IO) {
                val loader = JourneyLoader(client, stationNames)
                // len vychodzia stanica - rychle
                val quick = loader.load(
                    routeId = train.routeId,
                    fromStationId = from.id,
                    toStationId = to.id,
                    date = s.date,
                    departure = train.departure,
                    pauseMillis = 0,
                    onProgress = { _, _ -> },
                    firstStopOnly = true,
                )
                quick
            }
        }.onSuccess { quick ->
            journey = quick
            _state.update {
                it.copy(
                    busy = false, progress = null, step = Step.PICK_SEAT,
                    quickSection = quick.stops.first().section,
                    routeStatus = quick.status,
                    fullScanDone = false,
                    classResult = null,
                )
            }
        }.onFailure { fail(it) }
    }

    fun selectCoach(number: Int) = _state.update { it.copy(coach = number, seat = null) }

    /**
     * Klik na obsadene miesto. Najcastejsie to je vlastne zakupene miesto -
     * preto sa nezablokuje, ale spyta sa, ci ide o nego, a az potom sa spusti
     * analyza susedov.
     */
    fun askAboutOccupiedSeat(seat: Int) = _state.update { it.copy(pendingOccupiedSeat = seat) }

    fun dismissOccupiedSeat() = _state.update { it.copy(pendingOccupiedSeat = null) }

    fun confirmOccupiedSeat() {
        val seat = _state.value.pendingOccupiedSeat ?: return
        _state.update { it.copy(pendingOccupiedSeat = null) }
        selectSeat(seat)
    }

    /**
     * Pomala faza: prechod vsetkymi zastavkami, aby sa dalo povedat, od ktorej
     * stanice sa ktore susedne miesto uvolni.
     */
    fun selectSeat(seat: Int) = viewModelScope.launch {
        val s = _state.value
        val coach = s.coach ?: return@launch
        val from = s.from ?: return@launch
        val to = s.to ?: return@launch
        val train = s.train ?: return@launch

        _state.update {
            it.copy(seat = seat, step = Step.RESULT, busy = true, progress = "citam vozen", classResult = null)
        }
        // stav tlacitka "Sledovat" musi zodpovedat prave zobrazenemu miestu
        _state.update { it.copy(watching = isCurrentWatched()) }

        // Pozor: analyseSeat si dotahuje SVG layout vozna, takze MUSI bezat na IO -
        // na main threade by to skoncilo NetworkOnMainThreadException.
        val quickAnalysis = withContext(Dispatchers.IO) {
            runCatching { journey?.analyseSeat(coach, seat) }.getOrNull()
        }
        _state.update { it.copy(analysis = quickAnalysis, progress = "zistujem zastavky") }

        runCatching {
            withContext(Dispatchers.IO) {
                val loader = JourneyLoader(client, stationNames)
                val full = loader.load(
                    routeId = train.routeId,
                    fromStationId = from.id,
                    toStationId = to.id,
                    date = s.date,
                    departure = train.departure,
                    onProgress = { done, total ->
                        _state.update { st -> st.copy(progress = "zastavky $done/$total") }
                    },
                )
                val analysis = full.analyseSeat(coach, seat)
                val seatClass = full.stops.first().section.vehicle(coach)
                    ?.seatClasses?.firstOrNull()
                val picks = full.recommend(seatClass, limit = 8)
                Triple(full, analysis, picks)
            }
        }.onSuccess { (full, analysis, picks) ->
            journey = full
            _state.update {
                it.copy(
                    busy = false, progress = null, analysis = analysis,
                    recommendations = picks, fullScanDone = true,
                    routeStatus = full.status,
                )
            }
            analysis?.let { prefs.saveSnapshotIfWatched(it, full, coach, currentTrip()) }
        }.onFailure { fail(it) }
    }

    /** Spoj poskladany z aktualneho vyberu, alebo null ak nie je co sledovat. */
    private fun currentTrip(): WatchedTrip? {
        val s = _state.value
        return WatchedTrip(
            date = s.date,
            fromId = s.from?.id ?: return null,
            toId = s.to?.id ?: return null,
            fromName = s.from?.name ?: return null,
            toName = s.to?.name ?: return null,
            routeId = s.train?.routeId ?: return null,
            departure = s.train?.departure ?: return null,
            coach = s.coach ?: return null,
            seat = s.seat ?: return null,
        )
    }

    /**
     * Stav na porovnanie v dalsom kole. Drzi zoznam volnych miest vo vozni aj
     * prazdne oddiely, aby notifikacia vedela povedat KTORE miesto sa uvolnilo
     * a ci sa neuvolnilo cele kupe.
     */
    private fun TripPrefs.saveSnapshotIfWatched(
        analysis: SeatAnalysis,
        journey: Journey,
        coach: Int,
        trip: WatchedTrip?,
    ) {
        if (trip == null || !isWatching(trip.id)) return
        saveSnapshot(
            trip.id,
            SeatSnapshot.of(
                analysis = analysis,
                coachFreeSeats = journey.stops.firstOrNull()
                    ?.section?.vehicle(coach)?.decks?.firstOrNull()
                    ?.freeSeats?.toSet() ?: emptySet(),
                emptyBays = journey.emptyBaysInCoach(coach),
                notices = journey.status?.notices?.toSet() ?: emptySet(),
            ),
        )
    }

    /** Zapne alebo vypne sledovanie prave zobrazeneho miesta. */
    fun toggleWatching() {
        val app = getApplication<Application>()
        val trip = currentTrip() ?: return
        if (prefs.isWatching(trip.id)) {
            prefs.removeTrip(trip.id)
            if (prefs.trips().isEmpty()) WatchWorker.cancel(app)
        } else {
            prefs.addTrip(trip)
            val current = journey
            _state.value.analysis?.let {
                if (current != null) prefs.saveSnapshotIfWatched(it, current, trip.coach, trip)
            }
            WatchWorker.schedule(app)
        }
        _state.update { it.copy(watchedTrips = prefs.trips(), watching = isCurrentWatched()) }
    }

    /**
     * Zapne sledovanie celej triedy v danom spoji - "daj vediet, ked sa uvolni
     * hocijaky Relax". Netreba na to vybrany vozen ani miesto.
     */
    fun toggleClassWatch(train: TrainOption, seatClass: String, onlyComfortable: Boolean) {
        val s = _state.value
        val from = s.from ?: return
        val to = s.to ?: return
        val app = getApplication<Application>()
        val trip = WatchedTrip(
            date = s.date, fromId = from.id, toId = to.id,
            fromName = from.name, toName = to.name,
            routeId = train.routeId, departure = train.departure,
            coach = 0, seat = 0,
            seatClass = seatClass, onlyComfortable = onlyComfortable,
        )
        if (prefs.isWatching(trip.id)) {
            prefs.removeTrip(trip.id)
            if (prefs.trips().isEmpty()) WatchWorker.cancel(app)
        } else {
            prefs.addTrip(trip)
            WatchWorker.schedule(app)
        }
        _state.update { it.copy(watchedTrips = prefs.trips()) }
    }

    fun isClassWatched(routeId: String, seatClass: String): Boolean =
        _state.value.watchedTrips.any { it.routeId == routeId && it.seatClass == seatClass }

    /** Odobranie spoja zo zoznamu sledovanych. */
    fun stopWatching(tripId: String) {
        prefs.removeTrip(tripId)
        if (prefs.trips().isEmpty()) WatchWorker.cancel(getApplication())
        _state.update { it.copy(watchedTrips = prefs.trips(), watching = isCurrentWatched()) }
    }

    /** Sledujeme prave zobrazene miesto? */
    fun isCurrentWatched(): Boolean = currentTrip()?.let { prefs.isWatching(it.id) } ?: false

    /**
     * Otvori sledovany spoj a miesto - vola sa po kliknuti na notifikaciu.
     *
     * Spoj netreba znovu vyhladavat, routeId aj cas su ulozene, takze sa
     * poskladaju priamo a ide sa hned na analyzu miesta.
     */
    fun openWatchedTrip(coach: Int, seat: Int, tripId: String? = null) {
        val trips = prefs.trips()
        val trip = trips.firstOrNull { it.id == tripId }
            ?: trips.firstOrNull { !it.isClassWatch && it.coach == coach && it.seat == seat }
            ?: trips.lastOrNull()
            ?: return
        // Sledovanie triedy nema vozen ani miesto - analyza miesta 0 by skoncila
        // "Analyza sa nepodarila". Trieda ma vlastny prehlad.
        if (trip.isClassWatch) {
            openWatchedClassTrip(trip)
            return
        }
        _state.update {
            it.copy(
                date = trip.date,
                from = StationRef(trip.fromId, trip.fromName.ifBlank { "odkiaľ" }),
                to = StationRef(trip.toId, trip.toName.ifBlank { "kam" }),
                train = TrainOption(
                    routeId = trip.routeId,
                    departure = trip.departure,
                    arrival = "",
                    departureIso = "",
                    freeSeats = 0,
                ),
                coach = trip.coach,
                trains = emptyList(),
                quickSection = null,
                watching = true,
                error = null,
            )
        }
        journey = null              // stary spoj by dal nespravnu analyzu
        selectSeat(trip.seat)
    }

    /**
     * Prehlad sledovanej triedy: ktore miesta su prave volne, za kolko a ci
     * spoj nieco hlasi. Z kazdeho miesta sa da skocit na analyzu susedov.
     */
    fun openWatchedClassTrip(trip: WatchedTrip) = viewModelScope.launch {
        val seatClass = trip.seatClass ?: return@launch
        _state.update {
            it.copy(
                busy = true, error = null, progress = "načítavam triedu",
                date = trip.date,
                from = StationRef(trip.fromId, trip.fromName.ifBlank { "odkiaľ" }),
                to = StationRef(trip.toId, trip.toName.ifBlank { "kam" }),
                train = TrainOption(
                    routeId = trip.routeId,
                    departure = trip.departure,
                    arrival = "",
                    departureIso = "",
                    freeSeats = 0,
                ),
                coach = null,
                seat = null,
                trains = emptyList(),
            )
        }
        journey = null
        runCatching {
            withContext(Dispatchers.IO) {
                val quick = JourneyLoader(client, stationNames).load(
                    routeId = trip.routeId,
                    fromStationId = trip.fromId,
                    toStationId = trip.toId,
                    date = trip.date,
                    departure = trip.departure,
                    pauseMillis = 0,
                    firstStopOnly = true,
                )
                Triple(quick, quick.freeSeatsInClass(seatClass), quick.classPrices[seatClass])
            }
        }.onSuccess { (quick, free, price) ->
            journey = quick
            _state.update {
                it.copy(
                    busy = false, progress = null, step = Step.RESULT,
                    quickSection = quick.stops.first().section,
                    routeStatus = quick.status,
                    classResult = ClassWatchView(trip, free, price),
                    analysis = null, recommendations = emptyList(),
                    fullScanDone = false,
                )
            }
        }.onFailure { fail(it) }
    }

    /** Zapne/vypne sledovanie triedy z jej prehladu (uz ma hotovy WatchedTrip). */
    fun toggleClassWatchTrip(trip: WatchedTrip) {
        val app = getApplication<Application>()
        if (prefs.isWatching(trip.id)) {
            prefs.removeTrip(trip.id)
            if (prefs.trips().isEmpty()) WatchWorker.cancel(app)
        } else {
            prefs.addTrip(trip)
            WatchWorker.schedule(app)
        }
        _state.update { it.copy(watchedTrips = prefs.trips()) }
    }

    fun decksOf(coach: Int): Deck? =
        _state.value.quickSection?.vehicle(coach)?.decks?.firstOrNull()

    fun stopsOfJourney(): List<JourneyStop> = journey?.stops.orEmpty()
}
