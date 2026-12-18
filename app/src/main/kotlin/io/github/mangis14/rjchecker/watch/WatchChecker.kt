package io.github.mangis14.rjchecker.watch

import android.content.Context
import io.github.mangis14.rjchecker.FileLayoutStore
import io.github.mangis14.rjchecker.Notifier
import io.github.mangis14.rjchecker.TripPrefs
import io.github.mangis14.rjchecker.core.JourneyLoader
import io.github.mangis14.rjchecker.core.RjApiException
import io.github.mangis14.rjchecker.core.RjClient
import io.github.mangis14.rjchecker.core.WatchDecision
import io.github.mangis14.rjchecker.core.WatchEvaluator
import io.github.mangis14.rjchecker.core.WatchSchedule
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.departureEpochMinutes
import io.github.mangis14.rjchecker.nowEpochMinutes
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Jedna kontrola vsetkych sledovanych spojov.
 *
 * Co a kedy ohlasit rozhoduje [WatchEvaluator] v core (otestovane nad realnymi
 * datami); tu sa len stiahnu data, zobrazia upozornenia a zapise stav.
 */
object WatchChecker {

    /** Budik a zalozny WorkManager mozu prist naraz - kontrola nesmie bezat dvakrat. */
    private val lock = Mutex()

    /** Spoje na tom istom vlaku a useku citaju rovnake data - nacitaju sa raz. */
    private data class JourneyKey(
        val routeId: String,
        val fromId: Long,
        val toId: Long,
        val date: String,
        val departure: String,
    )

    /**
     * @param force skontrolovat vsetky spoje hned, bez ohladu na interval
     *   (tlacidlo "Skontrolovať teraz")
     */
    suspend fun runOnce(context: Context, force: Boolean = false) = lock.withLock {
        val app = context.applicationContext
        val prefs = TripPrefs(app)
        try {
            prefs.lastWorkerRunMinutes = nowEpochMinutes()
            val now = nowEpochMinutes()
            val zone = ZoneId.systemDefault()

            val due = mutableListOf<WatchedTrip>()
            for (trip in prefs.trips()) {
                val decision = WatchSchedule.decide(
                    nowMinutes = now,
                    departureMinutes = trip.departureEpochMinutes(),
                    lastCheckMinutes = prefs.lastCheckMinutes(trip.id),
                    zone = zone,
                )
                when {
                    decision == WatchDecision.STOP -> prefs.removeTrip(trip.id)
                    force || decision == WatchDecision.CHECK -> due.add(trip)
                }
            }

            val client = RjClient(layoutStore = FileLayoutStore(app))
            for ((_, group) in due.groupBy { JourneyKey(it.routeId, it.fromId, it.toId, it.date, it.departure) }) {
                val first = group.first()
                val journey = try {
                    withContext(Dispatchers.IO) {
                        JourneyLoader(client).load(
                            routeId = first.routeId,
                            fromStationId = first.fromId,
                            toStationId = first.toId,
                            date = first.date,
                            departure = first.departure,
                            pauseMillis = 0,
                            firstStopOnly = true,
                        )
                    }
                } catch (e: Exception) {
                    group.forEach { prefs.recordFailure(it.id, humanError(e)) }
                    continue
                }
                for (trip in group) {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            WatchEvaluator.evaluate(trip, journey, prefs.loadSnapshot(trip.id))
                        }
                        if (result == null) {
                            prefs.recordFailure(trip.id, "Miesto už v súprave nie je – vlak mohol zmeniť zloženie.")
                            continue
                        }
                        result.alerts.forEach { Notifier.post(app, trip, it) }
                        prefs.saveSnapshot(trip.id, result.snapshot)
                        prefs.recordSuccess(trip.id, result.summary)
                    } catch (e: Exception) {
                        prefs.recordFailure(trip.id, humanError(e))
                    }
                }
            }
        } finally {
            // aj po chybe - inak by sa dalsia kontrola uz nikdy nenaplanovala
            if (prefs.trips().isEmpty()) WatchScheduler.cancelAll(app) else WatchScheduler.scheduleNextAlarm(app)
        }
    }

    private fun humanError(e: Exception): String = when {
        e is RjApiException && e.status != null -> "Server RegioJetu odpovedal chybou ${e.status}."
        e is IOException -> "Bez pripojenia k internetu – skúsim znova."
        else -> "Kontrola zlyhala: ${e.message ?: e.javaClass.simpleName}"
    }
}
