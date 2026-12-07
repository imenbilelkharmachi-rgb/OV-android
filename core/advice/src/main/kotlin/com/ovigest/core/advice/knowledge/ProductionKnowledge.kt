package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Production. */
internal object ProductionKnowledge {
    private val fleeceBase = mapOf("barbarine" to 1.5, "ouled_djellal" to 1.6, "dman" to 1.0, "timahdite" to 1.8, "sardi" to 1.7, "merinos" to 3.5, "suffolk" to 2.5)
    private val fleeceAge = mapOf("newborn" to 0.0, "suckling" to 0.3, "weaned" to 0.6, "hogget" to 0.8, "young_adult" to 1.0, "adult" to 1.0, "aged" to 0.9)
    private val sl4 = listOf("sl_fine", "sl_medium", "sl_coarse", "sl_kemp")
    private val slCm = mapOf("sl_fine" to 7.0, "sl_medium" to 10.0, "sl_coarse" to 14.0, "sl_kemp" to 6.0)
    private val wg4 = listOf("wg_fine", "wg_medium", "wg_coarse", "wg_stained")
    private val wgUm = mapOf("wg_fine" to 22, "wg_medium" to 28, "wg_coarse" to 35, "wg_stained" to 32)
    private val sh7 = listOf("sh_disinfect", "sh_blades", "sh_cuts", "sh_order", "sh_wound", "sh_tetanus", "sh_store")
    private val ws4 = listOf("ws_dry", "ws_ventilated", "ws_bags", "ws_pests")
    private val mh7 = listOf("mh_wash", "mh_dry", "mh_strips", "mh_filter", "mh_chill", "mh_clean", "mh_teats")
    private val milkBase = mapOf("barbarine" to 0.8, "ouled_djellal" to 0.7, "dman" to 0.9, "timahdite" to 0.8, "sardi" to 0.6, "merinos" to 0.7, "suffolk" to 1.2)
    private val milkWeek = mapOf("ma1" to 0.7, "ma2" to 1.0, "ma3" to 1.0, "ma4" to 0.9, "ma5" to 0.8, "ma6" to 0.65, "ma7" to 0.5)
    private val mc4 = listOf("mc_fat", "mc_protein", "mc_lactose", "mc_solids")
    private val mcPc = mapOf("mc_fat" to 7.0, "mc_protein" to 5.5, "mc_lactose" to 4.8, "mc_solids" to 18.0)
    private val mw4 = listOf("mw_abx", "mw_nsaid", "mw_macro", "mw_coccidio")
    private val mwDays = mapOf("mw_abx" to 3, "mw_nsaid" to 2, "mw_macro" to 7, "mw_coccidio" to 5)
    private val replPct = mapOf("ma1" to 15, "ma2" to 18, "ma3" to 20, "ma4" to 20, "ma5" to 20, "ma6" to 18, "ma7" to 15)
    private val mr7 = listOf("mr_date", "mr_animal", "mr_volume", "mr_fat", "mr_protein", "mr_day", "mr_note")
    private val mp4 = listOf("mp_stand", "mp_pit", "mp_bucket", "mp_mobile")
    private val mf4 = listOf("mf_once", "mf_twice", "mf_thrice", "mf_irregular")
    private val mfPc = mapOf("mf_once" to 70, "mf_twice" to 100, "mf_thrice" to 115, "mf_irregular" to 80)
    private val mq4 = listOf("mq_cmt", "mq_scc", "mq_culture", "mq_antibio")
    private val coloSurplus = mapOf("single" to 300, "twin" to 100, "triplet" to 0, "quad" to 0)
    private val pf7 = listOf("pf_shear_date", "pf_fleece", "pf_quality", "pf_milk_date", "pf_liters", "pf_fat", "pf_protein")
    private val va4 = listOf("va_cheese", "va_yogurt", "va_craft", "va_manure")

    private val shearAges4 = listOf("hogget", "young_adult", "adult", "aged")
    private val ma4 = listOf("ma1", "ma2", "ma4", "ma6")

