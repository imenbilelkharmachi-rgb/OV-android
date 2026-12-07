package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Sauvegarde (protection, chiffrement, restauration). */
internal object BackupKnowledge {
    private val pw7 = listOf("pw_length", "pw_unique", "pw_secret", "pw_store", "pw_change", "pw_backup", "pw_restore")
    private val bk4 = listOf("bk_full", "bk_incremental", "bk_auto", "bk_pre")
    private val dm7 = listOf("dm_flock", "dm_repro", "dm_health", "dm_nutrition", "dm_production", "dm_econ", "dm_infra")
    private val rec7 = listOf("rec_birth", "rec_mating", "rec_weighing", "rec_treatment", "rec_sale", "rec_death", "rec_movement")
    private val at7 = listOf("at_photo", "at_vet", "at_lab", "at_invoice", "at_contract", "at_id", "at_other")
    private val st7 = listOf("st_files", "st_db", "st_prefs", "st_cache", "st_backup", "st_reports", "st_audit")
    private val sh4 = listOf("sh_file", "sh_email", "sh_messenger", "sh_usb")
    private val set7 = listOf("set_language", "set_currency", "set_farm", "set_milk", "set_contrast", "set_advice", "set_backup")

    val families: List<TipFamily> = listOf(
        fam("bak_three_two_one", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("sy" to SYSTEMS4, "d" to DAYS7) { p -> p + ("n" to "3") }),
        fam("bak_daily_auto", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("bak_password_portable", MANAGEMENT, "th_security", ESSENTIAL, S.FAO, S.WOAH,
            grid("pw" to pw7, "sy" to SYSTEMS4) { p -> p + ("n" to "8") }),
        fam("bak_device_bound", MANAGEMENT, "th_security", ESSENTIAL, S.FAO, S.WOAH,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("bak_verify_before_restore", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("bk" to bk4, "d" to DAYS7)),
        fam("bak_safety_before_restore", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("bk" to bk4, "d" to DAYS7)),
        fam("bak_incremental_chain", MANAGEMENT, "th_backup", RECOMMENDED, S.FAO, S.INRA,
            grid("bk" to bk4, "w" to WEEKS7)),
        fam("bak_selective_merge", MANAGEMENT, "th_backup", RECOMMENDED, S.FAO, S.INRA,
            grid("dm" to dm7, "sy" to SYSTEMS4)),
        fam("bak_full_replace", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("bk" to bk4, "d" to DAYS7)),
        fam("bak_schema_version", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("bak_tombstone_preserve", DATA, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("rec" to rec7, "sy" to SYSTEMS4)),
        fam("bak_identity_excluded", DATA, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("bak_attachments_hash", DATA, "th_data", ESSENTIAL, S.FAO, S.WOAH,
            grid("at" to at7, "sy" to SYSTEMS4)),
        fam("bak_encrypt_aes", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "w" to WEEKS7) { p -> p + ("n" to "256") }),
        fam("bak_kdf_argon", MANAGEMENT, "th_security", ADVANCED, S.FAO, S.WOAH,
            grid("pw" to pw7, "sy" to SYSTEMS4) { p -> p + ("n" to "64") }),
        fam("bak_retention_auto", MANAGEMENT, "th_backup", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7) { p -> p + ("n" to "7") }),
        fam("bak_retention_pre", MANAGEMENT, "th_backup", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7) { p -> p + ("n" to "3") }),
        fam("bak_offsite_copy", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("s" to SEASONS4, "d" to DAYS7)),
        fam("bak_test_restore", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.SARGISON,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("bak_no_public_storage", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("st" to st7, "sy" to SYSTEMS4)),
        fam("bak_share_readonly", MANAGEMENT, "th_security", RECOMMENDED, S.WOAH, S.FAO,
            grid("sh" to sh4, "w" to WEEKS7)),
        fam("bak_cursor_floor", DATA, "th_data", ADVANCED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("bak_conflict_note", DATA, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("bak_settings_travel", MANAGEMENT, "th_settings", RECOMMENDED, S.FAO, S.INRA,
            grid("set" to set7, "sy" to SYSTEMS4)),
        fam("bak_log_audit", MANAGEMENT, "th_security", RECOMMENDED, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
    )
}