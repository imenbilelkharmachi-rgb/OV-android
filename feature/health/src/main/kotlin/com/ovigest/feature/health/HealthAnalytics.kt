package com.ovigest.feature.health

import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT H1 — aide à la décision sanitaire. Moteur PUR (sans I/O), testé JVM.
 *
 * Garanties alignées sur core/zootech :
 *  - entités supprimées (deletedAt != null) exclues ;
 *  - animaux non vivants exclus via [aliveAnimalIds] ;
 *  - dénominateur nul -> pourcentage null (rendu « — »), jamais un zéro inventé ;
 *  - bornes de dates incluses ; calculs en LocalDate (aucun fuseau).
 *
 * Seuils sourcés (catalogue core/advice) :
 *  - FAMACHA : ne traiter que 4–5, laisser 1–2 en refugia — health.famacha_use (Sargison 2008 ; WOAH) ;
 *  - FECRT : fenêtre 10–14 j, efficacité >= 95 % — health.deworm_resistance (Sargison 2008 ; WOAH) ;
 *  - bandes OPG < 200 / 200–499 / 500–1000 / > 1000 — dashboard.kpi_parasite_watch.
 *
 * K2 : les propriétés nullables d'autres modules sont liées dans des val locales.
 */
object HealthAnalytics {

    const val FAMACHA_TREAT_MIN = 4
    const val FECRT_MIN_DAYS = 10L
    const val FECRT_MAX_DAYS = 14L
    const val FECRT_EFFICACY_PERCENT = 95.0
    const val EPG_MODERATE_MIN = 200
    const val EPG_HIGH_MIN = 500
    const val EPG_VERY_HIGH_MIN = 1000
    const val RECURRENCE_WINDOW_DAYS = 30L
    const val BOOSTER_HORIZON_DAYS = 30L

    enum class EpgBand { LOW, MODERATE, HIGH, VERY_HIGH }
    enum class FamachaAction { TREAT, RECHECK, REFUGIA }

    data class ParasiteCandidate(
        val animalId: String,
        val testDate: LocalDate,
        val epg: Int?,
        val band: EpgBand?,
        val famacha: Int?,
        val action: FamachaAction,
    )

    data class ParasiteTriage(
        val toTreat: List<ParasiteCandidate>,
        val toRecheck: List<ParasiteCandidate>,
        val refugiaPercent: Double?,
        val assessedCount: Int,
    )

    data class FecrtResult(
        val animalId: String,
        val preDate: LocalDate,
        val postDate: LocalDate,
        val preEpg: Int,
        val postEpg: Int,
        val reductionPercent: Double,
        val effective: Boolean,
    )

    data class Recurrence(
        val animalId: String,
        val medicationName: String,
        val firstDate: LocalDate,
        val secondDate: LocalDate,
        val daysBetween: Long,
    )

    data class MorbiditySummary(
        val affectedAnimals: Int,
        val aliveCount: Int,
        val incidencePercent: Double?,
    )

    data class VaccineCoverage(
        val vaccineId: String,
        val vaccinatedAnimals: Int,
        val aliveCount: Int,
        val percent: Double?,
    )

    data class ProphylaxisSummary(
        val coverage: List<VaccineCoverage>,
        val overdue: List<Vaccination>,
        val upcoming: List<Vaccination>,
    )

    data class QuarantineAlert(val quarantine: Quarantine, val daysOverdue: Long)

    data class WithdrawalStatus(
        val animalId: String,
        val meatUntil: LocalDate?,
        val milkUntil: LocalDate?,
        val meatDaysLeft: Long?,
        val milkDaysLeft: Long?,
    )

    fun epgBand(epg: Int): EpgBand = when {
        epg < EPG_MODERATE_MIN -> EpgBand.LOW
        epg < EPG_HIGH_MIN -> EpgBand.MODERATE
        epg <= EPG_VERY_HIGH_MIN -> EpgBand.HIGH
        else -> EpgBand.VERY_HIGH
    }

