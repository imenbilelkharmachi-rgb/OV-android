package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Reproduction. */
internal object ReproductionKnowledge {
    private val flushGain = mapOf("thin" to 20, "fair" to 15, "good" to 8, "fat" to 0)
    private val gestBase = mapOf("barbarine" to 150, "ouled_djellal" to 150, "dman" to 148, "timahdite" to 150, "sardi" to 150, "merinos" to 150, "suffolk" to 147)
    private val litterAdj = mapOf("single" to 1, "twin" to -1, "triplet" to -2, "quad" to -3)
    private val steamPct = mapOf("single" to 30, "twin" to 50, "triplet" to 60, "quad" to 70)
    private val isolation4 = listOf("iso2", "iso4", "iso6", "iso8")
    private val detectMethods4 = listOf("harness", "teaser", "visual", "camera")
    private val detectMoments7 = listOf("dawn", "morning", "noon", "afternoon", "dusk", "night", "continuous")
    private val detectRate = mapOf("dawn" to 70, "morning" to 55, "noon" to 25, "afternoon" to 40, "dusk" to 65, "night" to 45, "continuous" to 90)
    private val groupSizes7 = listOf("g10", "g20", "g30", "g40", "g50", "g75", "g100")
    private val ramChecks7 = listOf("testicles", "scrotum", "feet", "teeth", "body", "libido", "semen")
    private val scrotal = mapOf("ram_lamb" to 24, "hogget" to 28, "adult" to 32, "aged" to 30)
    private val semen4 = listOf("fresh", "chilled", "frozen", "sexed")
    private val heatStages7 = listOf("onset", "h6", "h12", "h18", "h24", "h30", "end")
    private val diagMethods4 = listOf("ultrasound", "blood", "palpation", "return_heat")
    private val diagDays7 = listOf("d18", "d25", "d30", "d40", "d50", "d60", "d90")
    private val abortCauses4 = listOf("chlamydia", "toxo", "campylobacter", "border")
    private val months7 = listOf("m1", "m2", "m3", "m4", "m5", "m6", "m7")
    private val toxoRisks4 = listOf("cats", "feed", "water", "rodents")
    private val places7 = listOf("farm_gate", "barn_door", "quarantine", "pasture", "feed_store", "lambing", "market")
    private val flockStatus4 = listOf("naive", "endemic", "vaccinated", "outbreak")
    private val prepTasks7 = listOf("deworm", "feet", "vaccinate", "bcs", "teeth", "minerals", "flush")
    private val prepWeeks4 = listOf("pw6", "pw4", "pw2", "pw1")
    private val intervalTargets7 = listOf("i8", "i9", "i10", "i11", "i12", "i14", "i18")
    private val parity4 = listOf("p1", "p2", "p3", "p4")
    private val prolif = mapOf("barbarine" to 1.25, "ouled_djellal" to 1.15, "dman" to 2.4, "timahdite" to 1.2, "sardi" to 1.15, "merinos" to 1.2, "suffolk" to 1.7)
    private val traits7 = listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool")
    private val matings7 = listOf("father_daughter", "full_sib", "half_sib", "cousin", "uncle_niece", "unrelated", "rotation")
    private val inbreedF = mapOf("father_daughter" to 25.0, "full_sib" to 25.0, "half_sib" to 12.5, "cousin" to 6.25, "uncle_niece" to 12.5, "unrelated" to 0.0, "rotation" to 1.0)
    private val generations4 = listOf("gen1", "gen2", "gen3", "gen4")
    private val postChecks4 = listOf("appetite", "discharge", "udder", "temperature")
    private val involutionSigns4 = listOf("lochia", "tone", "size", "infection")
    private val latitudes4 = listOf("equatorial", "subtropical", "temperate", "high")

