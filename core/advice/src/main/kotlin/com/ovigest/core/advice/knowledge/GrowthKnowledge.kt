package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Croissance. */
internal object GrowthKnowledge {
    private val adgBase = mapOf("barbarine" to 0.22, "ouled_djellal" to 0.23, "dman" to 0.20, "timahdite" to 0.22, "sardi" to 0.22, "merinos" to 0.18, "suffolk" to 0.30)
    private val adgMult = mapOf("pastoral" to 0.8, "agropastoral" to 0.9, "intensive" to 1.1, "feedlot" to 1.25)
    private val weighDays = mapOf("newborn" to 7, "suckling" to 14, "weaned" to 14, "hogget" to 21, "young_adult" to 30, "adult" to 30, "aged" to 30)
    private val cal7 = listOf("cal_zero", "cal_weight", "cal_level", "cal_platform", "cal_battery", "cal_clean", "cal_record")
    private val weanBase = mapOf("barbarine" to 18.0, "ouled_djellal" to 19.0, "dman" to 14.0, "timahdite" to 18.0, "sardi" to 19.0, "merinos" to 17.0, "suffolk" to 24.0)
    private val weanAdj = mapOf("single" to 2.0, "twin" to 0.0, "triplet" to -2.0, "quad" to -3.0)
    private val la7 = listOf("la_d7", "la_d14", "la_d21", "la_d30", "la_d45", "la_d60", "la_d75")
    private val creepG = mapOf("la_d7" to 0, "la_d14" to 25, "la_d21" to 50, "la_d30" to 100, "la_d45" to 175, "la_d60" to 250, "la_d75" to 300)
    private val litterMult = mapOf("single" to 1.0, "twin" to 1.15, "triplet" to 1.25, "quad" to 1.3)
    private val st4 = listOf("st_starter", "st_grower", "st_finisher", "st_replacer")
    private val stCp = mapOf("st_starter" to 18, "st_grower" to 16, "st_finisher" to 14, "st_replacer" to 24)
    private val fd4 = listOf("fd_concentrate", "fd_hay", "fd_straw", "fd_silage")
    private val waterBase = mapOf("newborn" to 0.2, "suckling" to 0.5, "weaned" to 1.5, "hogget" to 2.5, "young_adult" to 3.0, "adult" to 3.5, "aged" to 3.5)
    private val waterMult = mapOf("winter" to 0.8, "spring" to 1.0, "summer" to 1.5, "autumn" to 1.0)
    private val sf4 = listOf("sf_feed", "sf_lot", "sf_transport", "sf_vaccine")
    private val fcrBase = mapOf("barbarine" to 5.5, "ouled_djellal" to 5.5, "dman" to 6.0, "timahdite" to 5.5, "sardi" to 5.5, "merinos" to 6.5, "suffolk" to 4.5)
    private val fcrMult = mapOf("pastoral" to 1.1, "agropastoral" to 1.05, "intensive" to 1.0, "feedlot" to 0.95)
    private val costBase = mapOf("pastoral" to 60, "agropastoral" to 65, "intensive" to 70, "feedlot" to 75)
    private val costAdj = mapOf("newborn" to -10, "suckling" to -5, "weaned" to 0, "hogget" to 2, "young_adult" to 3, "adult" to 3, "aged" to 3)
    private val stepPc = mapOf("d1" to 10, "d2" to 10, "d3" to 10, "d4" to 8, "d5" to 8, "d6" to 5, "d7" to 5)
    private val ndfBase = mapOf("ewe_dry" to 30, "ewe_gest" to 28, "ewe_lact" to 25, "ram" to 30, "ewe_lamb" to 25, "ram_lamb" to 22, "lamb" to 17)
    private val ndfAdj = mapOf("pastoral" to 2, "agropastoral" to 0, "intensive" to -2, "feedlot" to -3)
    private val cr4 = listOf("1.2", "1.5", "2", "2.5")
    private val uc4 = listOf("uc_ammonium", "uc_salt", "uc_water", "uc_ratio")
    private val cu4 = listOf("cu_sheep", "cu_cattle", "cu_pig", "cu_poultry")
    private val rg4 = listOf("rg_low", "rg_ok", "rg_high", "rg_unknown")
    private val seMg = mapOf("rg_low" to 0.3, "rg_ok" to 0.1, "rg_high" to 0.1, "rg_unknown" to 0.2)
    private val riskWeeks = mapOf("newborn" to 3, "suckling" to 4, "weaned" to 5, "hogget" to 6, "young_adult" to 6, "adult" to 6, "aged" to 6)
    private val paraLoss = mapOf("winter" to 5, "spring" to 12, "summer" to 20, "autumn" to 15)
    private val compWeeks = mapOf("thin" to 8, "fair" to 6, "good" to 4, "fat" to 4)
    private val ag4 = listOf("ag_d30", "ag_d60", "ag_d90", "ag_d120")
    private val agFactor = mapOf("ag_d30" to 0.55, "ag_d60" to 0.85, "ag_d90" to 1.0, "ag_d120" to 1.25, "ag_d150" to 1.5, "ag_d180" to 1.7, "ag_d240" to 2.0)
    private val liveBase = mapOf("barbarine" to 40.0, "ouled_djellal" to 42.0, "dman" to 32.0, "timahdite" to 40.0, "sardi" to 42.0, "merinos" to 38.0, "suffolk" to 50.0)
    private val yieldBase = mapOf("barbarine" to 48, "ouled_djellal" to 50, "dman" to 46, "timahdite" to 49, "sardi" to 50, "merinos" to 47, "suffolk" to 52)

