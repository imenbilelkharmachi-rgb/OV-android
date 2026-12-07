package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Infrastructure (logement, équipements, maintenance). */
internal object InfrastructureKnowledge {
    private val space = mapOf("ewe_dry" to 1.3, "ewe_gest" to 1.5, "ewe_lact" to 1.8, "ram" to 2.0, "ewe_lamb" to 0.9, "ram_lamb" to 1.0, "lamb" to 0.5)
    private val spaceMult = mapOf("pastoral" to 0.6, "agropastoral" to 0.8, "intensive" to 1.0, "feedlot" to 0.9)
    private val achSeason = mapOf("winter" to 4, "spring" to 6, "summer" to 12, "autumn" to 6)
    private val straw = mapOf("ewe_dry" to 0.4, "ewe_gest" to 0.5, "ewe_lact" to 0.6, "ram" to 0.5, "ewe_lamb" to 0.3, "ram_lamb" to 0.3, "lamb" to 0.4)
    private val strawMult = mapOf("winter" to 1.5, "spring" to 1.0, "summer" to 0.5, "autumn" to 1.0)
    private val troughCm = mapOf("ewe_dry" to 35, "ewe_gest" to 40, "ewe_lact" to 45, "ram" to 45, "ewe_lamb" to 30, "ram_lamb" to 30, "lamb" to 20)
    private val fenceCm = mapOf("ewe_dry" to 110, "ewe_gest" to 110, "ewe_lact" to 110, "ram" to 120, "ewe_lamb" to 100, "ram_lamb" to 105, "lamb" to 90)
    private val shade = mapOf("ewe_dry" to 0.8, "ewe_gest" to 0.9, "ewe_lact" to 1.0, "ram" to 1.0, "ewe_lamb" to 0.5, "ram_lamb" to 0.6, "lamb" to 0.3)
    private val penM2 = mapOf("single" to 1.2, "twin" to 1.5, "triplet" to 2.0, "quad" to 2.5)
    private val raceWidth = mapOf("ewe_dry" to 50, "ewe_gest" to 50, "ewe_lact" to 55, "ram" to 60, "ewe_lamb" to 40, "ram_lamb" to 45, "lamb" to 30)
    private val cal7 = listOf("cal_zero", "cal_weight", "cal_level", "cal_platform", "cal_battery", "cal_clean", "cal_record")
    private val mh7 = listOf("mh_wash", "mh_dry", "mh_strips", "mh_filter", "mh_chill", "mh_clean", "mh_teats")
    private val eq7 = listOf("eq_feeder", "eq_waterer", "eq_fence", "eq_scale", "eq_shearing", "eq_ventilation", "eq_gate")
    private val hz7 = listOf("hz_sharp", "hz_slip", "hz_electric", "hz_gap", "hz_dark", "hz_noise", "hz_protrusion")
    private val eqMonths = mapOf("eq_feeder" to 6, "eq_waterer" to 3, "eq_fence" to 3, "eq_scale" to 12, "eq_shearing" to 6, "eq_ventilation" to 6, "eq_gate" to 6)

