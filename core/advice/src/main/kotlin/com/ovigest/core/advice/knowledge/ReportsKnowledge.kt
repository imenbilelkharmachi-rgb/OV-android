package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Rapports (qualité des données, export, interprétation). */
internal object ReportsKnowledge {
    private val per7 = listOf("per_month", "per_30d", "per_year", "per_season", "per_lactation", "per_campaign", "per_batch")
    private val vk4 = listOf("vk_measured", "vk_estimated", "vk_calculated", "vk_mixed")
    private val kp7 = listOf("kp_fertility", "kp_prolificacy", "kp_mortality", "kp_adg", "kp_margin", "kp_feedshare", "kp_milk")
    private val wd4 = listOf("wd_abx", "wd_nsaid", "wd_anthelm", "wd_coccidio")
    private val vr7 = listOf("vr_date", "vr_animal", "vr_drug", "vr_dose", "vr_batch", "vr_withdrawal", "vr_vet")
    private val tx7 = listOf("tx_feed", "tx_vet", "tx_sale", "tx_purchase", "tx_labor", "tx_invest", "tx_other")
    private val cur4 = listOf("cur_tnd", "cur_dzd", "cur_mad", "cur_eur")
    private val fmt4 = listOf("fmt_csv", "fmt_json", "fmt_pdf", "fmt_print")
    private val sh4 = listOf("sh_file", "sh_email", "sh_messenger", "sh_usb")
    private val ol7 = listOf("ol_weight", "ol_price", "ol_milk", "ol_epg", "ol_litter", "ol_cost", "ol_date")
    private val un7 = listOf("un_kg", "un_liter", "un_pct", "un_mj", "un_g", "un_cm", "un_days")
    private val lg4 = listOf("lg_fr", "lg_ar", "lg_en", "lg_system")
    private val rec7 = listOf("rec_birth", "rec_mating", "rec_weighing", "rec_treatment", "rec_sale", "rec_death", "rec_movement")
    private val dec7 = listOf("dec_cull", "dec_treat", "dec_feed", "dec_mate", "dec_sell", "dec_vaccinate", "dec_move")

    val families: List<TipFamily> = listOf(
        fam("rep_period_align", DATA, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("per" to per7, "sy" to SYSTEMS4)),
        fam("rep_measured_vs_est", DATA, "th_data", ESSENTIAL, S.INRA, S.FAO,
            grid("vk" to vk4, "w" to WEEKS7)),
        fam("rep_denominator_check", DATA, "th_data", ESSENTIAL, S.FAO, S.SARGISON,
            grid("kp" to kp7, "sy" to SYSTEMS4)),
        fam("rep_zero_denominator", DATA, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("kp" to kp7, "sy" to SYSTEMS4)),
        fam("rep_mortality_window", HEALTH, "th_neonatal", ESSENTIAL, S.FAO, S.PUGH,
            grid("li" to LITTER4, "d" to DAYS7) { p -> p + ("d" to "7") }),
        fam("rep_fertility_denom", REPRODUCTION, "th_fertility", ESSENTIAL, S.SARGISON, S.INRA,
            grid("sy" to SYSTEMS4, "br" to BREEDS7)),
        fam("rep_prolificacy_denom", REPRODUCTION, "th_fertility", RECOMMENDED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "pa" to listOf("p1", "p2", "p3", "p4"))),
        fam("rep_adg_interval", GROWTH, "th_gmq", RECOMMENDED, S.NRC, S.INRA,
            grid("a" to AGES7, "sy" to SYSTEMS4) { p -> p + ("d" to "14") }),
        fam("rep_withdrawal_export", HEALTH, "th_withdrawal", ESSENTIAL, S.WOAH, S.MERCK,
            grid("wd" to wd4, "d" to DAYS7)),
        fam("rep_health_audit", HEALTH, "th_records", ESSENTIAL, S.WOAH, S.PUGH,
            grid("vr" to vr7, "sy" to SYSTEMS4)),
        fam("rep_econ_reconcile", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("tx" to tx7, "sy" to SYSTEMS4)),
        fam("rep_currency_label", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("cur" to cur4, "w" to WEEKS7)),
        fam("rep_csv_utf8", DATA, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("fmt" to fmt4, "w" to WEEKS7)),
        fam("rep_share_privacy", DATA, "th_data", ESSENTIAL, S.WOAH, S.FAO,
            grid("sh" to sh4, "w" to WEEKS7)),
        fam("rep_empty_period", DATA, "th_data", RECOMMENDED, S.FAO, S.INRA,
            grid("per" to per7, "sy" to SYSTEMS4)),
        fam("rep_trend_min_points", GROWTH, "th_gmq", RECOMMENDED, S.NRC, S.INRA,
            grid("a" to AGES7, "sy" to SYSTEMS4) { p -> p + ("n" to "2") }),
        fam("rep_outlier_flag", DATA, "th_data", ADVANCED, S.FAO, S.SARGISON,
            grid("ol" to ol7, "sy" to SYSTEMS4)),
        fam("rep_unit_consistency", DATA, "th_data", ESSENTIAL, S.INRA, S.FAO,
            grid("un" to un7, "sy" to SYSTEMS4)),
        fam("rep_language_export", DATA, "th_data", RECOMMENDED, S.FAO, S.INRA,
            grid("lg" to lg4, "w" to WEEKS7)),
        fam("rep_backup_before_share", DATA, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("rep_version_stamp", DATA, "th_data", RECOMMENDED, S.FAO, S.INRA,
            grid("fmt" to fmt4, "w" to WEEKS7)),
        fam("rep_conflict_note", DATA, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("rep_soft_delete_note", DATA, "th_records", ESSENTIAL, S.FAO, S.INRA,
            grid("rec" to rec7, "sy" to SYSTEMS4)),
        fam("rep_kpi_target_compare", DATA, "th_kpi", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "sy" to SYSTEMS4)),
        fam("rep_decision_log", DATA, "th_records", RECOMMENDED, S.SARGISON, S.FAO,
            grid("dec" to dec7, "sy" to SYSTEMS4)),
    )
}