    val families: List<TipFamily> = listOf(
        fam("flushing", NUTRITION, "th_mating", ESSENTIAL, S.INRA, S.NRC,
            grid("bc" to BCS4, "br" to BREEDS7) { p -> p + ("pc" to flushGain.getValue(p["bc"]!!).toString()) }),
        fam("cycle_length", REPRODUCTION, "th_cycle", ESSENTIAL, S.PUGH, S.INRA,
            grid("br" to BREEDS7, "s" to SEASONS4) { p -> p + ("d" to "17") }),
        fam("heat_duration", REPRODUCTION, "th_cycle", RECOMMENDED, S.PUGH,
            grid("br" to BREEDS7, "s" to SEASONS4) { p -> p + ("h" to if (p["br"] == "dman") "36" else "30") }),
        fam("gestation_length", REPRODUCTION, "th_gestation", ESSENTIAL, S.INRA, S.PUGH,
            grid("br" to BREEDS7, "li" to LITTER4) { p -> p + ("d" to (gestBase.getValue(p["br"]!!) + litterAdj.getValue(p["li"]!!)).toString()) }),
        fam("steaming_up", NUTRITION, "th_gestation", ESSENTIAL, S.INRA, S.NRC,
            grid("li" to LITTER4, "w" to WEEKS7) { p -> p + ("pc" to steamPct.getValue(p["li"]!!).toString()) }),
        fam("male_effect", REPRODUCTION, "th_cycle", RECOMMENDED, S.PUGH, S.INRA,
            grid("iso" to isolation4, "br" to BREEDS7)),
        fam("heat_detect", REPRODUCTION, "th_mating", ESSENTIAL, S.SARGISON, S.PUGH,
            grid("me" to detectMethods4, "mo" to detectMoments7) { p -> p + ("pc" to detectRate.getValue(p["mo"]!!).toString()) }),
        fam("mating_duration", MANAGEMENT, "th_mating", RECOMMENDED, S.SARGISON,
            grid("sy" to SYSTEMS4, "g" to groupSizes7) { p -> p + ("d" to "42") }),
        fam("group_size", MANAGEMENT, "th_mating", RECOMMENDED, S.SARGISON, S.FAO,
            grid("g" to groupSizes7, "s" to SEASONS4)),
        fam("ram_exam", HEALTH, "th_fertility", ESSENTIAL, S.PUGH, S.SARGISON,
            grid("ra" to RAMAGES4, "ch" to ramChecks7)),
        fam("scrotal_circ", HEALTH, "th_fertility", RECOMMENDED, S.PUGH,
            grid("ra" to RAMAGES4, "br" to BREEDS7) { p -> p + ("cm" to scrotal.getValue(p["ra"]!!).toString()) }),
        fam("ia_timing", REPRODUCTION, "th_ai", ADVANCED, S.PUGH,
            grid("se" to semen4, "hs" to heatStages7)),
        fam("preg_diag", HEALTH, "th_gestation", RECOMMENDED, S.MERCK, S.PUGH,
            grid("dm" to diagMethods4, "dd" to diagDays7)),
        fam("abortion", HEALTH, "th_disease", ESSENTIAL, S.PUGH, S.WOAH,
            grid("ca" to abortCauses4, "m" to months7)),
        fam("toxo_prev", HEALTH, "th_disease", ESSENTIAL, S.PUGH, S.MERCK,
            grid("ri" to toxoRisks4, "pl" to places7)),
        fam("chlamydia_vax", HEALTH, "th_disease", RECOMMENDED, S.PUGH, S.SARGISON,
            grid("fs" to flockStatus4, "w" to WEEKS7)),
        fam("pre_mating_prep", HEALTH, "th_mating", ESSENTIAL, S.SARGISON, S.PUGH,
            grid("ta" to prepTasks7, "pw" to prepWeeks4)),
        fam("lambing_interval", MANAGEMENT, "th_cycle", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "it" to intervalTargets7)),
        fam("prolificacy", GENETICS, "th_breeds", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "pa" to parity4) { p ->
                val base = prolif.getValue(p["br"]!!)
                val adj = when (p["pa"]) { "p1" -> -0.2; "p2" -> 0.0; "p3" -> 0.1; else -> 0.05 }
                p + ("r" to n(base + adj))
            }),
        fam("ewe_select", GENETICS, "th_selection", RECOMMENDED, S.SARGISON, S.INRA,
            grid("tr" to traits7, "a" to listOf("newborn", "weaned", "hogget", "adult"))),
        fam("inbreeding", GENETICS, "th_selection", ESSENTIAL, S.INRA, S.PUGH,
            grid("ma" to matings7, "ge" to generations4) { p -> p + ("f" to n(inbreedF.getValue(p["ma"]!!))) }),
        fam("ram_rotation", GENETICS, "th_selection", RECOMMENDED, S.SARGISON,
            grid("sy" to SYSTEMS4, "w" to WEEKS7) { p -> p + ("y" to "2") }),
        fam("postpartum", HEALTH, "th_postpartum", RECOMMENDED, S.PUGH, S.MERCK,
            grid("w" to WEEKS7, "pc" to postChecks4)),
        fam("uterine_involution", HEALTH, "th_postpartum", ADVANCED, S.PUGH,
            grid("dd" to listOf("d1", "d3", "d7", "d14", "d21", "d28", "d42"), "si" to involutionSigns4)),
        fam("seasonality", REPRODUCTION, "th_cycle", ADVANCED, S.INRA, S.PUGH,
            grid("br" to BREEDS7, "la" to latitudes4)),
    )
}