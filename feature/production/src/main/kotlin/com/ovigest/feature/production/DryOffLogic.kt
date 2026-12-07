package com.ovigest.feature.production

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.PhysiologicalStatus
import com.ovigest.core.domain.model.PregnancyCheck
import com.ovigest.core.domain.model.PregnancyResult
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * LOT FINAL — candidate au tarissement.
 * [dryOffDate] = date prévisionnelle de mise bas − 30 jours (conseil sourcé production.dry_off).
 * [overdue] = la date de tarissement est déjà passée alors que la brebis est encore en lactation.
 */
data class DryOffCandidate(
    val animalId: String,
    val expectedKindlingDate: LocalDate,
    val dryOffDate: LocalDate,
    val daysUntilDryOff: Long,
    val overdue: Boolean,
)

/**
 * Tarissement — règles PURES (testées JVM).
 *
 * Une brebis n'est proposée que si TOUT est vérifié sur des données réelles :
 * - vivante, femelle, statut LACTATING (une brebis déjà tarie ou gestante non trayée
 *   n'a pas de tarissement à planifier) ;
 * - un diagnostic de gestation POSITIF non supprimé, avec date prévisionnelle renseignée
 *   et postérieure à aujourd'hui (aucune date de mise bas supposée).
 *
 * La date de tarissement est CALCULÉE, jamais imposée : l'éleveur décide et l'app trace.
 * Fenêtre d'affichage : tarissement à échéance dans les 45 jours (ou déjà en retard).
 */
internal object DryOffLogic {

    const val DRY_OFF_DAYS_BEFORE_KINDLING = 30L
    const val HORIZON_DAYS = 45L

    private fun isPositive(result: PregnancyResult): Boolean =
        result == PregnancyResult.SINGLE ||
            result == PregnancyResult.DOUBLE ||
            result == PregnancyResult.MULTIPLE

    fun candidates(
        animals: List<Animal>,
        upcoming: List<PregnancyCheck>,
        today: LocalDate,
    ): List<DryOffCandidate> {
        val lactating = animals.filter {
            it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE &&
                it.sex == Sex.FEMALE && it.physiologicalStatus == PhysiologicalStatus.LACTATING
        }.associateBy { it.id }
        if (lactating.isEmpty()) return emptyList()

        // Une brebis peut avoir plusieurs diagnostics : on retient la mise bas la PLUS PROCHE.
        val nextKindling = upcoming
            .filter { check ->
                check.deletedAt == null && isPositive(check.result) &&
                    check.animalId in lactating &&
                    check.expectedKindlingDate != null && check.expectedKindlingDate!!.isAfter(today)
            }
            .groupBy { it.animalId }
            .mapValues { (_, list) -> list.minOf { it.expectedKindlingDate!! } }

        val limit = today.plusDays(HORIZON_DAYS)
        return nextKindling.mapNotNull { (animalId, expected) ->
            val dryOff = expected.minusDays(DRY_OFF_DAYS_BEFORE_KINDLING)
            if (dryOff.isAfter(limit)) return@mapNotNull null
            DryOffCandidate(
                animalId = animalId,
                expectedKindlingDate = expected,
                dryOffDate = dryOff,
                daysUntilDryOff = ChronoUnit.DAYS.between(today, dryOff),
                overdue = dryOff.isBefore(today),
            )
        }.sortedBy { it.dryOffDate }
    }
}