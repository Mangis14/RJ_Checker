package io.github.mangis14.rjchecker

import android.content.Context
import io.github.mangis14.rjchecker.core.SeatSnapshot
import io.github.mangis14.rjchecker.core.SeatSnapshotCodec
import io.github.mangis14.rjchecker.core.StationRef
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.core.WatchedTripCodec

/**
 * Cas odjazdu ako minuty od epochy, alebo null ak sa neda urcit.
 *
 * Podla toho sa rozhoduje, ako casto kontrolovat a kedy sledovanie skoncit.
 */
fun WatchedTrip.departureEpochMinutes(): Long? = runCatching {
    java.time.LocalDateTime.of(
        java.time.LocalDate.parse(date),
        java.time.LocalTime.parse(departure),
    ).atZone(java.time.ZoneId.systemDefault()).toEpochSecond() / 60
}.getOrNull()

fun nowEpochMinutes(): Long = System.currentTimeMillis() / 60_000

/**
 * Vysledok poslednej kontroly jedneho sledovaneho spoja - ukazuje sa v zozname
 * sledovanych, aby bolo vidno, ze sledovanie naozaj bezi.
 *
 * @param lastCheckMinutes posledna USPESNA kontrola (minuty od epochy)
 * @param error text poslednej chyby; null ak posledny pokus vysiel
 */
data class WatchStatus(
    val lastCheckMinutes: Long?,
    val summary: String?,
    val error: String?,
    val lastAttemptMinutes: Long?,
)

/**
 * Ulozenie sledovanych spojov, poslednej znamej obsadenosti a stavu kontrol.
 *
 * Spojov moze byt viac naraz - cesta tam aj spat, pripadne dva kandidatske
 * vlaky. Kazdy ma vlastny snapshot pod vlastnym klucom, aby sa zmeny hlasili
 * nezavisle a prve kolo daneho spoja nehlasilo zmenu.
 */
class TripPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("rjseat", Context.MODE_PRIVATE)

    // --- sledovane spoje ------------------------------------------------

    fun trips(): List<WatchedTrip> = WatchedTripCodec.decode(prefs.getString(KEY_TRIPS, null))

    /** Prida spoj, alebo nahradi rovnaky (podla id). Novy spoj ide na zaciatok. */
    fun addTrip(trip: WatchedTrip) {
        val updated = listOf(trip) + trips().filter { it.id != trip.id }
        prefs.edit().putString(KEY_TRIPS, WatchedTripCodec.encode(updated)).apply()
    }

    /** Odoberie spoj aj jeho ulozeny stav. */
    fun removeTrip(id: String) {
        val remaining = trips().filter { it.id != id }
        prefs.edit()
            .putString(KEY_TRIPS, WatchedTripCodec.encode(remaining))
            .remove(snapshotKey(id))
            .remove("$PREFIX_CHECK$id").remove("$PREFIX_ATTEMPT$id")
            .remove("$PREFIX_SUMMARY$id").remove("$PREFIX_ERROR$id")
            .apply()
    }

    fun isWatching(id: String): Boolean = trips().any { it.id == id }

    // --- posledny znamy stav pre jeden spoj -----------------------------

    /** Bez ulozeneho stavu by notifikacia isla pri kazdom kole. */
    fun saveSnapshot(tripId: String, snapshot: SeatSnapshot) {
        prefs.edit().putString(snapshotKey(tripId), SeatSnapshotCodec.encode(snapshot)).apply()
    }

    fun loadSnapshot(tripId: String): SeatSnapshot? =
        SeatSnapshotCodec.decode(prefs.getString(snapshotKey(tripId), null))

    private fun snapshotKey(tripId: String) = "snapshot-$tripId"

    // --- stav kontrol ---------------------------------------------------

    fun recordSuccess(tripId: String, summary: String) {
        val now = nowEpochMinutes()
        prefs.edit()
            .putLong("$PREFIX_CHECK$tripId", now)
            .putLong("$PREFIX_ATTEMPT$tripId", now)
            .putString("$PREFIX_SUMMARY$tripId", summary)
            .remove("$PREFIX_ERROR$tripId")
            .apply()
    }

    fun recordFailure(tripId: String, error: String) {
        prefs.edit()
            .putLong("$PREFIX_ATTEMPT$tripId", nowEpochMinutes())
            .putString("$PREFIX_ERROR$tripId", error)
            .apply()
    }

    fun status(tripId: String): WatchStatus = WatchStatus(
        lastCheckMinutes = prefs.getLong("$PREFIX_CHECK$tripId", -1).takeIf { it >= 0 },
        summary = prefs.getString("$PREFIX_SUMMARY$tripId", null),
        error = prefs.getString("$PREFIX_ERROR$tripId", null),
        lastAttemptMinutes = prefs.getLong("$PREFIX_ATTEMPT$tripId", -1).takeIf { it >= 0 },
    )

    fun lastCheckMinutes(tripId: String): Long? =
        prefs.getLong("$PREFIX_CHECK$tripId", -1).takeIf { it >= 0 }

    /** Kedy naposledy bezala kontrola na pozadi (akakolvek) - pre diagnostiku. */
    var lastWorkerRunMinutes: Long?
        get() = prefs.getLong(KEY_WORKER_RUN, -1).takeIf { it >= 0 }
        set(value) {
            prefs.edit().apply { if (value == null) remove(KEY_WORKER_RUN) else putLong(KEY_WORKER_RUN, value) }.apply()
        }

    // --- posledne trasy ---------------------------------------------------

    /** Posledne hladane trasy, najnovsia prva - na rychly vyber na uvodnej obrazovke. */
    fun recentRoutes(): List<Pair<StationRef, StationRef>> =
        prefs.getString(KEY_ROUTES, null).orEmpty().split("\n").mapNotNull { line ->
            val f = line.split("|")
            if (f.size != 4) return@mapNotNull null
            val a = f[0].toLongOrNull() ?: return@mapNotNull null
            val b = f[2].toLongOrNull() ?: return@mapNotNull null
            StationRef(a, f[1]) to StationRef(b, f[3])
        }

    fun pushRecentRoute(from: StationRef, to: StationRef) {
        val clean = { s: String -> s.replace("|", " ").replace("\n", " ") }
        val updated = (listOf(from to to) + recentRoutes().filter { it.first.id != from.id || it.second.id != to.id })
            .take(MAX_ROUTES)
        prefs.edit().putString(
            KEY_ROUTES,
            updated.joinToString("\n") { (a, b) -> "${a.id}|${clean(a.name)}|${b.id}|${clean(b.name)}" },
        ).apply()
    }

    private companion object {
        const val KEY_TRIPS = "trips"
        const val KEY_ROUTES = "recent-routes"
        const val KEY_WORKER_RUN = "worker-last-run"
        const val PREFIX_CHECK = "last-check-"
        const val PREFIX_ATTEMPT = "last-attempt-"
        const val PREFIX_SUMMARY = "last-summary-"
        const val PREFIX_ERROR = "last-error-"
        const val MAX_ROUTES = 4
    }
}
