package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Nutrition. */
internal object NutritionKnowledge {
    private val meBase = mapOf("ewe_dry" to 8.5, "ewe_gest" to 12.0, "ewe_lact" to 22.0, "ram" to 10.0, "ewe_lamb" to 9.0, "ram_lamb" to 11.0, "lamb" to 4.0)
    private val meMult = mapOf("winter" to 1.1, "spring" to 1.0, "summer" to 0.95, "autumn" to 1.0)
    private val cpBase = mapOf("ewe_dry" to 90, "ewe_gest" to 130, "ewe_lact" to 260, "ram" to 110, "ewe_lamb" to 110, "ram_lamb" to 140, "lamb" to 50)
    private val dmiBase = mapOf("ewe_dry" to 2.5, "ewe_gest" to 2.8, "ewe_lact" to 4.0, "ram" to 2.6, "ewe_lamb" to 3.5, "ram_lamb" to 3.2, "lamb" to 2.0)
    private val dmiAdj = mapOf("pastoral" to -0.3, "agropastoral" to -0.1, "intensive" to 0.0, "feedlot" to 0.2)
    private val fq4 = listOf("fq_hay_good", "fq_hay_poor", "fq_straw", "fq_silage")
    private val fqMe = mapOf("fq_hay_good" to 8.5, "fq_hay_poor" to 6.5, "fq_straw" to 6.0, "fq_silage" to 9.5)
    private val concBase = mapOf("ewe_dry" to 30, "ewe_gest" to 45, "ewe_lact" to 55, "ram" to 35, "ewe_lamb" to 55, "ram_lamb" to 70, "lamb" to 60)
    private val concAdj = mapOf("pastoral" to -10, "agropastoral" to -5, "intensive" to 0, "feedlot" to 5)
    private val stepPc = mapOf("d1" to 10, "d2" to 10, "d3" to 10, "d4" to 8, "d5" to 8, "d6" to 5, "d7" to 5)
    private val mm4 = listOf("mm_ca", "mm_p", "mm_salt", "mm_trace")
    private val mmG = mapOf("mm_ca" to 5.0, "mm_p" to 3.0, "mm_salt" to 10.0, "mm_trace" to 0.5)
    private val saltBase = mapOf("ewe_dry" to 8.0, "ewe_gest" to 10.0, "ewe_lact" to 15.0, "ram" to 10.0, "ewe_lamb" to 6.0, "ram_lamb" to 8.0, "lamb" to 3.0)
    private val saltMult = mapOf("winter" to 0.9, "spring" to 1.0, "summer" to 1.4, "autumn" to 1.0)
    private val wq4 = listOf("wq_salinity", "wq_sulfate", "wq_nitrate", "wq_bacteria")
    private val wqLimit = mapOf("wq_salinity" to 5000, "wq_sulfate" to 1000, "wq_nitrate" to 100, "wq_bacteria" to 0)
    private val fa7 = listOf("fa_dm", "fa_me", "fa_cp", "fa_ndf", "fa_ca", "fa_p", "fa_price")
    private val fs4 = listOf("fs_dry", "fs_ventilated", "fs_rodent", "fs_mold")
    private val mt4 = listOf("mt_afla", "mt_ochra", "mt_zear", "mt_fumon")
    private val ur4 = listOf("ur_max", "ur_mix", "ur_adapt", "ur_lambs")
    private val np7 = listOf("np_olive", "np_date", "np_bran", "np_cactus", "np_tomato", "np_citrus", "np_brewer")
    private val npMax = mapOf("np_olive" to 20, "np_date" to 15, "np_bran" to 30, "np_cactus" to 25, "np_tomato" to 15, "np_citrus" to 15, "np_brewer" to 20)
    private val flushGain = mapOf("thin" to 20, "fair" to 15, "good" to 8, "fat" to 0)
    private val steamPct = mapOf("single" to 30, "twin" to 50, "triplet" to 60, "quad" to 70)
    private val lactMj = mapOf("single" to 16.0, "twin" to 22.0, "triplet" to 26.0, "quad" to 30.0)
    private val lactWeek = mapOf("ma1" to 0.8, "ma2" to 1.0, "ma3" to 1.0, "ma4" to 0.95, "ma5" to 0.85, "ma6" to 0.75, "ma7" to 0.6)
    private val budgetKg = mapOf("pastoral" to 0.8, "agropastoral" to 1.1, "intensive" to 1.5, "feedlot" to 1.8)
    private val budgetAge = mapOf("newborn" to 0.3, "suckling" to 0.5, "weaned" to 0.8, "hogget" to 1.0, "young_adult" to 1.1, "adult" to 1.2, "aged" to 1.2)
    private val fw4 = listOf("fw_trough", "fw_height", "fw_particle", "fw_sorting")
    private val troughCm = mapOf("ewe_dry" to 35, "ewe_gest" to 40, "ewe_lact" to 45, "ram" to 45, "ewe_lamb" to 30, "ram_lamb" to 30, "lamb" to 20)
    private val troughAdj = mapOf("pastoral" to 5, "agropastoral" to 0, "intensive" to 0, "feedlot" to -5)
    private val ff4 = listOf("ff_once", "ff_twice", "ff_thrice", "ff_adlib")
    private val bcsAdjust = mapOf("thin" to 15, "fair" to 5, "good" to 0, "fat" to -10)

