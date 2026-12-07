package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Cheptel. */
internal object FlockKnowledge {
    private val waterBase = mapOf("ewe_dry" to 3.0, "ewe_gest" to 4.0, "ewe_lact" to 6.0, "ram" to 4.0, "ewe_lamb" to 2.5, "ram_lamb" to 3.0, "lamb" to 1.0)
    private val waterMult = mapOf("winter" to 0.8, "spring" to 1.0, "summer" to 1.6, "autumn" to 1.0)
    private val space = mapOf("ewe_dry" to 1.3, "ewe_gest" to 1.5, "ewe_lact" to 1.8, "ram" to 2.0, "ewe_lamb" to 0.9, "ram_lamb" to 1.0, "lamb" to 0.5)
    private val spaceMult = mapOf("pastoral" to 0.6, "agropastoral" to 0.8, "intensive" to 1.0, "feedlot" to 0.9)
    private val straw = mapOf("ewe_dry" to 0.4, "ewe_gest" to 0.5, "ewe_lact" to 0.6, "ram" to 0.5, "ewe_lamb" to 0.3, "ram_lamb" to 0.3, "lamb" to 0.4)
    private val strawMult = mapOf("winter" to 1.5, "spring" to 1.0, "summer" to 0.5, "autumn" to 1.0)
    private val hoofMonths = mapOf("pastoral" to 6, "agropastoral" to 4, "intensive" to 3, "feedlot" to 3)
    private val fenceCm = mapOf("ewe_dry" to 110, "ewe_gest" to 110, "ewe_lact" to 110, "ram" to 120, "ewe_lamb" to 100, "ram_lamb" to 105, "lamb" to 90)
    private val quarDays = mapOf("local" to 21, "market" to 28, "import" to 40, "show" to 30)
    private val origins4 = listOf("local", "market", "import", "show")
    private val teeth = mapOf("newborn" to 0, "suckling" to 0, "weaned" to 0, "hogget" to 2, "young_adult" to 4, "adult" to 6, "aged" to 8)
    private val checks4 = listOf("purchase", "sale", "culling", "inventory")
    private val cullReasons4 = listOf("teeth", "udder", "feet", "fertility")
    private val groupSizes7 = listOf("g10", "g20", "g30", "g40", "g50", "g75", "g100")
    private val ramPer = mapOf("ram_lamb" to 15, "hogget" to 25, "adult" to 40, "aged" to 25)
    private val durations4 = listOf("short", "medium", "long", "verylong")
    private val transportSpace = mapOf("ewe_dry" to 0.30, "ewe_gest" to 0.35, "ewe_lact" to 0.35, "ram" to 0.40, "ewe_lamb" to 0.22, "ram_lamb" to 0.25, "lamb" to 0.15)
    private val vectors4 = listOf("visitors", "vehicles", "tools", "dogs")
    private val places7 = listOf("farm_gate", "barn_door", "quarantine", "pasture", "feed_store", "lambing", "market")
    private val predators4 = listOf("dog", "jackal", "wolf", "eagle")
    private val orientations4 = listOf("north", "south", "east", "west")
    private val records7 = listOf("birth", "mating", "weighing", "treatment", "sale", "death", "movement")
    private val climates4 = listOf("arid", "semi_arid", "humid", "mountain")

