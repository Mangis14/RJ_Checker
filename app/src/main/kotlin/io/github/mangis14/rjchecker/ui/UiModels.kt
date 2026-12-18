package io.github.mangis14.rjchecker.ui

import io.github.mangis14.rjchecker.NotificationHealth
import io.github.mangis14.rjchecker.WatchStatus
import io.github.mangis14.rjchecker.core.ClassPrice
import io.github.mangis14.rjchecker.core.CoachMap
import io.github.mangis14.rjchecker.core.ComfortSummary
import io.github.mangis14.rjchecker.core.DayOverview
import io.github.mangis14.rjchecker.core.FreeClassSeat
import io.github.mangis14.rjchecker.core.FreeSeatsSection
import io.github.mangis14.rjchecker.core.RouteStatus
import io.github.mangis14.rjchecker.core.SeatAnalysis
import io.github.mangis14.rjchecker.core.SeatClassInfo
import io.github.mangis14.rjchecker.core.SeatPick
import io.github.mangis14.rjchecker.core.StationRef
import io.github.mangis14.rjchecker.core.TrainOption
import io.github.mangis14.rjchecker.core.VehicleStandardInfo
import io.github.mangis14.rjchecker.core.WatchedTrip
import java.time.LocalDate

/** Obrazovka appky. */
enum class Step { HOME, TRAINS, SEATS, RESULT, CLASS, SETTINGS }

/** Data pre obrazovku sledovanej triedy. */
data class ClassWatchView(
    val trip: WatchedTrip,
    val seats: List<FreeClassSeat>,
    val price: ClassPrice?,
)

/**
 * Cely stav UI na jednom mieste. Obrazovky z neho len kreslia - nic si
 * nepamataju samy, takze sa daju vykreslit aj v testoch bez siete.
 */
data class UiState(
    val step: Step = Step.HOME,
    /** kam sa vrati tlacidlo spat */
    val backStack: List<Step> = emptyList(),

    val busy: Boolean = false,
    val progress: String? = null,
    val error: String? = null,
    /** kratka sprava dole na obrazovke ("Sledovanie zapnuté") */
    val snack: String? = null,

    // --- trasa
    val stations: List<StationRef> = emptyList(),
    val stationsLoading: Boolean = true,
    val date: String = LocalDate.now().toString(),
    val from: StationRef? = null,
    val to: StationRef? = null,
    val recentRoutes: List<Pair<StationRef, StationRef>> = emptyList(),
    /** datum -> najnizsia cena a volne miesta pre datumovy pas */
    val dayOverview: Map<String, DayOverview> = emptyMap(),

    // --- spoje
    val trains: List<TrainOption> = emptyList(),
    val train: TrainOption? = null,
    /** pohodlie pre kazdy spoj, kluc je routeId - dopluje sa postupne */
    val comfort: Map<String, ComfortSummary> = emptyMap(),
    val comfortLoading: Boolean = false,

    // --- vozen a miesto
    /** obsadenost pre cely usek - staci na vyber vozna a miesta (1 volanie) */
    val quickSection: FreeSeatsSection? = null,
    val coach: Int? = null,
    /** mapy voznov podla cisla; chybajuci kluc = este sa nacitava, null hodnota = neda sa */
    val coachMaps: Map<Int, CoachMap?> = emptyMap(),
    /** najpokojnejsie miesto vlaku - zvyrazni sa na mape */
    val highlightSeat: Pair<Int, Int>? = null,
    /** obsadene miesto, na ktore uzivatel klikol - caka na potvrdenie, ze je jeho */
    val pendingOccupiedSeat: Int? = null,

    val seat: Int? = null,
    val analysis: SeatAnalysis? = null,
    val recommendations: List<SeatPick> = emptyList(),
    /** true = plna analyza (vsetky zastavky) uz prebehla */
    val fullScanDone: Boolean = false,
    /** priebeh plnej analyzy (hotove, celkovo) */
    val scanProgress: Pair<Int, Int>? = null,
    val routeStatus: RouteStatus? = null,

    // --- trieda
    val classResult: ClassWatchView? = null,

    // --- konstanty
    val seatClassTitles: Map<String, String> = emptyMap(),
    val classInfo: Map<String, SeatClassInfo> = emptyMap(),
    val classInfoShown: String? = null,
    val vehicleStandards: Map<String, VehicleStandardInfo> = emptyMap(),

    // --- sledovanie
    val watchedTrips: List<WatchedTrip> = emptyList(),
    val watchStatus: Map<String, WatchStatus> = emptyMap(),
    val health: NotificationHealth? = null,
    /** appka ma poziadat o povolenie notifikacii (po zapnuti sledovania) */
    val askNotificationPermission: Boolean = false,
    val checkingNow: Boolean = false,
) {
    /** Sledujeme prave zobrazene miesto? */
    val watchingCurrentSeat: Boolean
        get() = watchedTrips.any {
            !it.isClassWatch && it.routeId == train?.routeId && it.coach == coach && it.seat == seat
        }

    fun isClassWatched(routeId: String, seatClass: String): Boolean =
        watchedTrips.any { it.routeId == routeId && it.seatClass == seatClass }
}

/** Vsetko, co mozu obrazovky urobit. Implementuje ViewModel; v testoch prazdny objekt. */
interface UiActions {
    fun back()
    fun dismissError()
    fun retry()
    fun dismissSnack()

    fun setFrom(station: StationRef)
    fun setTo(station: StationRef)
    fun swapStations()
    fun setDate(date: String)
    fun pickRecentRoute(from: StationRef, to: StationRef)
    fun searchTrains()

    fun selectTrain(train: TrainOption)
    fun selectCoach(number: Int)
    fun selectSeat(seat: Int)
    fun askAboutOccupiedSeat(seat: Int)
    fun confirmOccupiedSeat()
    fun dismissOccupiedSeat()
    fun jumpToSeat(coach: Int, seat: Int)

    fun toggleWatching()
    fun toggleClassWatch(train: TrainOption, seatClass: String)
    fun toggleClassWatchTrip(trip: WatchedTrip)
    fun stopWatching(tripId: String)
    fun openWatched(tripId: String)

    fun showClassInfo(key: String)
    fun dismissClassInfo()

    fun openSettings()
    fun refreshHealth()
    fun notificationPermissionAsked()
    fun sendTestNotification()
    fun checkWatchedNow()
}
