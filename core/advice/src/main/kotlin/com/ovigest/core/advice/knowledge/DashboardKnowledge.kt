package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Tableau de bord (lecture des indicateurs & décision). */
internal object DashboardKnowledge {
    private val mortPc = mapOf("newborn" to 5, "suckling" to 5, "weaned" to 2, "hogget" to 2, "young_adult" to 2, "adult" to 2, "aged" to 3)
    private val fertPc = mapOf("pastoral" to 85, "agropastoral" to 88, "intensive" to 92, "feedlot" to 90)
    private val adgBase = mapOf("barbarine" to 0.22, "ouled_djellal" to 0.23, "dman" to 0.20, "timahdite" to 0.22, "sardi" to 0.22, "merinos" to 0.18, "suffolk" to 0.30)
    private val adgMult = mapOf("pastoral" to 0.8, "agropastoral" to 0.9, "intensive" to 1.1, "feedlot" to 1.25)
    private val costBase = mapOf("pastoral" to 60, "agropastoral" to 65, "intensive" to 70, "feedlot" to 75)
    private val waterBase = mapOf("ewe_dry" to 3.0, "ewe_gest" to 4.0, "ewe_lact" to 6.0, "ram" to 4.0, "ewe_lamb" to 2.5, "ram_lamb" to 3.0, "lamb" to 1.0)
    private val waterMult = mapOf("winter" to 0.8, "spring" to 1.0, "summer" to 1.6, "autumn" to 1.0)
    private val epgSeason = mapOf("winter" to 200, "spring" to 300, "summer" to 500, "autumn" to 400)
    private val milkBase = mapOf("ma1" to 0.7, "ma2" to 1.0, "ma3" to 1.0, "ma4" to 0.9, "ma5" to 0.8, "ma6" to 0.65, "ma7" to 0.5)
    private val fleeceBase = mapOf("barbarine" to 1.5, "ouled_djellal" to 1.6, "dman" to 1.0, "timahdite" to 1.8, "sardi" to 1.7, "merinos" to 3.5, "suffolk" to 2.5)
    private val wd4 = listOf("wd_abx", "wd_nsaid", "wd_anthelm", "wd_coccidio")
    private val vc4 = listOf("vc_entero", "vc_pasteurella", "vc_clostridial", "vc_ppr")
    private val rec7 = listOf("rec_birth", "rec_mating", "rec_weighing", "rec_treatment", "rec_sale", "rec_death", "rec_movement")
    private val al7 = listOf("al_health", "al_repro", "al_feed", "al_stock", "al_general", "al_withdrawal", "al_quarantine")
    private val task7 = listOf("task_feed", "task_water", "task_vaccine", "task_deworm", "task_shear", "task_lambing", "task_mating")
    private val freshDays = mapOf("rec_birth" to 1, "rec_mating" to 1, "rec_weighing" to 14, "rec_treatment" to 1, "rec_sale" to 1, "rec_death" to 1, "rec_movement" to 1)
    private val triageH = mapOf("al_health" to 4, "al_repro" to 24, "al_feed" to 24, "al_stock" to 48, "al_general" to 72, "al_withdrawal" to 4, "al_quarantine" to 24)

