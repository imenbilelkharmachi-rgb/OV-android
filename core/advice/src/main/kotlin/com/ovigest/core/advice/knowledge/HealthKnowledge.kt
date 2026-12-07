package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Santé. */
internal object HealthKnowledge {
    private val wd7 = listOf("wd_abx", "wd_nsaid", "wd_bz", "wd_macro", "wd_oxytocin", "wd_steroid", "wd_coccidio")
    private val du4 = listOf("du_d1", "du_d3", "du_d5", "du_d7")
    private val meatDays = mapOf("wd_abx" to 7, "wd_nsaid" to 5, "wd_bz" to 10, "wd_macro" to 28, "wd_oxytocin" to 1, "wd_steroid" to 7, "wd_coccidio" to 14)
    private val milkDays = mapOf("wd_abx" to 3, "wd_nsaid" to 2, "wd_bz" to 4, "wd_macro" to 7, "wd_oxytocin" to 0, "wd_steroid" to 2, "wd_coccidio" to 5)
    private val duMult = mapOf("du_d1" to 1.0, "du_d3" to 1.2, "du_d5" to 1.4, "du_d7" to 1.6)
    private val vc7 = listOf("vc_entero", "vc_pasteurella", "vc_chlamydia", "vc_toxo", "vc_border", "vc_clostridial", "vc_ppr")
    private val vt4 = listOf("vt_pre_mating", "vt_late_gest", "vt_lamb", "vt_booster")
    private val bk4 = listOf("bk_primary", "bk_first", "bk_annual", "bk_outbreak")
    private val bkWeeks = mapOf("bk_primary" to 4, "bk_first" to 4, "bk_annual" to 52, "bk_outbreak" to 2)
    private val cc7 = listOf("cc_transport", "cc_fridge", "cc_temp", "cc_freeze", "cc_light", "cc_mix", "cc_use")
    private val ro4 = listOf("ro_sc", "ro_im", "ro_iv", "ro_oral")
    private val needleMm = mapOf("ro_sc" to 16, "ro_im" to 25, "ro_iv" to 25, "ro_oral" to 0)
    private val an4 = listOf("an_bz", "an_lev", "an_macro", "an_combo")
    private val fm4 = listOf("fm_12", "fm_3", "fm_4", "fm_5")
    private val ep4 = listOf("ep_low", "ep_mid", "ep_high", "ep_very")
    private val quarDays = mapOf("local" to 21, "market" to 28, "import" to 40, "show" to 30)
    private val ls4 = listOf("ls_0", "ls_1", "ls_2", "ls_3")
    private val dc4 = listOf("dc_ecoli", "dc_crypto", "dc_rota", "dc_clostridium")
    private val ts4 = listOf("ts_normal", "ts_fever", "ts_hypo", "ts_critical")
    private val nd7 = listOf("nd_ppr", "nd_pox", "nd_fmd", "nd_bluetongue", "nd_anthrax", "nd_rabies", "nd_brucella")
    private val vr7 = listOf("vr_date", "vr_animal", "vr_drug", "vr_dose", "vr_batch", "vr_withdrawal", "vr_vet")
    private val ab4 = listOf("ab_culture", "ab_sensitivity", "ab_narrow", "ab_duration")