    val families: List<TipFamily> = listOf(
        fam("energy_req", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("mj" to n(meBase.getValue(p["c"]!!) * meMult.getValue(p["s"]!!))) }),
        fam("protein_req", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("g" to (cpBase.getValue(p["c"]!!) * meMult.getValue(p["s"]!!)).toInt().toString()) }),
        fam("dmi_pct", NUTRITION, "th_feeding", ESSENTIAL, S.INRA, S.NRC,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("pc" to n(dmiBase.getValue(p["c"]!!) + dmiAdj.getValue(p["sy"]!!))) }),
        fam("forage_quality", NUTRITION, "th_feeding", RECOMMENDED, S.INRA, S.FAO,
            grid("fq" to fq4, "st" to STAGES7) { p -> p + ("mj" to n(fqMe.getValue(p["fq"]!!))) }),
        fam("concentrate_limit", NUTRITION, "th_metabolic", ESSENTIAL, S.NRC, S.PUGH,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("pc" to (concBase.getValue(p["c"]!!) + concAdj.getValue(p["sy"]!!)).toString()) }),
        fam("transition_feed", NUTRITION, "th_metabolic", ESSENTIAL, S.NRC, S.PUGH,
            grid("d" to DAYS7, "sy" to SYSTEMS4) { p -> p + ("pc" to stepPc.getValue(p["d"]!!).toString()) }),
        fam("mineral_mix", NUTRITION, "th_metabolic", ESSENTIAL, S.NRC, S.MERCK,
            grid("c" to CLASSES7, "mm" to mm4) { p -> p + ("g" to n(mmG.getValue(p["mm"]!!))) }),
        fam("salt_access", NUTRITION, "th_water", ESSENTIAL, S.NRC, S.INRA,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("g" to n(saltBase.getValue(p["c"]!!) * saltMult.getValue(p["s"]!!))) }),
        fam("water_quality", NUTRITION, "th_water", ESSENTIAL, S.NRC, S.MERCK,
            grid("c" to CLASSES7, "wq" to wq4) { p ->
                p + ("lim" to wqLimit.getValue(p["wq"]!!).toString()) + ("s" to if (p["wq"] in setOf("wq_bacteria", "wq_algae")) "summer" else "winter")
            }),
        fam("water_temp", NUTRITION, "th_water", RECOMMENDED, S.NRC, S.FAWC,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("t" to "20") }),
        fam("feed_analysis", NUTRITION, "th_feeding", RECOMMENDED, S.INRA, S.FAO,
            grid("fa" to fa7, "sy" to SYSTEMS4)),
        fam("feed_storage", NUTRITION, "th_feeding", RECOMMENDED, S.FAO, S.MERCK,
            grid("c" to CLASSES7, "fs" to fs4) { p ->
                p + ("pc" to "14") + ("s" to if (p["fs"] == "fs_grain" || p["fs"] == "fs_hay") "summer" else "winter")
            }),
        fam("mycotoxins", HEALTH, "th_disease", ESSENTIAL, S.FAO, S.MERCK,
            grid("mt" to mt4, "a" to AGES7)),
        fam("urea_safety", NUTRITION, "th_metabolic", ESSENTIAL, S.NRC, S.PUGH,
            grid("c" to CLASSES7, "ur" to ur4) { p -> p + ("pc" to "1") }),
        fam("byproduct_use", NUTRITION, "th_feeding", ADVANCED, S.INRA, S.FAO,
            grid("np" to np7, "sy" to SYSTEMS4) { p -> p + ("pc" to npMax.getValue(p["np"]!!).toString()) }),
        fam("flushing_nut", NUTRITION, "th_feeding", ESSENTIAL, S.INRA, S.NRC,
            grid("bc" to BCS4, "br" to BREEDS7) { p -> p + ("pc" to flushGain.getValue(p["bc"]!!).toString()) }),
        fam("late_gest_nut", NUTRITION, "th_feeding", ESSENTIAL, S.INRA, S.NRC,
            grid("li" to LITTER4, "w" to WEEKS7) { p -> p + ("pc" to steamPct.getValue(p["li"]!!).toString()) }),
        fam("lactation_nut", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("li" to LITTER4, "ma" to listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7")) { p -> p + ("mj" to n(lactMj.getValue(p["li"]!!) * lactWeek.getValue(p["ma"]!!))) }),
        fam("ram_feeding", NUTRITION, "th_feeding", RECOMMENDED, S.NRC, S.INRA,
            grid("ra" to RAMAGES4, "w" to WEEKS7) { p -> p + ("pc" to "20") }),
        fam("feed_budget", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("kg" to n(budgetKg.getValue(p["sy"]!!) * budgetAge.getValue(p["a"]!!))) }),
        fam("stock_cover", MANAGEMENT, "th_records", RECOMMENDED, S.FAO, S.SARGISON,
            grid("sy" to SYSTEMS4, "w" to WEEKS7) { p -> p + ("d" to "30") }),
        fam("feed_waste", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.FAWC,
            grid("fw" to fw4, "a" to AGES7) { p -> p + ("pc" to "5") }),
        fam("trough_space", WELFARE, "th_housing", ESSENTIAL, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("cm" to (troughCm.getValue(p["c"]!!) + troughAdj.getValue(p["sy"]!!)).toString()) }),
        fam("feed_frequency", NUTRITION, "th_feeding", RECOMMENDED, S.NRC, S.SARGISON,
            grid("c" to CLASSES7, "ff" to ff4)),
        fam("bcs_feed", NUTRITION, "th_monitoring", ESSENTIAL, S.INRA, S.SARGISON,
            grid("bc" to BCS4, "st" to STAGES7) { p -> p + ("pc" to bcsAdjust.getValue(p["bc"]!!).toString()) }),
    )
}