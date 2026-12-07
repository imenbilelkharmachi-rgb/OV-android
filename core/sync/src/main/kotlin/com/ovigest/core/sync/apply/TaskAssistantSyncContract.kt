package com.ovigest.core.sync.apply

/**
 * LOT ASSISTANT — contrat de synchronisation des 4 tables de tâches.
 *
 * Aucun codec spécifique n'est nécessaire : PayloadCodec transporte les colonnes SQL
 * telles quelles ; `recurrenceJson`, `stepsJson` et `doneStepIdsJson` sont de simples
 * colonnes TEXT et transitent sans transformation.
 *
 * `deletedByDeviceId` est OBLIGATOIRE : SyncApplier l'écrit lors d'un DELETE distant.
 * Les noms de colonnes doivent rester strictement alignés sur les entités Room et sur
 * la migration 5 → 6 (contrôle colonne par colonne effectué au LOT 3).
 */
object TaskAssistantSyncContract {

    /** Types publiés dans le changelog (identiques à TaskEntityTypes côté domaine). */
    const val WORKER = "ta_worker"
    const val TEMPLATE = "ta_template"
    const val PLAN = "ta_plan"
    const val OCCURRENCE = "ta_occurrence"

    private const val SYNC_COLUMNS =
        "createdAt,updatedAt,deletedAt,deletedByDeviceId,syncVersion,updatedByDeviceId"

    val tables: Map<String, String> = mapOf(
        WORKER to "ta_workers",
        TEMPLATE to "ta_templates",
        PLAN to "ta_plans",
        OCCURRENCE to "ta_occurrences",
    )

    val allowedColumns: Map<String, Set<String>> = mapOf(
        WORKER to columns("id,name,role,phone,active,notes"),
        TEMPLATE to columns("id,title,description,domain,recurrenceJson,stepsJson,estimatedMinutes,priority,graceDays"),
        PLAN to columns(
            "id,catalogKey,templateId,titleOverride,domain,recurrenceJson,startDateEpochDay," +
                "graceDays,reminderEnabled,assigneeId,lotId,active,notes",
        ),
        OCCURRENCE to columns(
            "id,planId,dueDateEpochDay,status,startedAt,completedAt,doneStepIdsJson," +
                "assigneeId,notes,costAmount,expenseId",
        ),
    )

    /** Ordre d'application : aucune FK entre ces tables, mais on garde l'ordre logique. */
    val orderedTypes: List<String> = listOf(WORKER, TEMPLATE, PLAN, OCCURRENCE)

    private fun columns(business: String): Set<String> =
        (business + "," + SYNC_COLUMNS).split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}