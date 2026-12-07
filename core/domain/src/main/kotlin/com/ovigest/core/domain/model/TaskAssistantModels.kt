package com.ovigest.core.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/**
 * LOT ASSISTANT — modèles du module de planification des tâches d'élevage.
 *
 * Principes (alignés sur le reste de l'application) :
 *  - suppression LOGIQUE (deletedAt) : les tombstones alimentent la synchronisation ;
 *  - aucune donnée inventée : une ancre zootechnique indisponible ne produit aucune échéance ;
 *  - le retard est DÉRIVÉ (date < aujourd'hui), jamais stocké, jamais auto-sauté ;
 *  - le catalogue prédéfini vit EN CODE (traduit par ressources), jamais dupliqué en base.
 */

enum class TaskDomain { FLOCK, HEALTH, REPRODUCTION, NUTRITION, GROWTH, PRODUCTION, ECONOMICS, INFRASTRUCTURE, GENERAL }

enum class TaskPriority { LOW, NORMAL, HIGH, CRITICAL }

/** Les NOMS font partie du contrat de synchronisation : ne jamais renommer sans migration. */
enum class TaskStatus { PLANNED, IN_PROGRESS, DONE, SKIPPED }

enum class WorkerRole { SHEPHERD, FEEDING, HEALTH, MAINTENANCE, VERSATILE, OTHER }

enum class Hemisphere { NORTH, SOUTH }

enum class SeasonAnchor { WINTER, SPRING, SUMMER, AUTUMN, MATING_START, MATING_END, LAMBING_START, EID_AL_ADHA }

/**
 * Récurrence sérialisée en JSON dans une colonne TEXT.
 * Les @SerialName sont un contrat de synchronisation inter-appareils : ne jamais les renommer.
 */
@Serializable
sealed interface TaskRecurrence {
    @Serializable @SerialName("daily")
    data object Daily : TaskRecurrence

    /** Jours ISO-8601 : 1 = lundi … 7 = dimanche. */
    @Serializable @SerialName("weekly")
    data class Weekly(val days: Set<Int>) : TaskRecurrence

    /** Jour 1..31, ramené à la longueur du mois (31 → 28/29/30). */
    @Serializable @SerialName("monthly")
    data class Monthly(val day: Int) : TaskRecurrence

    /** months = 3 (trimestriel) ou 6 (semestriel) ; anchorMonth fixe la phase. */
    @Serializable @SerialName("nmonths")
    data class EveryNMonths(val months: Int, val anchorMonth: Int, val day: Int) : TaskRecurrence

    @Serializable @SerialName("yearly")
    data class Yearly(val month: Int, val day: Int) : TaskRecurrence

    /** offsetDays ∈ [-120, +120] autour de l'ancre ; hémisphère pour les saisons météorologiques. */
    @Serializable @SerialName("seasonal")
    data class Seasonal(
        val anchor: SeasonAnchor,
        val offsetDays: Int,
        val hemisphere: Hemisphere = Hemisphere.NORTH,
    ) : TaskRecurrence

    @Serializable @SerialName("once")
    data class Once(val epochDay: Long) : TaskRecurrence
}

data class TaskStep(val id: String, val title: String)

/** Modèle personnalisé (persisté + synchronisé). */
data class TaskTemplate(
    val id: String,
    val title: String,
    val description: String?,
    val domain: TaskDomain,
    val recurrence: TaskRecurrence,
    val steps: List<TaskStep>,
    val estimatedMinutes: Int?,
    val priority: TaskPriority,
    val graceDays: Int,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant?,
)

/**
 * Planification active. Source = catalogKey (code) OU templateId (base), jamais les deux.
 * [recurrence] est l'horaire EFFECTIF : copié du catalogue à l'activation puis éditable.
 * Les étapes et le titre ne sont PAS copiés (aucune duplication de contenu).
 */
data class TaskPlan(
    val id: String,
    val catalogKey: String?,
    val templateId: String?,
    val titleOverride: String?,
    val domain: TaskDomain,
    val recurrence: TaskRecurrence,
    val startDate: LocalDate,
    val graceDays: Int,
    val reminderEnabled: Boolean,
    val assigneeId: String?,
    val lotId: String?,
    val active: Boolean,
    val notes: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant?,
)

data class TaskOccurrence(
    val id: String,
    val planId: String,
    val dueDate: LocalDate,
    val status: TaskStatus,
    val startedAt: Instant?,
    val completedAt: Instant?,
    val doneStepIds: Set<String>,
    val assigneeId: String?,
    val notes: String?,
    val costAmount: Double?,
    val expenseId: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant?,
) {
    val isOpen: Boolean get() = status == TaskStatus.PLANNED || status == TaskStatus.IN_PROGRESS
    fun isOverdue(today: LocalDate): Boolean = isOpen && dueDate.isBefore(today)
}

/** Personnel de l'exploitation. Distinct de comm_contacts (tiers externes). */
data class TaskWorker(
    val id: String,
    val name: String,
    val role: WorkerRole,
    val phone: String?,
    val active: Boolean,
    val notes: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant?,
)

/**
 * Ancres zootechniques résolues depuis les données réelles.
 * null = indisponible → AUCUNE occurrence produite pour l'ancre concernée.
 * [lambingEstimated] = true quand la date est déduite de la lutte (gestation 150 j).
 */
data class TaskAnchorContext(
    val matingStart: LocalDate? = null,
    val matingEnd: LocalDate? = null,
    val lambingStart: LocalDate? = null,
    val lambingEstimated: Boolean = false,
)

/** Projections lecture seule des modules existants (port — aucune duplication de données). */
data class TaskAnimalRef(val id: String, val code: String, val lotId: String?, val alive: Boolean)
data class TaskLotRef(val id: String, val name: String)
data class TaskStockRef(val id: String, val name: String, val quantityKg: Double, val thresholdKg: Double?)
data class TaskCampaignRef(val id: String, val name: String, val start: LocalDate, val end: LocalDate?)
data class TaskWeighingRef(val animalId: String?, val date: LocalDate, val weightKg: Double)

/** Types d'entités publiés dans le changelog de synchronisation. */
object TaskEntityTypes {
    const val WORKER = "ta_worker"
    const val TEMPLATE = "ta_template"
    const val PLAN = "ta_plan"
    const val OCCURRENCE = "ta_occurrence"
}