    /** Dernier test par animal vivant ; FAMACHA prioritaire, OPG en appoint (confirmation). */
    fun parasiteTriage(coprology: List<CoprologyTest>, aliveAnimalIds: Set<String>): ParasiteTriage {
        val latest = coprology.asSequence()
            .filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
            .filter { it.famachaScore != null || it.epg != null }
            .groupBy { it.animalId }
            .mapValues { (_, tests) -> tests.sortedWith(compareBy({ it.testDate }, { it.id })).last() }

        val candidates = latest.values.map { test ->
            val epg = test.epg
            val fm = test.famachaScore
            val band = epg?.let { epgBand(it) }
            val action = when {
                fm != null && fm >= FAMACHA_TREAT_MIN -> FamachaAction.TREAT
                fm == 3 -> FamachaAction.RECHECK
                fm != null -> FamachaAction.REFUGIA
                band == EpgBand.HIGH || band == EpgBand.VERY_HIGH -> FamachaAction.RECHECK
                else -> FamachaAction.REFUGIA
            }
            ParasiteCandidate(test.animalId, test.testDate, epg, band, fm, action)
        }
        val scored = candidates.filter { it.famacha != null }
        val refugia = scored.count { it.action == FamachaAction.REFUGIA }
        val order = compareByDescending<ParasiteCandidate> { it.famacha ?: 0 }
            .thenByDescending { it.epg ?: 0 }
            .thenBy { it.animalId }
        return ParasiteTriage(
            toTreat = candidates.filter { it.action == FamachaAction.TREAT }.sortedWith(order),
            toRecheck = candidates.filter { it.action == FamachaAction.RECHECK }.sortedWith(order),
            refugiaPercent = if (scored.isEmpty()) null else refugia * 100.0 / scored.size,
            assessedCount = candidates.size,
        )
    }

    /**
     * FECRT : dernier test postérieur valide avec un test initial 10–14 j avant, OPG initial > 0.
     * Réduction >= 95 % = efficace ; sinon suspicion de résistance (avis vétérinaire,
     * jamais de doublement de dose — health.deworm_resistance).
     */
    fun fecrt(coprology: List<CoprologyTest>, aliveAnimalIds: Set<String>): List<FecrtResult> =
        coprology.filter { it.deletedAt == null && it.animalId in aliveAnimalIds && it.epg != null }
            .groupBy { it.animalId }
            .mapNotNull { (animalId, tests) ->
                val sorted = tests.sortedWith(compareBy({ it.testDate }, { it.id }))
                for (post in sorted.asReversed()) {
                    val postEpg = post.epg ?: continue
                    val pre = sorted.lastOrNull { candidate ->
                        val gap = ChronoUnit.DAYS.between(candidate.testDate, post.testDate)
                        gap in FECRT_MIN_DAYS..FECRT_MAX_DAYS && (candidate.epg ?: 0) > 0
                    } ?: continue
                    val preEpg = pre.epg ?: continue
                    val reduction = (preEpg - postEpg) * 100.0 / preEpg
                    return@mapNotNull FecrtResult(
                        animalId, pre.testDate, post.testDate, preEpg, postEpg,
                        reduction, reduction >= FECRT_EFFICACY_PERCENT,
                    )
                }
                null
            }
            .sortedWith(compareByDescending<FecrtResult> { it.postDate }.thenBy { it.animalId })

    /** Re-traitements du même animal avec le même médicament dans une fenêtre de 1–30 jours. */
    fun recurrences(
        treatments: List<Treatment>,
        aliveAnimalIds: Set<String>,
        windowDays: Long = RECURRENCE_WINDOW_DAYS,
    ): List<Recurrence> =
        treatments.filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
            .groupBy { it.animalId to it.medicationName }
            .flatMap { (key, list) ->
                val sorted = list.sortedWith(compareBy({ it.startDate }, { it.id }))
                sorted.zipWithNext().mapNotNull { (a, b) ->
                    val gap = ChronoUnit.DAYS.between(a.startDate, b.startDate)
                    if (gap in 1..windowDays) {
                        Recurrence(key.first, key.second, a.startDate, b.startDate, gap)
                    } else {
                        null
                    }
                }
            }
            .sortedWith(compareByDescending<Recurrence> { it.secondDate }.thenBy { it.animalId })

    /** Morbidité : animaux vivants avec >= 1 observation ou soin sur la période, rapportée à l'effectif. */
    fun morbidity(
        records: List<HealthRecord>,
        treatments: List<Treatment>,
        aliveAnimalIds: Set<String>,
        from: LocalDate,
        to: LocalDate,
    ): MorbiditySummary {
        val affected = buildSet {
            records.filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
                .filter { !it.recordDate.isBefore(from) && !it.recordDate.isAfter(to) }
                .mapTo(this) { it.animalId }
            treatments.filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
                .filter { !it.startDate.isBefore(from) && !it.startDate.isAfter(to) }
                .mapTo(this) { it.animalId }
        }
        val alive = aliveAnimalIds.size
        return MorbiditySummary(
            affectedAnimals = affected.size,
            aliveCount = alive,
            incidencePercent = if (alive == 0) null else affected.size * 100.0 / alive,
        )
    }