    val families: List<TipFamily> = listOf(
        fam("kpi_alive_count", MANAGEMENT, "th_kpi", ESSENTIAL, S.FAO, S.SARGISON,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("kpi_mortality_target", HEALTH, "th_kpi", ESSENTIAL, S.FAO, S.PUGH,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to mortPc.getValue(p["a"]!!).toString()) }),
        fam("kpi_fertility_target", REPRODUCTION, "th_kpi", ESSENTIAL, S.SARGISON, S.INRA,
            grid("sy" to SYSTEMS4, "br" to BREEDS7) { p -> p + ("pc" to fertPc.getValue(p["sy"]!!).toString()) }),
        fam("kpi_prolificacy_read", REPRODUCTION, "th_kpi", RECOMMENDED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "pa" to listOf("p1", "p2", "p3", "p4"))),
        fam("kpi_neonatal_read", HEALTH, "th_neonatal", ESSENTIAL, S.FAO, S.PUGH,
            grid("li" to LITTER4, "d" to DAYS7) { p -> p + ("pc" to "5") }),
        fam("kpi_adg_alert", GROWTH, "th_gmq", ESSENTIAL, S.NRC, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("g" to n(adgBase.getValue(p["br"]!!) * adgMult.getValue(p["sy"]!!) * 0.8)) }),
        fam("kpi_feed_cost_watch", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to costBase.getValue(p["sy"]!!).toString()) }),
        fam("kpi_margin_read", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to "20") }),
        fam("kpi_withdrawal_watch", HEALTH, "th_withdrawal", ESSENTIAL, S.WOAH, S.MERCK,
            grid("wd" to wd4, "d" to DAYS7)),
        fam("kpi_stock_alert", MANAGEMENT, "th_records", ESSENTIAL, S.FAO, S.SARGISON,
            grid("sy" to SYSTEMS4, "w" to WEEKS7) { p -> p + ("d" to "30") }),
        fam("kpi_vaccine_due", HEALTH, "th_vaccination", ESSENTIAL, S.PUGH, S.WOAH,
            grid("vc" to vc4, "w" to WEEKS7)),
        fam("kpi_quarantine_watch", HEALTH, "th_biosecurity", ESSENTIAL, S.WOAH, S.PUGH,
            grid("o" to listOf("local", "market", "import", "show"), "d" to DAYS7)),
        fam("kpi_lambing_window", REPRODUCTION, "th_gestation", ESSENTIAL, S.INRA, S.PUGH,
            grid("br" to BREEDS7, "li" to LITTER4)),
        fam("kpi_heat_check", REPRODUCTION, "th_cycle", RECOMMENDED, S.PUGH, S.INRA,
            grid("br" to BREEDS7, "s" to SEASONS4) { p -> p + ("d" to "17") }),
        fam("kpi_bcs_drift", HEALTH, "th_monitoring", ESSENTIAL, S.INRA, S.SARGISON,
            grid("bc" to BCS4, "st" to STAGES7)),
        fam("kpi_water_check", NUTRITION, "th_water", ESSENTIAL, S.NRC, S.MERCK,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("l" to n(waterBase.getValue(p["c"]!!) * waterMult.getValue(p["s"]!!))) }),
        fam("kpi_lameness_watch", HEALTH, "th_hoof", RECOMMENDED, S.SARGISON, S.FAWC,
            grid("a" to AGES7, "s" to SEASONS4) { p -> p + ("pc" to "2") }),
        fam("kpi_mastitis_watch", HEALTH, "th_disease", RECOMMENDED, S.PUGH, S.MERCK,
            grid("li" to LITTER4, "d" to DAYS7) { p -> p + ("pc" to "5") }),
        fam("kpi_parasite_watch", HEALTH, "th_disease", ESSENTIAL, S.SARGISON, S.MERCK,
            grid("a" to AGES7, "s" to SEASONS4) { p -> p + ("epg" to epgSeason.getValue(p["s"]!!).toString()) }),
        fam("kpi_milk_trend", ECONOMY, "th_milk", RECOMMENDED, S.INRA, S.FAO,
            grid("ma" to listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7"), "sy" to SYSTEMS4) { p -> p + ("l" to n(milkBase.getValue(p["ma"]!!))) }),
        fam("kpi_wool_trend", ECONOMY, "th_wool", RECOMMENDED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("kg" to n(fleeceBase.getValue(p["br"]!!))) }),
        fam("kpi_data_freshness", DATA, "th_records", ESSENTIAL, S.FAO, S.SARGISON,
            grid("rec" to rec7, "sy" to SYSTEMS4) { p -> p + ("d" to freshDays.getValue(p["rec"]!!).toString()) }),
        fam("kpi_alert_triage", MANAGEMENT, "th_kpi", ESSENTIAL, S.SARGISON, S.FAO,
            grid("al" to al7, "sy" to SYSTEMS4) { p -> p + ("h" to triageH.getValue(p["al"]!!).toString()) }),
        fam("kpi_season_planning", MANAGEMENT, "th_kpi", RECOMMENDED, S.FAO, S.SARGISON,
            grid("s" to SEASONS4, "task" to task7)),
        fam("kpi_benchmark_compare", MANAGEMENT, "th_kpi", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "sy" to SYSTEMS4)),
    )
}