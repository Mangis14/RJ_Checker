package io.github.mangis14.rjchecker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import io.github.mangis14.rjchecker.core.DayOverview
import io.github.mangis14.rjchecker.core.FreeSeatsSection
import io.github.mangis14.rjchecker.core.Journey
import io.github.mangis14.rjchecker.core.JourneyLoader
import io.github.mangis14.rjchecker.core.RjApiException
import io.github.mangis14.rjchecker.core.RjClient
import io.github.mangis14.rjchecker.core.StationRef
import io.github.mangis14.rjchecker.core.TrainOption
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.ui.ClassWatchView
import io.github.mangis14.rjchecker.ui.Step
import io.github.mangis14.rjchecker.ui.UiActions
import io.github.mangis14.rjchecker.ui.UiState
import io.github.mangis14.rjchecker.watch.WatchChecker
import io.github.mangis14.rjchecker.watch.WatchScheduler
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SeatViewModel(app: Application) : AndroidViewModel(app), UiActions {

    private val client = RjClient(layoutStore = FileLayoutStore(app))
    private val prefs = TripPrefs(app)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Nacitany spoj - z neho sa cita analyza miesta aj mapy voznov. */
    private var journey: Journey? = null
    private var stationNames: Map<Long, String> = emptyMap()

    /** Posledna operacia, ktora zlyhala - tlacidlo "Skúsiť znova" ju zopakuje. */
    private var lastFailed: (() -> Unit)? = null

    private var dayOverviewJob: Job? = null
    private var comfortJob: Job? = null
    private var seatJob: Job? = null
    private var mapsJob: Job? = null

    private val app get() = getApplication<Application>()

    init {
        _state.update { it.copy(recentRoutes = prefs.recentRoutes()) }
        refreshWatched()
        refreshHealth()
        loadStations()
        // dobehla kontrola na pozadi -> obnovit "Kontrolované pred X min"
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(WatchScheduler.NOW_WORK).collect { refreshWatched() }
        }
        // casy "pred X min" sa maju posuvat, aj ked sa nic ine nedeje
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                refreshWatched()
            }
        }
    }

    // ------------------------------------------------------------ navigacia

    private fun go(step: Step) = _state.update {
        if (it.step == step) it else it.copy(step = step, backStack = it.backStack + it.step)
    }

    override fun back() {
        val leaving = _state.value.step
        if (leaving == Step.RESULT) seatJob?.cancel()
        _state.update { s ->
            s.copy(
                step = s.backStack.lastOrNull() ?: Step.HOME,
                backStack = s.backStack.dropLast(1),
                error = null,
                busy = false,
                progress = null,
                pendingOccupiedSeat = null,
            )
        }
    }

    private fun friendly(e: Throwable): String = when {
        e is RjApiException && e.status != null -> "Server RegioJetu odpovedal chybou ${e.status}. Skús to o chvíľu."
        e is IOException -> "Nepodarilo sa spojiť so serverom RegioJetu. Skontroluj internet."
        else -> e.message ?: e.toString()
    }

    private fun fail(e: Throwable, retry: () -> Unit) {
        if (e is CancellationException) return
        lastFailed = retry
        _state.update { it.copy(busy = false, progress = null, error = friendly(e)) }
    }

    override fun dismissError() = _state.update { it.copy(error = null) }

    override fun retry() {
        val action = lastFailed ?: return
        lastFailed = null
        _state.update { it.copy(error = null) }
        action()
    }

    override fun dismissSnack() = _state.update { it.copy(snack = null) }

    private fun snack(text: String) = _state.update { it.copy(snack = text) }

    // ------------------------------------------------------------ trasa

    private fun loadStations() {
        viewModelScope.launch {
            _state.update { it.copy(stationsLoading = true) }
            runCatching { withContext(Dispatchers.IO) { client.stations() } }
                .onSuccess { stations ->
                    stationNames = stations.associate { it.id to it.name }
                    val recent = prefs.recentRoutes().firstOrNull()
                    fun find(id: Long?) = id?.let { wanted -> stations.firstOrNull { it.id == wanted } }
                    _state.update {
                        it.copy(
                            stations = stations,
                            stationsLoading = false,
                            // posledna trasa, inak Praha hl.n. -> Kosice zst.
                            from = it.from ?: find(recent?.first?.id) ?: find(PRAHA),
                            to = it.to ?: find(recent?.second?.id) ?: find(KOSICE),
                        )
                    }
                    loadDayOverview()
                }
                .onFailure {
                    _state.update { s -> s.copy(stationsLoading = false) }
                    fail(it) { loadStations() }
                }
            // konstanty zvlast - ich vypadok nesmie zablokovat appku
            runCatching { withContext(Dispatchers.IO) { client.seatClassInfo() } }.onSuccess { info ->
                _state.update { it.copy(classInfo = info, seatClassTitles = info.mapValues { (_, v) -> v.title }) }
            }
            runCatching { withContext(Dispatchers.IO) { client.vehicleStandards() } }.onSuccess { standards ->
                _state.update { it.copy(vehicleStandards = standards) }
            }
        }
    }

    override fun setDate(date: String) = _state.update { it.copy(date = date) }

    override fun setFrom(station: StationRef) {
        _state.update { it.copy(from = station) }
        loadDayOverview()
    }

    override fun setTo(station: StationRef) {
        _state.update { it.copy(to = station) }
        loadDayOverview()
    }

    override fun swapStations() {
        _state.update { it.copy(from = it.to, to = it.from) }
        loadDayOverview()
    }

    override fun pickRecentRoute(from: StationRef, to: StationRef) {
        _state.update { it.copy(from = from, to = to) }
        loadDayOverview()
    }

    /**
     * Prehlad 28 dni pre datumovy pas - najnizsia cena a volne miesta v den.
     * Jeden den = jedno male vyhladavanie, vysledky pribudaju po jednom.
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

    // ------------------------------------------------------------ spoje

    override fun searchTrains() {
        val s = _state.value
        val from = s.from ?: return
        val to = s.to ?: return
        prefs.pushRecentRoute(from, to)
        comfortJob?.cancel()
        _state.update {
            it.copy(
                busy = true, progress = "Hľadám spoje…", error = null,
                trains = emptyList(), comfort = emptyMap(), recentRoutes = prefs.recentRoutes(),
            )
        }
        go(Step.TRAINS)
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { client.directTrains(from.id, to.id, s.date) } }
                .onSuccess { trains ->
                    _state.update { it.copy(busy = false, progress = null, trains = trains) }
                    if (trains.isNotEmpty()) loadComfort(trains, from.id, to.id, s.date)
                }
                .onFailure { fail(it) { searchTrains() } }
        }
    }

    /**
     * Ku kazdemu spoju dopocita pohodlie a ceny tried. Zoznam je zobrazeny
     * hned, vysledky pribudaju po jednom - na spoj staci jedno volanie.
     */
    private fun loadComfort(trains: List<TrainOption>, fromId: Long, toId: Long, date: String) {
        comfortJob = viewModelScope.launch {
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
    }

    // ------------------------------------------------------------ vozen a miesto

    override fun selectTrain(train: TrainOption) {
        seatJob?.cancel()
        mapsJob?.cancel()
        val s = _state.value
        val from = s.from ?: return
        val to = s.to ?: return
        val best = s.comfort[train.routeId]?.best
        _state.update {
            it.copy(
                train = train, quickSection = null, coach = null, coachMaps = emptyMap(),
                highlightSeat = best?.let { b -> b.coach to b.seat },
                busy = true, progress = "Načítavam zloženie vlaku…", error = null, classResult = null,
            )
        }
        go(Step.SEATS)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    JourneyLoader(client, stationNames).load(
                        routeId = train.routeId, fromStationId = from.id, toStationId = to.id,
                        date = s.date, departure = train.departure, pauseMillis = 0, firstStopOnly = true,
                    )
                }
            }.onSuccess { quick ->
                journey = quick
                val section = quick.stops.first().section
                // otvori sa vozen s najpokojnejsim miestom, inak ten s najviac volnymi
                val defaultCoach = best?.coach?.takeIf { section.vehicle(it) != null }
                    ?: section.vehicles.maxByOrNull { v -> v.decks.first().seats.count { it.free } }?.number
                _state.update {
                    it.copy(busy = false, progress = null, quickSection = section, routeStatus = quick.status, coach = defaultCoach)
                }
                loadCoachMaps(quick, section, defaultCoach)
            }.onFailure { fail(it) { selectTrain(train) } }
        }
    }

    /** Mapy vsetkych voznov na pozadi - najprv ten, ktory je prave otvoreny. */
    private fun loadCoachMaps(source: Journey, section: FreeSeatsSection, first: Int?) {
        mapsJob?.cancel()
        val order = section.vehicles.map { it.number }.sortedBy { if (it == first) -1 else it }
        mapsJob = viewModelScope.launch {
            for (number in order) {
                if (_state.value.coachMaps.containsKey(number)) continue
                val map = withContext(Dispatchers.IO) { runCatching { source.coachMap(number) }.getOrNull() }
                _state.update { it.copy(coachMaps = it.coachMaps + (number to map)) }
            }
        }
    }

    override fun selectCoach(number: Int) = _state.update { it.copy(coach = number, seat = null) }

    override fun askAboutOccupiedSeat(seat: Int) = _state.update { it.copy(pendingOccupiedSeat = seat) }

    override fun dismissOccupiedSeat() = _state.update { it.copy(pendingOccupiedSeat = null) }

    override fun confirmOccupiedSeat() {
        val seat = _state.value.pendingOccupiedSeat ?: return
        _state.update { it.copy(pendingOccupiedSeat = null) }
        selectSeat(seat)
    }

    override fun jumpToSeat(coach: Int, seat: Int) {
        _state.update { it.copy(coach = coach) }
        selectSeat(seat)
    }

    /**
     * Analyza miesta v dvoch fazach: rychla (kto sedi okolo) hned z nacitaneho
     * spoja, pomala (kde kto vystupuje) prechodom vsetkymi zastavkami.
     */
    override fun selectSeat(seat: Int) {
        val s = _state.value
        val coach = s.coach ?: return
        val from = s.from ?: return
        val to = s.to ?: return
        val train = s.train ?: return
        seatJob?.cancel()
        _state.update {
            it.copy(
                seat = seat, analysis = null, recommendations = emptyList(), fullScanDone = false,
                scanProgress = null, busy = true, progress = "Čítam vozeň…", error = null,
            )
        }
        go(Step.RESULT)
        seatJob = viewModelScope.launch {
            val quick = journey
            val quickAnalysis = withContext(Dispatchers.IO) {
                runCatching { quick?.analyseSeat(coach, seat) }.getOrNull()
            }
            _state.update { it.copy(analysis = quickAnalysis, progress = "Zisťujem zastávky…") }

            runCatching {
                withContext(Dispatchers.IO) {
                    val full = JourneyLoader(client, stationNames).load(
                        routeId = train.routeId, fromStationId = from.id, toStationId = to.id,
                        date = s.date, departure = train.departure,
                        onProgress = { done, total -> _state.update { st -> st.copy(scanProgress = done to total) } },
                    )
                    val seatClass = full.stops.first().section.vehicle(coach)?.seatClasses?.firstOrNull()
                    Triple(full, full.analyseSeat(coach, seat), full.recommend(seatClass, limit = 6))
                }
            }.onSuccess { (full, analysis, picks) ->
                journey = full
                val section = full.stops.minByOrNull { it.order }!!.section
                _state.update {
                    it.copy(
                        busy = false, progress = null, analysis = analysis ?: quickAnalysis,
                        recommendations = picks.filterNot { p -> p.coach == coach && p.seat == seat },
                        fullScanDone = true, routeStatus = full.status,
                        quickSection = it.quickSection ?: section,
                    )
                }
                // otvorene z notifikacie - mapa vozna este nie je
                if (!_state.value.coachMaps.containsKey(coach)) loadCoachMaps(full, section, coach)
            }.onFailure { e ->
                if (e is CancellationException) return@onFailure
                if (quickAnalysis != null) {
                    _state.update { it.copy(busy = false, progress = null) }
                    snack("Nepodarilo sa zistiť, kde kto vystupuje – ukazujem stav pri odchode.")
                } else {
                    fail(e) { selectSeat(seat) }
                }
            }
        }
    }

    // ------------------------------------------------------------ sledovanie

    private fun refreshWatchedNow() {
        val trips = prefs.trips()
        _state.update { s -> s.copy(watchedTrips = trips, watchStatus = trips.associate { it.id to prefs.status(it.id) }) }
    }

    fun refreshWatched() = refreshWatchedNow()

    /** Zapnutie sledovania: hned prva kontrola (potvrdenie, ze to bezi) a ziadost o povolenie. */
    private fun startWatching(trip: WatchedTrip, message: String) {
        prefs.addTrip(trip)
        WatchScheduler.ensure(app)
        WatchScheduler.checkNow(app)
        refreshWatchedNow()
        if (!Notifier.notificationsEnabled(app)) {
            _state.update { it.copy(askNotificationPermission = true) }
        }
        snack(message)
    }

    override fun stopWatching(tripId: String) {
        prefs.removeTrip(tripId)
        Notifier.cancelFor(app, tripId)
        WatchScheduler.ensure(app)
        refreshWatchedNow()
        snack("Sledovanie zrušené")
    }

    private fun currentSeatTrip(): WatchedTrip? {
        val s = _state.value
        return WatchedTrip(
            date = s.date,
            fromId = s.from?.id ?: return null,
            toId = s.to?.id ?: return null,
            fromName = s.from.name,
            toName = s.to.name,
            routeId = s.train?.routeId ?: return null,
            departure = s.train.departure,
            coach = s.coach ?: return null,
            seat = s.seat ?: return null,
        )
    }

    override fun toggleWatching() {
        val trip = currentSeatTrip() ?: return
        if (prefs.isWatching(trip.id)) stopWatching(trip.id)
        else startWatching(trip, "Sledujem miesto ${trip.seat} – o chvíľu príde potvrdenie")
    }

    override fun toggleClassWatch(train: TrainOption, seatClass: String) {
        val s = _state.value
        val from = s.from ?: return
        val to = s.to ?: return
        toggleClassWatchTrip(
            WatchedTrip(
                date = s.date, fromId = from.id, toId = to.id, fromName = from.name, toName = to.name,
                routeId = train.routeId, departure = train.departure, coach = 0, seat = 0, seatClass = seatClass,
            ),
        )
    }

    override fun toggleClassWatchTrip(trip: WatchedTrip) {
        if (prefs.isWatching(trip.id)) stopWatching(trip.id)
        else startWatching(trip, "Strážim ${trip.label} – o chvíľu príde potvrdenie")
    }

    /** Otvorenie sledovaneho spoja zo zoznamu alebo z notifikacie. */
    override fun openWatched(tripId: String) {
        val trip = prefs.trips().firstOrNull { it.id == tripId } ?: run {
            snack("Toto sledovanie už skončilo")
            return
        }
        journey = null
        seatJob?.cancel()
        mapsJob?.cancel()
        _state.update {
            it.copy(
                date = trip.date,
                from = StationRef(trip.fromId, trip.fromName),
                to = StationRef(trip.toId, trip.toName),
                train = TrainOption(trip.routeId, trip.departure, "", "", 0),
                coach = trip.coach.takeIf { c -> c > 0 },
                trains = emptyList(), quickSection = null, coachMaps = emptyMap(), highlightSeat = null,
                classResult = null, analysis = null, error = null,
                // z notifikacie sa ide vzdy z uvodnej obrazovky
                step = Step.HOME, backStack = emptyList(),
            )
        }
        if (trip.isClassWatch) openWatchedClass(trip) else selectSeat(trip.seat)
    }

    private fun openWatchedClass(trip: WatchedTrip) {
        val seatClass = trip.seatClass ?: return
        _state.update { it.copy(busy = true, progress = "Načítavam triedu…") }
        go(Step.CLASS)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val quick = JourneyLoader(client, stationNames).load(
                        routeId = trip.routeId, fromStationId = trip.fromId, toStationId = trip.toId,
                        date = trip.date, departure = trip.departure, pauseMillis = 0, firstStopOnly = true,
                    )
                    Triple(quick, quick.freeSeatsInClass(seatClass), quick.classPrices[seatClass])
                }
            }.onSuccess { (quick, free, price) ->
                journey = quick
                val section = quick.stops.first().section
                _state.update {
                    it.copy(
                        busy = false, progress = null, quickSection = section, routeStatus = quick.status,
                        classResult = ClassWatchView(trip, free, price),
                    )
                }
                loadCoachMaps(quick, section, free.firstOrNull()?.coach)
            }.onFailure { fail(it) { openWatchedClass(trip) } }
        }
    }

    // ------------------------------------------------------------ triedy

    override fun showClassInfo(key: String) = _state.update { it.copy(classInfoShown = key) }

    override fun dismissClassInfo() = _state.update { it.copy(classInfoShown = null) }

    // ------------------------------------------------------------ notifikacie

    override fun openSettings() {
        refreshHealth()
        go(Step.SETTINGS)
    }

    override fun refreshHealth() = _state.update { it.copy(health = SystemHealth.read(app)) }

    override fun notificationPermissionAsked() = _state.update { it.copy(askNotificationPermission = false) }

    override fun sendTestNotification() {
        val ok = Notifier.postTest(app)
        refreshHealth()
        snack(if (ok) "Skúšobná notifikácia odoslaná" else "Notifikácie sú vypnuté – najprv ich povoľ")
    }

    override fun checkWatchedNow() {
        if (prefs.trips().isEmpty()) {
            snack("Zatiaľ nič nesleduješ")
            return
        }
        if (_state.value.checkingNow) return
        _state.update { it.copy(checkingNow = true) }
        viewModelScope.launch {
            runCatching { WatchChecker.runOnce(app, force = true) }
            _state.update { it.copy(checkingNow = false) }
            refreshWatchedNow()
            refreshHealth()
            val errors = prefs.trips().mapNotNull { prefs.status(it.id).error }
            snack(errors.firstOrNull() ?: "Skontrolované – stav je v zozname sledovaných")
        }
    }

    private companion object {
        const val PRAHA = 372825000L
        const val KOSICE = 1763018007L
    }
}