    /**
     * Prophylaxie : couverture par vaccin sur la période ; rappels calculés sur la DERNIÈRE
     * dose par (animal, vaccin) — une revaccination annule l'ancien rappel.
     */
    fun prophylaxis(
        vaccinations: List<Vaccination>,
        aliveAnimalIds: Set<String>,
        today: LocalDate,
        from: LocalDate,
        to: LocalDate,
        horizonDays: Long = BOOSTER_HORIZON_DAYS,
    ): ProphylaxisSummary {
        val active = vaccinations.filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
        val alive = aliveAnimalIds.size
        val coverage = active
            .filter { !it.vaccinationDate.isBefore(from) && !it.vaccinationDate.isAfter(to) }
            .groupBy { it.vaccineId }
            .map { (vaccineId, list) ->
                val n = list.map { it.animalId }.distinct().size
                VaccineCoverage(vaccineId, n, alive, if (alive == 0) null else n * 100.0 / alive)
            }
            .sortedBy { it.vaccineId }
        val latestPerPair = active.groupBy { it.animalId to it.vaccineId }
            .mapValues { (_, list) -> list.sortedWith(compareBy({ it.vaccinationDate }, { it.id })).last() }
            .values
        val horizon = today.plusDays(horizonDays)
        return ProphylaxisSummary(
            coverage = coverage,
            overdue = latestPerPair
                .filter { v -> val due = v.nextDueDate; due != null && due.isBefore(today) }
                .sortedWith(compareBy({ it.nextDueDate }, { it.animalId })),
            upcoming = latestPerPair
                .filter { v ->
                    val due = v.nextDueDate
                    due != null && !due.isBefore(today) && !due.isAfter(horizon)
                }
                .sortedWith(compareBy({ it.nextDueDate }, { it.animalId })),
        )
    }

    /** Quarantaines actives dont la fin prévue est dépassée (revue de libération nécessaire). */
    fun quarantineAlerts(
        quarantines: List<Quarantine>,
        aliveAnimalIds: Set<String>,
        today: LocalDate,
    ): List<QuarantineAlert> =
        quarantines.filter { q ->
            val planned = q.plannedEndDate
            q.deletedAt == null && q.animalId in aliveAnimalIds &&
                q.status == QuarantineStatus.ACTIVE && q.actualEndDate == null &&
                planned != null && planned.isBefore(today)
        }.map { q ->
            val planned = q.plannedEndDate
            QuarantineAlert(q, if (planned == null) 0L else ChronoUnit.DAYS.between(planned, today))
        }.sortedByDescending { it.daysOverdue }

    /** Retraits agrégés par animal : date la plus tardive tous traitements confondus, viande/lait séparés. */
    fun withdrawalSafety(
        treatments: List<Treatment>,
        aliveAnimalIds: Set<String>,
        today: LocalDate,
    ): List<WithdrawalStatus> =
        treatments.filter { it.deletedAt == null && it.animalId in aliveAnimalIds }
            .groupBy { it.animalId }
            .mapNotNull { (animalId, list) ->
                val meat = list.mapNotNull { it.withdrawalMeatUntil }.maxOrNull()
                val milk = list.mapNotNull { it.withdrawalMilkUntil }.maxOrNull()
                val meatActive = meat != null && !meat.isBefore(today)
                val milkActive = milk != null && !milk.isBefore(today)
                if (!meatActive && !milkActive) return@mapNotNull null
                WithdrawalStatus(
                    animalId = animalId,
                    meatUntil = meat,
                    milkUntil = milk,
                    meatDaysLeft = meat?.let { ChronoUnit.DAYS.between(today, it) }?.takeIf { it >= 0 },
                    milkDaysLeft = milk?.let { ChronoUnit.DAYS.between(today, it) }?.takeIf { it >= 0 },
                )
            }
            .sortedWith(
                compareByDescending<WithdrawalStatus> {
                    listOfNotNull(it.meatUntil, it.milkUntil).maxOrNull() ?: LocalDate.MIN
                }.thenBy { it.animalId },
            )
}