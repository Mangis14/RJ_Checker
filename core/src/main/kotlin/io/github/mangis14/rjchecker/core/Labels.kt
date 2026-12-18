package io.github.mangis14.rjchecker.core

import java.util.Locale

/**
 * Ludske nazvy tried. Kluce z API su technicke (C0, C1, TRAIN_LOW_COST), takze
 * sa prekladaju - "Uvolnil sa Relax" povie viac ako "Uvolnil sa C1".
 *
 * Zije v core, aby notifikacie (worker) aj UI pouzivali ten isty nazov.
 * Neznamy kluc dostane nazov z API, alebo surovy kluc - radsej surovy kluc ako
 * nespravny nazov.
 */
object SeatClassNames {

    private val standard = setOf("C0", "TRAIN_STANDARD_PL", "TRAIN_R23_STANDARD", "TRAIN_R8_STANDARD")
    private val relax = setOf("C1", "TRAIN_R23_RELAX")
    private val business = setOf("C2", "TRAIN_1ST_CLASS", "TRAIN_R23_BUSINESS")
    private val lowCost = setOf("TRAIN_LOW_COST", "TRAIN_2ND_CLASS", "TRAIN_R23_LOW_COST")

    fun label(key: String, apiTitle: String? = null): String = when {
        key in standard -> "Standard"
        key == "TRAIN_STANDARD_PLUS" -> "Standard PLUS"
        key in relax -> "Relax"
        key in business -> "Business"
        key in lowCost -> "Low cost"
        key.startsWith("TRAIN_COUCHETTE") -> couchette(key)
        key.startsWith("BUS_") -> apiTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "Bus"
        else -> apiTitle?.trim()?.takeIf { it.isNotEmpty() } ?: key
    }

    /**
     * Lozkove triedy. Nazvy z API su duplicitne (BUSINESS aj BUSINESS_4 su
     * "Lôžko – vlastné kupé"), rozdiel je len v kluci: cislo = pocet lozok
     * v kupe, WOMEN = len pre zeny. Bez toho by v zozname boli dve rovnake
     * triedy s inou obsadenostou.
     */
    private fun couchette(key: String): String {
        val beds = Regex("""_(\d)(?:_|$)""").find(key)?.groupValues?.get(1)
        val base = when {
            key.contains("STANDARD") -> "Ležadlo"
            key.contains("BUSINESS") -> "Vlastné kupé"
            else -> "Lôžko"
        }
        return buildString {
            append(base)
            beds?.let { append(" · $it lôžka") }
            if (key.contains("WOMEN")) append(" · ženy")
        }
    }

    /** Hrube zaradenie triedy - podla neho sa vyberie farba tagu v UI. */
    enum class Tier { LOW_COST, STANDARD, RELAX, BUSINESS, SLEEPER, OTHER }

    fun tier(key: String): Tier = when {
        key in standard || key == "TRAIN_STANDARD_PLUS" -> Tier.STANDARD
        key in relax -> Tier.RELAX
        key in business -> Tier.BUSINESS
        key in lowCost -> Tier.LOW_COST
        key.startsWith("TRAIN_COUCHETTE") -> Tier.SLEEPER
        else -> Tier.OTHER
    }
}

/** Formatovanie cisel pre uzivatela - jedno miesto, nech sa ceny nelisia. */
object Format {
    private val sk = Locale("sk")

    /** 24.9 -> "24,90 €". Ceny prichadzaju v mene klienta (EUR). */
    fun price(value: Double): String = String.format(sk, "%.2f €", value)

    /** 24.9 -> "24,90€" - do uzkych prvkov (datumovy pas). */
    fun priceCompact(value: Double): String = String.format(sk, "%.2f€", value)

    /** "pred 5 min", "pred 2 h", "práve teraz" - ako dávno bola kontrola. */
    fun ago(minutes: Long): String = when {
        minutes < 1 -> "práve teraz"
        minutes < 60 -> "pred $minutes min"
        minutes < 24 * 60 -> "pred ${minutes / 60} h"
        else -> "pred ${minutes / (24 * 60)} d"
    }
}