    val families: List<TipFamily> = listOf(
        fam("infra_space_check", WELFARE, "th_housing", ESSENTIAL, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("m2" to n(space.getValue(p["c"]!!) * spaceMult.getValue(p["sy"]!!))) }),
        fam("infra_ventilation", HEALTH, "th_climate", ESSENTIAL, S.FAWC, S.MERCK,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("ach" to achSeason.getValue(p["s"]!!).toString()) }),
        fam("infra_drainage", HEALTH, "th_housing", ESSENTIAL, S.FAWC, S.FAO,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("pc" to "2") }),
        fam("infra_bedding_check", WELFARE, "th_housing", RECOMMENDED, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("kg" to n(straw.getValue(p["c"]!!) * strawMult.getValue(p["s"]!!))) }),
        fam("infra_waterer_height", WELFARE, "th_water", ESSENTIAL, S.NRC, S.FAWC,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("h" to if (p["c"] == "lamb") "35" else "55") }),
        fam("infra_waterer_flow", WELFARE, "th_water", ESSENTIAL, S.NRC, S.MERCK,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("l" to if (p["c"] == "lamb") "1" else "2") }),
        fam("infra_waterer_clean", HEALTH, "th_water", ESSENTIAL, S.MERCK, S.FAWC,
            grid("s" to SEASONS4, "d" to DAYS7)),
        fam("infra_feeder_space", WELFARE, "th_housing", ESSENTIAL, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("cm" to troughCm.getValue(p["c"]!!).toString()) }),
        fam("infra_feeder_height", WELFARE, "th_housing", RECOMMENDED, S.FAWC, S.FAO,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("h" to if (p["c"] == "lamb") "25" else "45") }),
        fam("infra_feeder_clean", HEALTH, "th_housing", RECOMMENDED, S.FAO, S.MERCK,
            grid("s" to SEASONS4, "d" to DAYS7)),
        fam("infra_fence_check", MANAGEMENT, "th_housing", RECOMMENDED, S.FAO, S.FAWC,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("cm" to fenceCm.getValue(p["c"]!!).toString()) }),
        fam("infra_fence_voltage", MANAGEMENT, "th_housing", RECOMMENDED, S.FAO, S.FAWC,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("kv" to "4") }),
        fam("infra_shade_summer", WELFARE, "th_climate", ESSENTIAL, S.FAWC, S.NRC,
            grid("c" to CLASSES7, "s" to SEASONS4) { p -> p + ("m2" to n(shade.getValue(p["c"]!!))) }),
        fam("infra_windbreak", WELFARE, "th_climate", RECOMMENDED, S.FAWC, S.FAO,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("pc" to "50") }),
        fam("infra_lambing_pen", WELFARE, "th_housing", ESSENTIAL, S.FAWC, S.SARGISON,
            grid("li" to LITTER4, "d" to DAYS7) { p -> p + ("m2" to n(penM2.getValue(p["li"]!!))) }),
        fam("infra_quarantine_zone", HEALTH, "th_biosecurity", ESSENTIAL, S.WOAH, S.PUGH,
            grid("o" to listOf("local", "market", "import", "show"), "d" to DAYS7) { p -> p + ("m" to "30") }),
        fam("infra_footbath", HEALTH, "th_hoof", ESSENTIAL, S.SARGISON, S.MERCK,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("pc" to "10") }),
        fam("infra_handling_race", WELFARE, "th_behavior", RECOMMENDED, S.FAWC, S.SARGISON,
            grid("c" to CLASSES7, "sy" to SYSTEMS4) { p -> p + ("cm" to raceWidth.getValue(p["c"]!!).toString()) }),
        fam("infra_scale_cal", GROWTH, "th_records", RECOMMENDED, S.FAO, S.SARGISON,
            grid("cal" to cal7, "sy" to SYSTEMS4)),
        fam("infra_shearing_area", MANAGEMENT, "th_wool", RECOMMENDED, S.FAO, S.FAWC,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("m2" to "4") }),
        fam("infra_milking_hygiene", HEALTH, "th_milk", ESSENTIAL, S.MERCK, S.FAO,
            grid("mh" to mh7, "sy" to SYSTEMS4) { p -> p + ("t" to "4") }),
        fam("infra_feed_store", MANAGEMENT, "th_housing", RECOMMENDED, S.FAO, S.MERCK,
            grid("s" to SEASONS4, "a" to AGES7) { p -> p + ("pc" to "14") }),
        fam("infra_maintenance_plan", MANAGEMENT, "th_infra", ESSENTIAL, S.FAO, S.SARGISON,
            grid("eq" to eq7, "sy" to SYSTEMS4) { p -> p + ("mo" to eqMonths.getValue(p["eq"]!!).toString()) }),
        fam("infra_maintenance_cost", ECONOMY, "th_economics", ADVANCED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to "5") }),
        fam("infra_safety_check", WELFARE, "th_behavior", ESSENTIAL, S.FAWC, S.SARGISON,
            grid("hz" to hz7, "sy" to SYSTEMS4)),
    )
}