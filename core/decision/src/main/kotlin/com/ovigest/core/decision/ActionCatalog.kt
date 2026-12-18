package com.ovigest.core.decision

import com.ovigest.core.domain.model.TaskDomain

/**
 * LOT COPILOT TRANSVERSAL — catalogue PUBLIC des actions recommandées.
 *
 * Source UNIQUE de la correspondance « ActionKind → tâche Assistant » :
 *  - [catalogKeyFor] : clé du catalogue TaskCatalog (contrat de chaînes EXISTANT,
 *    miroir volontaire documenté — les clés ne sont jamais dupliquées en base) ;
 *  - [catalogDomainFor] / [catalogGraceDaysFor] / [catalogMinutesFor] : valeurs du
 *    catalogue Assistant (feature:taskassistant/TaskCatalog.kt), reproduites ici pour
 *    rester dans un module JVM pur (aucune dépendance Android, même convention que
 *    DecisionShortcutMap.catalogKeyFor historiquement).
 *  - [estimatedMinutesFor] : durée indicative par action. Pour les actions couvertes
 *    par le catalogue, la valeur du catalogue prime ; sinon défaut DOCUMENTÉ (heuristique
 *    zootechnique : temps de contention + intervention + traçabilité). Toujours ESTIMATED :
 *    jamais présentée comme une mesure.
 *
 * TaskProgramPlanner (déduplication) et DecisionShortcutMap (raccourcis) délèguent ici :
 * une seule table, aucun doublon de logique métier.
 */
object ActionCatalog {

    /** Clé du catalogue Assistant tâches couvrant l'action (null = pas de routine équivalente). */
    fun catalogKeyFor(kind: ActionKind): String? = when (kind) {
        ActionKind.WEIGHING_STALE, ActionKind.DATA_WEIGHING -> "growth_weigh"
        ActionKind.BCS_SCORING_DUE, ActionKind.DATA_BCS -> "repro_bcs"
        ActionKind.VACCINE_OVERDUE, ActionKind.VACCINE_DUE, ActionKind.PRE_LAMBING_VACCINE -> "health_vaccine"
        ActionKind.PARASITE_WATCH, ActionKind.PARASITE_CLUSTER -> "health_deworm"
        ActionKind.LOW_STOCK, ActionKind.STOCK_RUNOUT, ActionKind.STOCK_ORDER, ActionKind.DATA_STOCK_USAGE -> "nutrition_stock"
        ActionKind.RATION_IMBALANCE, ActionKind.RATION_TRANSITION, ActionKind.RATION_COST_SWAP -> "nutrition_ration"
        ActionKind.KINDLING_SOON, ActionKind.KINDLING_ESTIMATED -> "lambing_prep"
        ActionKind.WITHDRAWAL_ACTIVE -> "health_withdrawal_end"
        ActionKind.QUARANTINE_OVERDUE -> "health_quarantine_release"
        ActionKind.MARGIN_REVIEW, ActionKind.FEED_COST_REVIEW, ActionKind.DATA_ECON -> "economics_review"
        ActionKind.STORAGE_CHECK -> "infra_clean"
        else -> null
    }

    /** Domaine Assistant de la clé catalogue (valeurs TaskCatalog, jamais le domaine de la reco). */
    fun catalogDomainFor(catalogKey: String): TaskDomain = when (catalogKey) {
        "growth_weigh", "growth_scale" -> TaskDomain.GROWTH
        "repro_bcs", "lambing_prep", "lambing_kit" -> TaskDomain.REPRODUCTION
        "health_vaccine", "health_deworm", "health_withdrawal_end", "health_quarantine_release" -> TaskDomain.HEALTH
        "nutrition_stock", "nutrition_ration" -> TaskDomain.NUTRITION
        "economics_review" -> TaskDomain.ECONOMICS
        "infra_clean", "infra_maintenance" -> TaskDomain.INFRASTRUCTURE
        "flock_water", "flock_fence", "flock_hoof", "flock_census" -> TaskDomain.FLOCK
        else -> TaskDomain.GENERAL
    }

    /** Tolérance de retard (jours) du catalogue Assistant pour la clé (0 si inconnue). */
    fun catalogGraceDaysFor(catalogKey: String): Int = when (catalogKey) {
        "health_vaccine", "growth_scale", "backup_restoretest" -> 7
        "health_deworm", "repro_bcs", "lambing_prep", "infra_clean" -> 5
        "nutrition_stock", "growth_weigh", "economics_review", "infra_maintenance" -> 3
        "nutrition_ration", "health_quarantine_release", "lambing_kit", "sync_check" -> 1
        else -> 0
    }

    /** Durée (minutes) du catalogue Assistant pour la clé (null si clé hors catalogue). */
    fun catalogMinutesFor(catalogKey: String): Int? = when (catalogKey) {
        "flock_water" -> 20
        "flock_fence" -> 45
        "flock_hoof" -> 120
        "flock_census" -> 60
        "health_vaccine" -> 60
        "health_deworm" -> 45
        "health_withdrawal_end" -> 20
        "health_quarantine_release" -> 30
        "nutrition_stock" -> 30
        "nutrition_ration" -> 25
        "repro_bcs" -> 40
        "lambing_prep" -> 90
        "lambing_kit" -> 30
        "growth_weigh" -> 60
        "growth_scale" -> 20
        "infra_clean" -> 90
        "infra_maintenance" -> 45
        "economics_review" -> 30
        "backup_restoretest" -> 30
        "sync_check" -> 10
        "reports_register" -> 25
        else -> null
    }

    /**
     * Durée indicative d'une action (minutes, ESTIMATED). Catalogue Assistant prioritaire ;
     * défauts documentés pour les actions sans routine équivalente (contention + geste + trace).
     */
    fun estimatedMinutesFor(kind: ActionKind): Int =
        catalogKeyFor(kind)?.let { catalogMinutesFor(it) } ?: when (kind) {
            ActionKind.DISEASE_CLUSTER -> 60
            ActionKind.WEIGHT_LOSS -> 20
            ActionKind.PREGNANCY_CHECK_DUE, ActionKind.PREGNANCY_CHECK_OVERDUE -> 30
            ActionKind.WEAN_PLAN, ActionKind.WEAN_OVERDUE -> 60
            ActionKind.COMMERCIAL_READY -> 60
            ActionKind.FLUSHING_PREP -> 30
            ActionKind.HEAT_STRESS_PREP -> 60
            ActionKind.FERTILITY_REVIEW, ActionKind.NEONATAL_REVIEW -> 30
            ActionKind.SIRE_ROTATION -> 45
            ActionKind.RENEWAL_PLAN, ActionKind.REPLACEMENT_SELECTION -> 45
            ActionKind.RAM_BSE -> 45
            ActionKind.MILK_DROP -> 20
            ActionKind.MILK_RECORD_STALE, ActionKind.DRY_OFF_PLAN -> 20
            ActionKind.CULL_REVIEW -> 30
            ActionKind.MATING_RISK -> 20
            ActionKind.LOT_OVERCROWD -> 60
            ActionKind.STOCK_OVERSTOCK -> 30
            ActionKind.WATER_SUPPLY -> 20
            ActionKind.DATA_COMPLETION, ActionKind.DATA_BIRTHDATES, ActionKind.DATA_PEDIGREE,
            ActionKind.DATA_REPRO, ActionKind.DATA_FEED_PRICES, ActionKind.DATA_FEED_ANALYSIS,
            ActionKind.DATA_EXPIRY, ActionKind.DATA_ANOMALY,
            -> 10
            else -> 20
        }
}