    val families: List<TipFamily> = listOf(
        fam("shearing_timing", MANAGEMENT, "th_wool", RECOMMENDED, S.FAO, S.FAWC,
            grid("br" to BREEDS7, "s" to SEASONS4) { p -> p + ("mo" to "12") }),
        fam("shearing_weather", WELFARE, "th_wool", ESSENTIAL, S.FAWC, S.FAO,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("t" to "10") }),
        fam("fleece_weight", ECONOMY, "th_wool", RECOMMENDED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "a" to shearAges4) { p -> p + ("kg" to n(fleeceBase.getValue(p["br"]!!) * fleeceAge.getValue(p["a"]!!))) }),
        fam("staple_length", ECONOMY, "th_wool", ADVANCED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "sl" to sl4) { p -> p + ("cm" to n(slCm.getValue(p["sl"]!!))) }),
        fam("wool_grade", ECONOMY, "th_wool", RECOMMENDED, S.FAO, S.INRA,
            grid("wg" to wg4, "br" to BREEDS7) { p -> p + ("um" to wgUm.getValue(p["wg"]!!).toString()) }),
        fam("shearing_hygiene", HEALTH, "th_wool", ESSENTIAL, S.MERCK, S.FAWC,
            grid("sh" to sh7, "sy" to SYSTEMS4)),
        fam("shearing_stress", WELFARE, "th_behavior", ESSENTIAL, S.FAWC, S.SARGISON,
            grid("a" to AGES7, "s" to SEASONS4)),
        fam("wool_storage", MANAGEMENT, "th_wool", RECOMMENDED, S.FAO, S.MERCK,
            grid("br" to BREEDS7, "ws" to ws4) { p ->
                p + ("s" to if (p["ws"] == "ws_dry" || p["ws"] == "ws_ventilated") "summer" else "winter") + ("pc" to "15")
            }),
        fam("milk_hygiene", HEALTH, "th_milk", ESSENTIAL, S.MERCK, S.FAO,
            grid("mh" to mh7, "sy" to SYSTEMS4) { p -> p + ("t" to "4") }),
        fam("milk_yield", ECONOMY, "th_milk", RECOMMENDED, S.INRA, S.NRC,
            grid("br" to BREEDS7, "ma" to ma4) { p -> p + ("l" to n(milkBase.getValue(p["br"]!!) * milkWeek.getValue(p["ma"]!!))) }),
        fam("milk_composition", ECONOMY, "th_milk", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "mc" to mc4) { p -> p + ("pc" to n(mcPc.getValue(p["mc"]!!))) }),
        fam("mastitis_milk", HEALTH, "th_milk", ESSENTIAL, S.PUGH, S.MERCK,
            grid("us" to listOf("plug", "mastitis", "colostrum", "lesion"), "d" to DAYS7)),
        fam("milk_withdrawal", HEALTH, "th_withdrawal", ESSENTIAL, S.MERCK, S.WOAH,
            grid("mw" to mw4, "d" to DAYS7) { p -> p + ("dd" to mwDays.getValue(p["mw"]!!).toString()) }),
        fam("milk_replacer_prod", NUTRITION, "th_milk", RECOMMENDED, S.NRC, S.FAO,
            grid("bw" to listOf("bw15", "bw25", "bw35", "bw45"), "ma" to listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7")) { p -> p + ("pc" to replPct.getValue(p["ma"]!!).toString()) }),
        fam("milk_recording", DATA, "th_records", RECOMMENDED, S.FAO, S.INRA,
            grid("mr" to mr7, "sy" to SYSTEMS4)),
        fam("milk_price", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "ma" to listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7"))),
        fam("wool_price", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("wg" to wg4, "br" to BREEDS7)),
        fam("shearing_cost", ECONOMY, "th_economics", ADVANCED, S.FAO, S.SARGISON,
            grid("sy" to SYSTEMS4, "a" to AGES7)),
        fam("milk_parlour", MANAGEMENT, "th_housing", RECOMMENDED, S.FAO, S.FAWC,
            grid("mp" to mp4, "br" to BREEDS7)),
        fam("milking_frequency", MANAGEMENT, "th_milk", RECOMMENDED, S.INRA, S.MERCK,
            grid("mf" to mf4, "ma" to listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7")) { p -> p + ("pc" to mfPc.getValue(p["mf"]!!).toString()) }),
        fam("dry_off", HEALTH, "th_milk", ESSENTIAL, S.PUGH, S.MERCK,
            grid("li" to LITTER4, "w" to WEEKS7) { p -> p + ("d" to "30") }),
        fam("milk_test", HEALTH, "th_milk", RECOMMENDED, S.MERCK, S.PUGH,
            grid("mq" to mq4, "a" to AGES7)),
        fam("colostrum_surplus", ECONOMY, "th_economics", ADVANCED, S.PUGH, S.FAO,
            grid("li" to LITTER4, "d" to DAYS7) { p -> p + ("ml" to coloSurplus.getValue(p["li"]!!).toString()) }),
        fam("production_records", DATA, "th_records", ESSENTIAL, S.FAO, S.WOAH,
            grid("pf" to pf7, "sy" to SYSTEMS4)),
        fam("value_added", ECONOMY, "th_economics", ADVANCED, S.FAO, S.INRA,
            grid("va" to va4, "br" to BREEDS7)),
    )
}