    val families: List<TipFamily> = listOf(
        fam("adg_target", GROWTH, "th_gmq", ESSENTIAL, S.NRC, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("g" to n(adgBase.getValue(p["br"]!!) * adgMult.getValue(p["sy"]!!))) }),
        fam("weigh_interval", GROWTH, "th_gmq", ESSENTIAL, S.SARGISON, S.FAO,
            grid("a" to AGES7, "sy" to SYSTEMS4) { p ->
                val extra = if (p["sy"] == "pastoral") 7 else 0
                p + ("d" to (weighDays.getValue(p["a"]!!) + extra).toString())
            }),
        fam("weigh_conditions", GROWTH, "th_gmq", RECOMMENDED, S.SARGISON, S.INRA,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("pc" to "4") }),
        fam("scale_calibration", GROWTH, "th_gmq", RECOMMENDED, S.FAO, S.SARGISON,
            grid("cal" to cal7, "sy" to SYSTEMS4)),
        fam("wean_curve", GROWTH, "th_gmq", ADVANCED, S.INRA, S.NRC,
            grid("br" to BREEDS7, "li" to LITTER4) { p -> p + ("kg" to n(weanBase.getValue(p["br"]!!) + weanAdj.getValue(p["li"]!!))) }),
        fam("creep_feeding", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("la" to la7, "li" to LITTER4) { p -> p + ("g" to (creepG.getValue(p["la"]!!) * litterMult.getValue(p["li"]!!)).toInt().toString()) }),
        fam("starter_protein", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("st" to st4, "a" to AGES7) { p -> p + ("cp" to stCp.getValue(p["st"]!!).toString()) }),
        fam("rumen_development", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("a" to AGES7, "fd" to fd4)),
        fam("water_lambs", NUTRITION, "th_water", ESSENTIAL, S.NRC, S.MERCK,
            grid("a" to AGES7, "s" to SEASONS4) { p -> p + ("l" to n(waterBase.getValue(p["a"]!!) * waterMult.getValue(p["s"]!!))) }),
        fam("weaning_stress", WELFARE, "th_weaning", ESSENTIAL, S.SARGISON, S.FAWC,
            grid("sf" to sf4, "d" to DAYS7)),
        fam("weaning_criteria", GROWTH, "th_weaning", ESSENTIAL, S.INRA, S.NRC,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("g" to "200") }),
        fam("fcr_target", ECONOMY, "th_economics", RECOMMENDED, S.NRC, S.FAO,
            grid("sy" to SYSTEMS4, "br" to BREEDS7) { p -> p + ("fcr" to n(fcrBase.getValue(p["br"]!!) * fcrMult.getValue(p["sy"]!!))) }),
        fam("feed_cost_share", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to (costBase.getValue(p["sy"]!!) + costAdj.getValue(p["a"]!!)).toString()) }),
        fam("acidosis_prevention", HEALTH, "th_metabolic", ESSENTIAL, S.NRC, S.PUGH,
            grid("d" to DAYS7, "sy" to SYSTEMS4) { p -> p + ("pc" to stepPc.getValue(p["d"]!!).toString()) }),
        fam("fiber_minimum", NUTRITION, "th_feeding", ESSENTIAL, S.NRC, S.INRA,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("ndf" to (ndfBase.getValue(p["c"]!!) + ndfAdj.getValue(p["sy"]!!)).toString()) }),
        fam("ca_p_ratio", NUTRITION, "th_metabolic", ESSENTIAL, S.NRC, S.MERCK,
            grid("c" to CLASSES7, "r" to cr4)),
        fam("urolithiasis", HEALTH, "th_metabolic", ESSENTIAL, S.PUGH, S.MERCK,
            grid("uc" to uc4, "a" to AGES7) { p -> p + ("pc" to "0.5") }),
        fam("copper_safety", HEALTH, "th_metabolic", ESSENTIAL, S.NRC, S.MERCK,
            grid("c" to CLASSES7, "cu" to cu4)),
        fam("selenium_vite", HEALTH, "th_metabolic", RECOMMENDED, S.NRC, S.PUGH,
            grid("a" to AGES7, "rg" to rg4) { p -> p + ("mg" to n(seMg.getValue(p["rg"]!!))) }),
        fam("coccidiosis", HEALTH, "th_disease", ESSENTIAL, S.PUGH, S.MERCK,
            grid("a" to AGES7, "sy" to SYSTEMS4) { p -> p + ("w" to riskWeeks.getValue(p["a"]!!).toString()) }),
        fam("parasite_growth", HEALTH, "th_disease", ESSENTIAL, S.SARGISON, S.MERCK,
            grid("a" to AGES7, "s" to SEASONS4) { p -> p + ("pc" to paraLoss.getValue(p["s"]!!).toString()) }),
        fam("compensatory_growth", GROWTH, "th_gmq", ADVANCED, S.INRA, S.NRC,
            grid("bc" to BCS4, "br" to BREEDS7) { p -> p + ("w" to compWeeks.getValue(p["bc"]!!).toString()) }),
        fam("target_by_age", GROWTH, "th_gmq", RECOMMENDED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "ag" to ag4) { p -> p + ("kg" to n(weanBase.getValue(p["br"]!!) * agFactor.getValue(p["ag"]!!))) }),
        fam("lot_homogeneity", MANAGEMENT, "th_housing", RECOMMENDED, S.SARGISON, S.FAWC,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to "20") }),
        fam("commercial_weight", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p ->
                val extra = if (p["sy"] == "feedlot") 3.0 else 0.0
                p + ("kg" to n(liveBase.getValue(p["br"]!!) + extra)) + ("pc" to yieldBase.getValue(p["br"]!!).toString())
            }),
    )
}