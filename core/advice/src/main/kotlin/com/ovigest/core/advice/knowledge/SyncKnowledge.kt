package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Synchronisation (P2P, conflits, intégrité). */
internal object SyncKnowledge {
    private val rec7 = listOf("rec_birth", "rec_mating", "rec_weighing", "rec_treatment", "rec_sale", "rec_death", "rec_movement")
    private val cf7 = listOf("cf_edit", "cf_delete", "cf_price", "cf_weight", "cf_health", "cf_move", "cf_note")
    private val at7 = listOf("at_photo", "at_vet", "at_lab", "at_invoice", "at_contract", "at_id", "at_other")
    private val pm4 = listOf("pm_bluetooth", "pm_nearby", "pm_wifi", "pm_location")
    private val sd7 = listOf("sd_breed", "sd_feed", "sd_location", "sd_lot", "sd_partner", "sd_med", "sd_vaccine")
    private val ck7 = listOf("ck_count", "ck_code", "ck_weight", "ck_health", "ck_price", "ck_file", "ck_conflict")

    val families: List<TipFamily> = listOf(
        fam("syn_pair_verify", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "d" to DAYS7) { p -> p + ("n" to "4") }),
        fam("syn_same_schema", MANAGEMENT, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_incremental_cursor", DATA, "th_sync", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_tombstone_propagate", DATA, "th_records", ESSENTIAL, S.FAO, S.INRA,
            grid("rec" to rec7, "sy" to SYSTEMS4)),
        fam("syn_conflict_keep_both", DATA, "th_sync", ESSENTIAL, S.FAO, S.INRA,
            grid("cf" to cf7, "sy" to SYSTEMS4)),
        fam("syn_conflict_resolve", DATA, "th_sync", ESSENTIAL, S.FAO, S.SARGISON,
            grid("cf" to cf7, "sy" to SYSTEMS4)),
        fam("syn_lww_deterministic", DATA, "th_sync", ADVANCED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_file_resume", DATA, "th_sync", ESSENTIAL, S.FAO, S.WOAH,
            grid("at" to at7, "sy" to SYSTEMS4)),
        fam("syn_file_hash", DATA, "th_security", ESSENTIAL, S.FAO, S.WOAH,
            grid("at" to at7, "sy" to SYSTEMS4)),
        fam("syn_no_server", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_permissions", MANAGEMENT, "th_sync", RECOMMENDED, S.WOAH, S.FAO,
            grid("pm" to pm4, "w" to WEEKS7)),
        fam("syn_keep_screen_on", MANAGEMENT, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_backup_before", MANAGEMENT, "th_backup", ESSENTIAL, S.FAO, S.WOAH,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_idempotent_replay", DATA, "th_sync", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_version_floor", DATA, "th_data", ADVANCED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_attachment_private", DATA, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("at" to at7, "sy" to SYSTEMS4)),
        fam("syn_partial_clean", DATA, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_direction_both", DATA, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_timeout_retry", MANAGEMENT, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_untrusted_refuse", MANAGEMENT, "th_security", ESSENTIAL, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_audit_log", MANAGEMENT, "th_security", RECOMMENDED, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_seed_ids", DATA, "th_data", ESSENTIAL, S.FAO, S.INRA,
            grid("sd" to sd7, "sy" to SYSTEMS4)),
        fam("syn_changelog_mirror", DATA, "th_sync", ADVANCED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7)),
        fam("syn_session_resume", MANAGEMENT, "th_sync", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "d" to DAYS7)),
        fam("syn_post_sync_check", MANAGEMENT, "th_records", ESSENTIAL, S.SARGISON, S.FAO,
            grid("ck" to ck7, "sy" to SYSTEMS4)),
    )
}