    val families: List<TipFamily> = listOf(
        fam("water_need", NUTRITION, "th_water", ESSENTIAL, S.NRC, S.INRA,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("l" to n(waterBase.getValue(p["c"]!!) * waterMult.getValue(p["s"]!!))) }),
        fam("trough_flow", WELFARE, "th_water", RECOMMENDED, S.MERCK, S.FAWC,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("h" to if (p["c"] == "lamb") "35" else "55") }),
        fam("bcs_check", HEALTH, "th_monitoring", ESSENTIAL, S.INRA, S.PUGH,
            grid("c" to CLASSES7, "m" to MOMENTS4) { p ->
                val t = when (p["m"]) { "before_mating" -> 3.25; "late_gest" -> 3.25; "weaning" -> 2.75; else -> 3.0 }
                p + ("b" to n(t))
            }),
        fam("quarantine_new", HEALTH, "th_biosecurity", ESSENTIAL, S.PUGH, S.SARGISON,
            grid("c" to CLASSES7, "o" to origins4) { p -> p + ("d" to quarDays.getValue(p["o"]!!).toString()) }),
        fam("hoof_trim", HEALTH, "th_hoof", RECOMMENDED, S.SARGISON, S.MERCK,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("mo" to hoofMonths.getValue(p["sy"]!!).toString()) }),
        fam("space_allow", WELFARE, "th_housing", ESSENTIAL, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("m2" to n(space.getValue(p["c"]!!) * spaceMult.getValue(p["sy"]!!))) }),
        fam("bedding", WELFARE, "th_housing", RECOMMENDED, S.FAWC,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("kg" to n(straw.getValue(p["c"]!!) * strawMult.getValue(p["s"]!!))) }),
        fam("heat_stress", HEALTH, "th_climate", ESSENTIAL, S.MERCK, S.NRC,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("x" to if (p["s"] == "summer") "50" else "20") }),
        fam("cold_stress", HEALTH, "th_climate", ESSENTIAL, S.PUGH, S.FAWC,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("t" to if (p["c"] == "lamb") "10" else "-5") }),
        fam("ear_tag", MANAGEMENT, "th_id", ESSENTIAL, S.WOAH, S.MERCK,
            grid("c" to CLASSES7, "sy" to SYSTEMS4)),
        fam("rfid", MANAGEMENT, "th_id", RECOMMENDED, S.WOAH, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("f" to "134.2") }),
        fam("age_teeth", MANAGEMENT, "th_id", ADVANCED, S.MERCK,
            grid("a" to AGES7, "k" to checks4) { p -> p + ("te" to teeth.getValue(p["a"]!!).toString()) }),
        fam("cull_criteria", MANAGEMENT, "th_culling", RECOMMENDED, S.SARGISON, S.FAO,
            grid("a" to AGES7, "r" to cullReasons4)),
        fam("ram_ratio", REPRODUCTION, "th_mating", ESSENTIAL, S.PUGH, S.SARGISON,
            grid("ra" to RAMAGES4, "g" to groupSizes7) { p ->
                val cap = ramPer.getValue(p["ra"]!!)
                val size = p["g"]!!.removePrefix("g").toInt()
                p + ("nr" to kotlin.math.ceil(size / cap.toDouble()).toInt().toString())
            }),
        fam("flight_zone", WELFARE, "th_behavior", RECOMMENDED, S.FAWC,
            grid("c" to CLASSES7, "sy" to SYSTEMS4)),
        fam("handling", WELFARE, "th_behavior", ESSENTIAL, S.FAWC, S.MERCK,
            grid("c" to CLASSES7, "m" to MOMENTS4)),
        fam("mixing", WELFARE, "th_behavior", RECOMMENDED, S.SARGISON,
            grid("c" to CLASSES7, "sy" to SYSTEMS4)),
        fam("transport", WELFARE, "th_transport", ESSENTIAL, S.WOAH, S.FAWC,
            grid("c" to CLASSES7, "du" to durations4) { p -> p + ("m2" to n(transportSpace.getValue(p["c"]!!))) }),
        fam("biosecurity_entry", HEALTH, "th_biosecurity", ESSENTIAL, S.WOAH, S.SARGISON,
            grid("v" to vectors4, "pl" to places7)),
        fam("carcass", HEALTH, "th_biosecurity", ESSENTIAL, S.WOAH, S.PUGH,
            grid("c" to CLASSES7, "s" to SEASONS4)),
        fam("fence", MANAGEMENT, "th_housing", RECOMMENDED, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("cm" to fenceCm.getValue(p["c"]!!).toString()) }),
        fam("predator", MANAGEMENT, "th_housing", ADVANCED, S.FAO,
            grid("c" to CLASSES7, "pr" to predators4) { p ->
                p + ("sy" to if (p["pr"] == "eagle" || p["pr"] == "wolf") "pastoral" else "agropastoral")
            }),
        fam("shelter", MANAGEMENT, "th_housing", RECOMMENDED, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "or" to orientations4) { p ->
                p + ("s" to if (p["or"] == "north" || p["or"] == "east") "winter" else "summer")
            }),
        fam("records", DATA, "th_records", ESSENTIAL, S.FAO, S.WOAH,
            grid("re" to records7, "sy" to SYSTEMS4)),
        fam("breed_fit", GENETICS, "th_breeds", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "cl" to climates4)),
    )
}