    val families: List<TipFamily> = listOf(
        fam("withdrawal_meat", HEALTH, "th_withdrawal", ESSENTIAL, S.WOAH, S.MERCK,
            grid("wd" to wd7, "du" to du4) { p -> p + ("d" to (meatDays.getValue(p["wd"]!!) * duMult.getValue(p["du"]!!)).toInt().toString()) }),
        fam("withdrawal_milk", HEALTH, "th_withdrawal", ESSENTIAL, S.MERCK, S.WOAH,
            grid("wd" to wd7, "du" to du4) { p -> p + ("d" to (milkDays.getValue(p["wd"]!!) * duMult.getValue(p["du"]!!)).toInt().toString()) }),
        fam("withdrawal_record", DATA, "th_withdrawal", RECOMMENDED, S.WOAH, S.FAO,
            grid("wd" to wd7, "sy" to SYSTEMS4)),
        fam("vaccine_schedule", HEALTH, "th_vaccination", ESSENTIAL, S.PUGH, S.WOAH,
            grid("vc" to vc7, "vt" to vt4)),
        fam("vaccine_booster", HEALTH, "th_vaccination", ESSENTIAL, S.PUGH, S.MERCK,
            grid("vc" to vc7, "bk" to bk4) { p -> p + ("w" to bkWeeks.getValue(p["bk"]!!).toString()) }),
        fam("cold_chain", HEALTH, "th_vaccination", ESSENTIAL, S.WOAH, S.MERCK,
            grid("cc" to cc7, "s" to SEASONS4) { p -> p + ("t" to "8") }),
        fam("injection_route", HEALTH, "th_vaccination", RECOMMENDED, S.MERCK, S.PUGH,
            grid("ro" to ro4, "a" to AGES7)),
        fam("needle_choice", HEALTH, "th_vaccination", RECOMMENDED, S.MERCK, S.SARGISON,
            grid("ro" to ro4, "a" to AGES7) { p -> p + ("mm" to needleMm.getValue(p["ro"]!!).toString()) }),
        fam("deworm_resistance", HEALTH, "th_disease", ESSENTIAL, S.SARGISON, S.WOAH,
            grid("a" to AGES7, "an" to an4) { p ->
                p + ("s" to if (p["an"] == "an_bz" || p["an"] == "an_lev") "spring" else "autumn") + ("pc" to "95")
            }),
        fam("famacha_use", HEALTH, "th_disease", RECOMMENDED, S.SARGISON, S.MERCK,
            grid("fm" to fm4, "a" to AGES7)),
        fam("fec_threshold", HEALTH, "th_disease", ADVANCED, S.SARGISON, S.MERCK,
            grid("a" to AGES7, "ep" to ep4) { p ->
                p + ("s" to if (p["ep"] == "ep_high" || p["ep"] == "ep_very") "spring" else "autumn")
            }),
        fam("quarantine_protocol", HEALTH, "th_biosecurity", ESSENTIAL, S.PUGH, S.WOAH,
            grid("o" to listOf("local", "market", "import", "show"), "a" to AGES7) { p -> p + ("d" to quarDays.getValue(p["o"]!!).toString()) }),
        fam("footrot", HEALTH, "th_hoof", ESSENTIAL, S.SARGISON, S.MERCK,
            grid("a" to AGES7, "s" to SEASONS4) { p -> p + ("pc" to "10") }),
        fam("lameness_score", HEALTH, "th_hoof", RECOMMENDED, S.SARGISON, S.FAWC,
            grid("ls" to ls4, "a" to AGES7)),
        fam("mastitis_ewe", HEALTH, "th_disease", ESSENTIAL, S.PUGH, S.MERCK,
            grid("us" to listOf("plug", "mastitis", "colostrum", "lesion"), "d" to DAYS7)),
        fam("pneumonia", HEALTH, "th_disease", ESSENTIAL, S.PUGH, S.MERCK,
            grid("a" to AGES7, "s" to SEASONS4) { p -> p + ("t" to "39.5") }),
        fam("neonatal_diarrhea", HEALTH, "th_neonatal", ESSENTIAL, S.PUGH, S.MERCK,
            grid("dc" to dc4, "ah" to listOf("a0", "a2", "a6", "a12", "a24", "a48", "a72"))),
        fam("enterotoxemia", HEALTH, "th_metabolic", ESSENTIAL, S.NRC, S.PUGH,
            grid("a" to AGES7, "sy" to SYSTEMS4)),
        fam("pregnancy_toxemia_h", HEALTH, "th_metabolic", ESSENTIAL, S.PUGH, S.NRC,
            grid("li" to LITTER4, "w" to WEEKS7)),
        fam("hypocalcemia", HEALTH, "th_metabolic", RECOMMENDED, S.PUGH, S.MERCK,
            grid("li" to LITTER4, "w" to WEEKS7)),
        fam("body_temp", HEALTH, "th_monitoring", ESSENTIAL, S.MERCK, S.PUGH,
            grid("a" to AGES7, "ts" to ts4)),
        fam("isolation_sick", HEALTH, "th_biosecurity", ESSENTIAL, S.WOAH, S.SARGISON,
            grid("v" to listOf("visitors", "vehicles", "tools", "dogs"), "pl" to listOf("farm_gate", "barn_door", "quarantine", "pasture", "feed_store", "lambing", "market"))),
        fam("notifiable", HEALTH, "th_biosecurity", ESSENTIAL, S.WOAH, S.FAO,
            grid("nd" to nd7, "sy" to SYSTEMS4)),
        fam("vet_record", DATA, "th_records", ESSENTIAL, S.WOAH, S.FAO,
            grid("vr" to vr7, "sy" to SYSTEMS4)),
        fam("antibiotic_prudence", HEALTH, "th_disease", ESSENTIAL, S.WOAH, S.MERCK,
            grid("wd" to wd7, "ab" to ab4)),
    )
}