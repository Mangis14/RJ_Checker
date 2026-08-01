package io.github.mangis14.rjchecker.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Cena a rezervovatelnost jednej triedy z GET /routes/{id}/simple.
 *
 * @param bookable false znamena, ze triedu sa NEDA rezervovat, aj keby v nej
 *   bolo volne miesto - notifikacia "uvolnil sa Relax" by bola falosny poplach.
 */
data class ClassPrice(
    val seatClass: String,
    val price: Double?,
    val creditPrice: Double?,
    val freeSeats: Int,
    /** akciova (marketingova) cena prave plati */
    val actionPrice: Boolean,
    val bookable: Boolean,
)

/**
 * Stav spoja - meskanie, vyluky a nastupiste.
 *
 * Vsetko su to textove polia priamo z API; appka ich neinterpretuje, len
 * zobrazuje a hlasi ich ZMENU. Delay je napr. "15 min", notices su vety o
 * vylukach a mimoriadnostiach.
 */
data class RouteStatus(
    val delay: String?,
    val travelTime: String?,
    val departurePlatform: String?,
    val arrivalPlatform: String?,
    val notices: List<String>,
) {
    val hasNotices: Boolean get() = notices.isNotEmpty()
}

/**
 * Cita z odpovede GET /routes/{id}/simple to, co sa nevojde do obsadenosti:
 * ceny po triedach a prevadzkovy stav spoja.
 *
 * Odpoved uz appka aj tak stahuje (kvoli sectionId), takze tieto data su
 * zadarmo - ziadne volanie navyse.
 */
object RouteDetailParser {

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.takeIf { it != "null" && it.isNotBlank() }

    private fun JsonObject.num(key: String): Double? = str(key)?.toDoubleOrNull()

    private fun JsonObject.bool(key: String): Boolean? = when (str(key)) {
        "true" -> true
        "false" -> false
        else -> null
    }

    /** Ceny po triedach; kluc je seatClassKey (C0, TRAIN_LOW_COST, ...). */
    fun prices(detail: JsonObject): Map<String, ClassPrice> {
        val classes = detail["priceClasses"] as? JsonArray ?: return emptyMap()
        return classes.mapNotNull { element ->
            val o = element.jsonObject
            val key = o.str("seatClassKey") ?: return@mapNotNull null
            key to ClassPrice(
                seatClass = key,
                price = o.num("price"),
                creditPrice = o.num("creditPrice"),
                freeSeats = o.num("freeSeatsCount")?.toInt() ?: 0,
                // actionPrice je objekt akcie; null (a defenzivne aj false) = akcia neplati
                actionPrice = o["actionPrice"]?.let {
                    it !is JsonPrimitive || it.content !in setOf("null", "false")
                } ?: false,
                bookable = o.bool("bookable") ?: true,
            )
        }.toMap()
    }

    /**
     * Prevadzkovy stav spoja. Meskanie a nastupiste su na urovni useku, texty
     * vyluk tiez - route-level `notices` je len boolean, takze sa cita usek.
     */
    fun status(detail: JsonObject): RouteStatus {
        val section = (detail["sections"] as? JsonArray)?.firstOrNull()?.jsonObject
        val notices = (section?.get("notices") as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) }
            ?: emptyList()
        return RouteStatus(
            delay = detail.str("delay") ?: section?.str("delay"),
            travelTime = detail.str("travelTime") ?: section?.str("travelTime"),
            departurePlatform = section?.str("departurePlatform"),
            arrivalPlatform = section?.str("arrivalPlatform"),
            notices = notices,
        )
    }
}
