package io.github.mangis14.rjchecker

import io.github.mangis14.rjchecker.core.FreeSeatsParser
import io.github.mangis14.rjchecker.core.Journey
import io.github.mangis14.rjchecker.core.JourneyStop
import io.github.mangis14.rjchecker.core.SeatGeometry
import io.github.mangis14.rjchecker.core.StationRef
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Realne odpovede API z adresara fixtures (nocny vlak Praha - Kosice) pre
 * Android testy - obrazovky sa vykreslia nad skutocnymi datami, nie nad
 * vymyslenymi.
 */
object TestData {

    val root: File by lazy {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidate = File(dir, "fixtures")
            if (File(candidate, "layouts/index.json").isFile) return@lazy candidate
            dir = dir.parentFile
        }
        error("fixtures sa nenasli")
    }

    private val json = Json { ignoreUnknownKeys = true }

    private fun text(path: String) = File(root, path).readText()

    val stations: List<StationRef> by lazy {
        json.parseToJsonElement(text("stations.json")).jsonArray.map {
            val o = it.jsonObject
            StationRef(o.getValue("id").jsonPrimitive.content.toLong(), o.getValue("fullname").jsonPrimitive.content)
        }
    }

    fun station(id: Long): StationRef = stations.firstOrNull { it.id == id } ?: StationRef(id, "stanica $id")

    val praha get() = station(372825000L)
    val kosice get() = station(1763018007L)

    private fun withLayouts(j: Journey) = j.apply {
        layoutProvider = { deck ->
            deck.layoutUrl?.substringAfterLast('/')?.let { file ->
                runCatching { SeatGeometry.parse(text("layouts/$file"), deck.seats.map { s -> s.index }) }.getOrNull()
            }
        }
    }

    /** Spoj s obsadenostou len z vychodzej stanice - ako rychla faza v appke. */
    fun quickJourney(): Journey {
        val section = requireNotNull(FreeSeatsParser.parse(text("freeSeats_praha.json")))
        return withLayouts(Journey(listOf(JourneyStop(praha.id, praha.name, "21:45", 0, section))))
    }

    /** Spoj so vsetkymi zastavkami - aby bolo vidno "uvoľní sa v ...". */
    fun fullJourney(): Journey {
        val byStation = json.parseToJsonElement(text("freeSeats_byStation.json")).jsonObject
        val order = json.parseToJsonElement(text("meta.json")).jsonObject.getValue("stopStationIds").jsonArray
            .map { it.jsonPrimitive.content.toLong() }
        val times = listOf("21:45", "22:01", "22:39", "23:28", "00:12", "01:06", "02:13", "03:40", "04:34", "05:00", "05:56")
        val stops = order.mapIndexedNotNull { i, id ->
            val body = byStation[id.toString()]?.toString() ?: return@mapIndexedNotNull null
            val section = FreeSeatsParser.parse(body) ?: return@mapIndexedNotNull null
            JourneyStop(id, station(id).name, times.getOrElse(i) { "06:00" }, i, section)
        }
        return withLayouts(Journey(stops))
    }
}
