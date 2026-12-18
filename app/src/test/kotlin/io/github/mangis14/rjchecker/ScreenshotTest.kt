package io.github.mangis14.rjchecker

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.mangis14.rjchecker.core.ClassAvailability
import io.github.mangis14.rjchecker.core.DayOverview
import io.github.mangis14.rjchecker.core.Journey
import io.github.mangis14.rjchecker.core.RouteDetailParser
import io.github.mangis14.rjchecker.core.RouteStatus
import io.github.mangis14.rjchecker.core.StationRef
import io.github.mangis14.rjchecker.core.TrainOption
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.ui.ClassWatchView
import io.github.mangis14.rjchecker.ui.HomeScreen
import io.github.mangis14.rjchecker.ui.ResultScreen
import io.github.mangis14.rjchecker.ui.RjSeatTheme
import io.github.mangis14.rjchecker.ui.SeatsScreen
import io.github.mangis14.rjchecker.ui.SettingsScreen
import io.github.mangis14.rjchecker.ui.Step
import io.github.mangis14.rjchecker.ui.TrainsScreen
import io.github.mangis14.rjchecker.ui.ClassScreen
import io.github.mangis14.rjchecker.ui.UiActions
import io.github.mangis14.rjchecker.ui.UiState
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Vykresli kazdu obrazovku nad realnymi datami (nocny vlak Praha - Kosice) do
 * PNG v app/build/screenshots. Sluzi na kontrolu dizajnu bez telefonu a zaroven
 * overi, ze ziadna obrazovka nad realnymi datami nespadne.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h1400dp-xhdpi")
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { RjSeatTheme(dark = dark) { content() } }
        rule.waitForIdle()
        // captureToImage pod Robolectricom caka na snimku, ktora nepride -
        // koren okna sa preto vykresli rovno do bitmapy
        val root = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val file = File(out, "$name.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private object Noop : UiActions {
        override fun back() = Unit
        override fun dismissError() = Unit
        override fun retry() = Unit
        override fun dismissSnack() = Unit
        override fun setFrom(station: StationRef) = Unit
        override fun setTo(station: StationRef) = Unit
        override fun swapStations() = Unit
        override fun setDate(date: String) = Unit
        override fun pickRecentRoute(from: StationRef, to: StationRef) = Unit
        override fun searchTrains() = Unit
        override fun selectTrain(train: TrainOption) = Unit
        override fun selectCoach(number: Int) = Unit
        override fun selectSeat(seat: Int) = Unit
        override fun askAboutOccupiedSeat(seat: Int) = Unit
        override fun confirmOccupiedSeat() = Unit
        override fun dismissOccupiedSeat() = Unit
        override fun jumpToSeat(coach: Int, seat: Int) = Unit
        override fun toggleWatching() = Unit
        override fun toggleClassWatch(train: TrainOption, seatClass: String) = Unit
        override fun toggleClassWatchTrip(trip: WatchedTrip) = Unit
        override fun stopWatching(tripId: String) = Unit
        override fun openWatched(tripId: String) = Unit
        override fun showClassInfo(key: String) = Unit
        override fun dismissClassInfo() = Unit
        override fun openSettings() = Unit
        override fun refreshHealth() = Unit
        override fun notificationPermissionAsked() = Unit
        override fun sendTestNotification() = Unit
        override fun checkWatchedNow() = Unit
    }

    // ------------------------------------------------------------ data

    private val date = LocalDate.now().plusDays(3).toString()
    private val routeId = "8551447269"

    private val quick: Journey by lazy {
        TestData.quickJourney().apply {
            classPrices = RouteDetailParser.prices(
                Json.parseToJsonElement(File(TestData.root, "routeDetail.json").readText()).jsonObject,
            )
            status = RouteStatus("12 min", "08:27 h", "3", null, emptyList())
        }
    }

    private val section get() = quick.stops.first().section

    private fun coachNamed(part: String): Int =
        section.vehicles.first { it.decks.first().name.contains(part, ignoreCase = true) }.number

    private fun classTrip(cls: String) = WatchedTrip(
        date, TestData.praha.id, TestData.kosice.id, TestData.praha.name, TestData.kosice.name,
        routeId, "21:45", 0, 0, seatClass = cls,
    )

    private fun health(battery: Boolean, hint: String? = null) = NotificationHealth(
        permission = true, popUp = true, batteryUnrestricted = battery, exactAlarms = true,
        lastBackgroundRunMinutes = nowEpochMinutes() - 4, vendorHint = hint,
    )

    /** Trieda s par volnymi miestami - na obrazovke triedy je vtedy co ukazat. */
    private fun classWithFree(): ClassAvailability = quick.availabilityByClass().let { all ->
        all.firstOrNull { it.freeSeats in 1..20 } ?: all.first { it.freeSeats > 0 }
    }
    private fun base(): UiState {
        val today = LocalDate.now()
        val overview = (0..27).associate { d ->
            today.plusDays(d.toLong()).toString() to DayOverview(3, 120 - d * 3, if (d % 6 == 5) null else 19.9 + (d % 4) * 5)
        }.filterKeys { LocalDate.parse(it) <= today.plusDays(9) }
        val cls = quick.availabilityByClass().first().seatClass
        val seatTrip = WatchedTrip(date, TestData.praha.id, TestData.kosice.id, TestData.praha.name, TestData.kosice.name, routeId, "21:45", 6, 32)
        val classTrip = classTrip(cls)
        return UiState(
            stations = TestData.stations,
            stationsLoading = false,
            date = date,
            from = TestData.praha,
            to = TestData.kosice,
            recentRoutes = listOf(TestData.kosice to TestData.praha, TestData.praha to TestData.kosice),
            dayOverview = overview,
            watchedTrips = listOf(classTrip, seatTrip),
            watchStatus = mapOf(
                classTrip.id to WatchStatus(nowEpochMinutes() - 4, "3 voľných · od 24,90 €", null, nowEpochMinutes() - 4),
                seatTrip.id to WatchStatus(nowEpochMinutes() - 50, "okolo teba voľné 1 z 5", "Bez pripojenia k internetu – skúsim znova.", nowEpochMinutes() - 2),
            ),
            health = health(battery = false),
            seatClassTitles = mapOf("C1" to "Relax (2. tr.)", "C0" to "Standard (2. tr.)"),
        )
    }

    private fun trainsState(): UiState {
        val summary = quick.comfortSummary(null)
        val trains = listOf(
            TrainOption("a1", "07:41", "16:12", "", 42, 39.9, false, "08:31 h"),
            TrainOption("a2", "13:41", "22:12", "", 7, 46.9, true, "08:31 h", notices = true),
            TrainOption(routeId, "21:45", "06:12", "", 129, 24.9, false, "08:27 h"),
        )
        val st = base()
        return st.copy(
            step = Step.TRAINS,
            trains = trains,
            comfort = mapOf(routeId to summary, "a1" to summary.copy(status = null, best = null)),
            comfortLoading = true,
            watchedTrips = st.watchedTrips + classTrip(summary.byClass.last().seatClass).copy(routeId = routeId),
        )
    }

    private fun seatsState(coach: Int): UiState {
        val maps = section.vehicles.associate { it.number to quick.coachMap(it.number) }
        val best = quick.recommend(null, 1).first()
        return base().copy(
            step = Step.SEATS,
            train = TrainOption(routeId, "21:45", "06:12", "", 129, 24.9),
            quickSection = section,
            coach = coach,
            coachMaps = maps,
            highlightSeat = best.coach to best.seat,
        )
    }

    // ------------------------------------------------------------ obrazovky

    @Test
    fun home() = shot("01_home") { HomeScreen(base(), Noop) }

    @Test
    fun homeDark() = shot("01_home_dark", dark = true) { HomeScreen(base(), Noop) }

    @Test
    fun homeEmpty() = shot("01_home_empty") {
        HomeScreen(base().copy(watchedTrips = emptyList(), recentRoutes = emptyList(), health = health(true)), Noop)
    }

    @Test
    fun trains() = shot("02_trains") { TrainsScreen(trainsState(), Noop) }

    @Test
    fun seatsCompartment() = shot("03_seats_compartment") { SeatsScreen(seatsState(coachNamed("Bk")), Noop) }

    @Test
    fun seatsOpenCoach() = shot("03_seats_open") { SeatsScreen(seatsState(coachNamed("Astra")), Noop) }

    @Test
    fun seatsDark() = shot("03_seats_dark", dark = true) { SeatsScreen(seatsState(coachNamed("Bk")), Noop) }

    @Test
    fun result() {
        val full = TestData.fullJourney()
        val coach = coachNamed("Bk")
        val seat = section.vehicle(coach)!!.decks.first().seats.first { !it.free }.index
        val analysis = full.analyseSeat(coach, seat)
        val cls = section.vehicle(coach)!!.seatClasses.first()
        val st = seatsState(coach).copy(
            step = Step.RESULT,
            seat = seat,
            analysis = analysis,
            recommendations = full.recommend(cls, 4),
            fullScanDone = true,
            routeStatus = RouteStatus("12 min", null, "3", null, listOf("Výluka Kolín – Pardubice, meškanie do 20 minút.")),
        )
        shot("04_result") { ResultScreen(st, Noop) }
    }

    @Test
    fun classScreen() {
        val row = classWithFree()
        val st = base().copy(
            step = Step.CLASS,
            classResult = ClassWatchView(classTrip(row.seatClass), quick.freeSeatsInClass(row.seatClass), quick.classPrices[row.seatClass]),
        )
        shot("05_class") { ClassScreen(st, Noop) }
    }

    @Test
    fun classSoldOut() {
        val trip = classTrip("C1")
        val st = base().copy(step = Step.CLASS, classResult = ClassWatchView(trip, emptyList(), null))
        shot("05_class_soldout") { ClassScreen(st, Noop) }
    }

    @Test
    fun settings() = shot("06_settings") {
        SettingsScreen(
            base().copy(step = Step.SETTINGS, health = health(false, "Na Xiaomi otvor Nastavenia → Aplikácie → RJ Seat a zapni Autoštart.")),
            Noop,
        ) {}
    }
}
