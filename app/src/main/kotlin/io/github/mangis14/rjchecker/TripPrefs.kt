package io.github.mangis14.rjchecker

import android.content.Context
import io.github.mangis14.rjchecker.core.SeatSnapshot
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.core.WatchedTripCodec

/**
 * Cas odjazdu ako minuty od epochy, alebo null ak sa neda urcit.
 *
 * Podla toho sa rozhoduje, ci sledovanie este ma zmysel - bez toho by worker
 * tahal data aj tyzdne po skoncenej ceste.
 */
fun WatchedTrip.departureEpochMinutes(): Long? = runCatching {
    java.time.LocalDateTime.of(
        java.time.LocalDate.parse(date),
        java.time.LocalTime.parse(departure),
    ).atZone(java.time.ZoneId.systemDefault()).toEpochSecond() / 60
}.getOrNull()

/**
 * Ulozenie sledovanych spojov a poslednej znamej obsadenosti.
 *
 * Spojov moze byt viac naraz - cesta tam aj spat, pripadne dva kandidatske
 * vlaky. Kazdy ma vlastny snapshot pod vlastnym klucom, aby sa zmeny hlasili
 * nezavisle a prve kolo daneho spoja nehlasilo nic.
 */
class TripPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("rjseat", Context.MODE_PRIVATE)

    // --- sledovane spoje ------------------------------------------------

    fun trips(): List<WatchedTrip> = WatchedTripCodec.decode(prefs.getString(KEY_TRIPS, null))

    /** Prida spoj, alebo nahradi rovnaky (podla id). */
    fun addTrip(trip: WatchedTrip) {
        val updated = trips().filter { it.id != trip.id } + trip
        prefs.edit().putString(KEY_TRIPS, WatchedTripCodec.encode(updated)).apply()
    }

    /** Odoberie spoj aj jeho ulozeny stav. */
    fun removeTrip(id: String) {
        val remaining = trips().filter { it.id != id }
        prefs.edit()
            .putString(KEY_TRIPS, WatchedTripCodec.encode(remaining))
            .remove(snapshotKey(id))
            .apply()
    }

    /** Sleduje sa uz tento spoj a miesto (resp. trieda)? */
    fun isWatching(id: String): Boolean = trips().any { it.id == id }

    /** Zmaze vsetko vratane ulozenych stavov. */
    fun clearAll() = prefs.edit().clear().apply()

    // --- posledny znamy stav pre jeden spoj -----------------------------

    /** Bez ulozeneho stavu by notifikacia isla pri kazdom kole. */
    fun saveSnapshot(tripId: String, snapshot: SeatSnapshot) {
        prefs.edit().putString(
            snapshotKey(tripId),
            listOf(
                snapshot.seats.entries.joinToString(",") { "${it.key}=${it.value}" },
                snapshot.freeInCoach.toString(),
                snapshot.coachFreeSeats.sorted().joinToString(","),
                snapshot.emptyBays.joinToString(";"),
                snapshot.classFreeSeats.joinToString(";"),
                snapshot.classPrice?.toString().orEmpty(),
                if (snapshot.actionPrice) "1" else "0",
                // texty vyluk su volny text - oddelovace sa escapuju
                snapshot.notices.joinToString(";") { escNotice(it) },
            ).joinToString("|"),
        ).apply()
    }

    /** Posledny ulozeny stav spoja, alebo null ak sa este nekontroloval. */
    fun loadSnapshot(tripId: String): SeatSnapshot? {
        val raw = prefs.getString(snapshotKey(tripId), null) ?: return null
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

    private fun escNotice(text: String) = text
        .replace("%", "%25").replace("|", "%7C").replace(";", "%3B")

    private fun unescNotice(text: String) = text
        .replace("%3B", ";").replace("%7C", "|").replace("%25", "%")

    /** Poradove cislo prebudenia - podla neho sa preskakuju kontroly. */
    fun nextTick(): Int {
        val tick = prefs.getInt("tick", 0)
        prefs.edit().putInt("tick", tick + 1).apply()
        return tick
    }

    private fun snapshotKey(tripId: String) = "snapshot-$tripId"

    private companion object {
        const val KEY_TRIPS = "trips"
    }
}
