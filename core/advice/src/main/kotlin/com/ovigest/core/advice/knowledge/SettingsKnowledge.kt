package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Réglages (configuration, langue, devise, préférences). */
internal object SettingsKnowledge {
    private val lg4 = listOf("lg_fr", "lg_ar", "lg_en", "lg_system")
    private val cur4 = listOf("cur_tnd", "cur_dzd", "cur_mad", "cur_eur")
    private val tx7 = listOf("tx_feed", "tx_vet", "tx_sale", "tx_purchase", "tx_labor", "tx_invest", "tx_other")
    private val fp7 = listOf("fp_name", "fp_owner", "fp_country", "fp_currency", "fp_language", "fp_created", "fp_id")
    private val ct4 = listOf("ct_tn", "ct_dz", "ct_ma", "ct_other")
    private val thm4 = listOf("thm_light", "thm_dark", "thm_dynamic", "thm_contrast")
    private val pw7 = listOf("pw_length", "pw_unique", "pw_secret", "pw_store", "pw_change", "pw_backup", "pw_restore")
    private val st7 = listOf("st_files", "st_db", "st_prefs", "st_cache", "st_backup", "st_reports", "st_audit")
    private val un7 = listOf("un_kg", "un_liter", "un_pct", "un_mj", "un_g", "un_cm", "un_days")
    private val fd7 = listOf("fd_forage", "fd_energy", "fd_protein", "fd_byproduct", "fd_mineral", "fd_milk", "fd_starter")
    private val wd4 = listOf("wd_abx", "wd_nsaid", "wd_anthelm", "wd_coccidio")
    private val vc4 = listOf("vc_entero", "vc_pasteurella", "vc_clostridial", "vc_ppr")
    private val task7 = listOf("task_feed", "task_water", "task_vaccine", "task_deworm", "task_shear", "task_lambing", "task_mating")

    val families: List<TipFamily> = listOf(
        fam("set_language_rtl", MANAGEMENT, "th_settings", ESSENTIAL, S.FAO, S.INRA,
            grid("lg" to lg4, "w" to WEEKS7)),
        fam("set_currency_choice", ECONOMY, "th_settings", ESSENTIAL, S.FAO, S.INRA,
            grid("cur" to cur4, "w" to WEEKS7)),
        fam("set_currency_no_mix", DATA, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("cur" to cur4, "tx" to tx7)),
        fam("set_farm_profile", MANAGEMENT, "th_settings", ESSENTIAL, S.FAO, S.INRA,
            grid("fp" to fp7, "sy" to SYSTEMS4)),
        fam("set_country_default", MANAGEMENT, "th_settings", RECOMMENDED, S.FAO, S.INRA,
            grid("ct" to ct4, "w" to WEEKS7)),
        fam("set_milk_toggle", MANAGEMENT, "th_milk", RECOMMENDED, S.INRA, S.FAO,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("set_dynamic_color", MANAGEMENT, "th_settings", ADVANCED, S.FAO, S.INRA,
            grid("thm" to thm4, "w" to WEEKS7)),
        fam("set_high_contrast", MANAGEMENT, "th_settings", RECOMMENDED, S.FAO, S.FAWC,
            grid("thm" to thm4, "w" to WEEKS7)),
        fam("set_advice_toggle", MANAGEMENT, "th_settings", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("set_advice_favorites", MANAGEMENT, "th_settings", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("set_backup_auto", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("set_backup_password", MANAGEMENT, "th_security", ESSENTIAL, S.FAO, S.WOAH,
            grid("pw" to pw7, "sy" to SYSTEMS4) { p -> p + ("n" to "8") }),
        fam("set_sync_trust", MANAGEMENT, "th_sync", ESSENTIAL, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("set_device_identity", DATA, "th_sync", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("set_data_private", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("st" to st7, "sy" to SYSTEMS4)),
        fam("set_no_cloud", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("set_locale_numbers", DATA, "th_settings", RECOMMENDED, S.FAO, S.INRA,
            grid("lg" to lg4, "w" to WEEKS7)),
        fam("set_date_format", DATA, "th_settings", RECOMMENDED, S.FAO, S.INRA,
            grid("lg" to lg4, "w" to WEEKS7)),
        fam("set_units_consistent", DATA, "th_data", ESSENTIAL, S.INRA, S.FAO,
            grid("un" to un7, "sy" to SYSTEMS4)),
        fam("set_breed_gestation", REPRODUCTION, "th_gestation", RECOMMENDED, S.INRA, S.PUGH,
            grid("br" to BREEDS7, "li" to LITTER4) { p -> p + ("d" to "150") }),
        fam("set_growth_targets", GROWTH, "th_gmq", RECOMMENDED, S.NRC, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4)),
        fam("set_feed_values", NUTRITION, "th_feeding", ESSENTIAL, S.INRA, S.NRC,
            grid("fd" to fd7, "sy" to SYSTEMS4)),
        fam("set_medication_defaults", HEALTH, "th_withdrawal", ESSENTIAL, S.WOAH, S.MERCK,
            grid("wd" to wd4, "d" to DAYS7)),
        fam("set_vaccine_schedule", HEALTH, "th_vaccination", ESSENTIAL, S.PUGH, S.WOAH,
            grid("vc" to vc4, "w" to WEEKS7)),
        fam("set_review_season", MANAGEMENT, "th_settings", RECOMMENDED, S.SARGISON, S.FAO,
            grid("s" to SEASONS4, "task" to task7)),
    )
}