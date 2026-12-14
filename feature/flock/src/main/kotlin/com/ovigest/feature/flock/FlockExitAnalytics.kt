package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalExit
import com.ovigest.core.domain.model.ExitCause
import com.ovigest.core.domain.model.ExitKind
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Lot
import com.ovigest.core.zootech.AgeClass
import com.ovigest.core.zootech.FlockMetrics
import com.ovigest.core.zootech.MortalityMetrics
import com.ovigest.core.zootech.valueOrNull
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * LOT SORTIES Cheptel — moteur analytique PUR du registre des sorties (même pattern que
 * FlockAnalytics / HealthAnalytics). Active les moteurs zootechniques jusque-là sans
 * appelant UI : MortalityMetrics.overallMortalityPercent + averagePopulation.
 *
 * Garanties alignées sur core/zootech :
 *  - entités supprimées (deletedAt != null) exclues (sorties ET animaux) ;
 *  - dénominateur nul -> pourcentage null (rendu « — »), jamais un zéro inventé ;
 *  - bornes de dates incluses ; calculs en LocalDate (aucun fuseau) ;
 *  - aucune logique dupliquée : classes d'âge -> FlockMetrics, mortalité -> MortalityMetrics,
 *    ventes -> economics (recordAnimalSale), mortalité néonatale -> lambing.
 *
 * LIMITES ASSUMÉES (documentées, jamais masquées) :
 *  - l'effectif de début de période est ESTIMÉ = vivants actuels + sorties non commerciales
 *    de la période (faute de comptages journaliers) ; les naissances et les ventes
 *    commerciales survenues en période ne sont pas retraitées ici (mortalité légèrement
 *    sous-estimée si des naissances ont eu lieu) ;
 *  - l'attribution par lot utilise le lot ACTUEL de l'animal (le lot au moment de la sortie
 *    n'est pas persisté) ; un animal transféré après sa sortie est compté sur son lot courant.
 */
object FlockExitAnalytics {

    /** Correspondance imposée sortie -> statut de vie (partagée avec le repository). */
    fun lifeStatusOf(kind: ExitKind): LifeStatus = when (kind) {
        ExitKind.DEATH -> LifeStatus.DEAD
        ExitKind.CULLING -> LifeStatus.CULLED
        ExitKind.LOSS -> LifeStatus.LOST
    }

    /** Statut de vie -> nature de sortie non commerciale ; null pour ALIVE / SOLD. */
    fun kindOf(status: LifeStatus): ExitKind? = when (status) {
        LifeStatus.DEAD -> ExitKind.DEATH
        LifeStatus.CULLED -> ExitKind.CULLING
        LifeStatus.LOST -> ExitKind.LOSS
        else -> null
    }

    data class CauseCount(val cause: ExitCause?, val count: Int)

    data class LotExitCount(val lotId: String?, val lotName: String?, val count: Int)

    data class MonthlyExitCount(
        val month: YearMonth,
        val deaths: Int,
        val cullings: Int,
        val losses: Int,
    ) {
        val total: Int get() = deaths + cullings + losses
    }

    /** Ligne du registre : sortie jointe au code animal et au lot courant (tombstone animal toléré). */
    data class ExitRow(
        val exit: AnimalExit,
        val animalCode: String,
        val lotName: String?,
        val ageClassAtExit: AgeClass?,
        val ageAtExitDays: Long?,
    )

    data class ExitSummary(
        val total: Int,
        val deaths: Int,
        val cullings: Int,
        val losses: Int,
        val averagePopulation: Double?,
        val mortalityPercent: Double?,
        val cullingPercent: Double?,
        val byCause: List<CauseCount>,
        val byAgeClass: Map<AgeClass, Int>,
        val unknownAgeCount: Int,
        val meanAgeAtExitDays: Double?,
        val byLot: List<LotExitCount>,
        val monthly: List<MonthlyExitCount>,
    )

    /**
     * Sorties actives dont la date est dans [from, to] (inclus).
     * CORRECTIF : [animalsById] ne contient que les animaux vivants non supprimés ;
     * on exige la PRÉSENCE de l'animal (containsKey) — une sortie rattachée à un animal
     * supprimé logiquement ou absent est exclue (l'ancien test `?.deletedAt == null`
     * laissait passer les animaux absents de la carte).
     */
    private fun activeIn(
        exits: List<AnimalExit>,
        animalsById: Map<String, Animal>,
        from: LocalDate,
        to: LocalDate,
    ): List<AnimalExit> = exits.filter { exit ->
        exit.deletedAt == null &&
            !exit.exitDate.isBefore(from) && !exit.exitDate.isAfter(to) &&
            animalsById.containsKey(exit.animalId)
    }

    /**
     * Registre affiché : toutes les sorties actives (toutes dates), triées date décroissante
     * puis id. Le code animal est conservé même si l'animal est supprimé logiquement
     * (lignée / historique jamais cassés) ; un animal totalement absent retombe sur l'id.
     */
    fun registry(
        exits: List<AnimalExit>,
        animals: List<Animal>,
        lots: List<Lot>,
    ): List<ExitRow> {
        val animalsById = animals.associateBy { it.id }
        val lotsById = lots.filter { it.deletedAt == null }.associateBy { it.id }
        return exits.asSequence()
            .filter { it.deletedAt == null }
            .sortedWith(compareByDescending<AnimalExit> { it.exitDate }.thenBy { it.id })
            .map { exit ->
                val animal = animalsById[exit.animalId]
                val birth = animal?.birthDate
                val ageDays = birth?.let {
                    ChronoUnit.DAYS.between(it, exit.exitDate).takeIf { d -> d >= 0 }
                }
                ExitRow(
                    exit = exit,
                    animalCode = animal?.internalCode ?: exit.animalId,
                    lotName = animal?.lotId?.let { lotsById[it]?.name },
                    ageClassAtExit = FlockMetrics.ageClass(birth, exit.exitDate),
                    ageAtExitDays = ageDays,
                )
            }
            .toList()
    }

    /**
     * Synthèse de la période. [today] sert au calcul de l'effectif vivant courant.
     * Tous les pourcentages sont null si non calculables (effectif moyen nul / absence de données).
     */
    fun summarize(
        exits: List<AnimalExit>,
        animals: List<Animal>,
        lots: List<Lot>,
        from: LocalDate,
        to: LocalDate,
        today: LocalDate,
    ): ExitSummary {
        val liveAnimals = animals.filter { it.deletedAt == null }
        val animalsById = liveAnimals.associateBy { it.id }
        val lotsById = lots.filter { it.deletedAt == null }.associateBy { it.id }
        val inPeriod = activeIn(exits, animalsById, from, to)

        val deaths = inPeriod.count { it.kind == ExitKind.DEATH }
        val cullings = inPeriod.count { it.kind == ExitKind.CULLING }
        val losses = inPeriod.count { it.kind == ExitKind.LOSS }
        val total = inPeriod.size

        // Effectif moyen ESTIMÉ (cf. limite documentée) : vivants actuels + sorties de la période.
        val aliveNow = liveAnimals.count { it.lifeStatus == LifeStatus.ALIVE }
        val beginEstimate = aliveNow + total
        val averagePopulation = MortalityMetrics.averagePopulation(beginEstimate, aliveNow).valueOrNull()
        val mortalityPercent = averagePopulation?.let {
            MortalityMetrics.overallMortalityPercent(deaths, it).valueOrNull()
        }
        val cullingPercent = averagePopulation?.takeIf { it > 0.0 }?.let { cullings * 100.0 / it }

        val byCause = inPeriod.groupBy { it.cause }
            .map { (cause, list) -> CauseCount(cause, list.size) }
            .sortedWith(compareByDescending<CauseCount> { it.count }.thenBy { it.cause?.name ?: "" })

        val classes = inPeriod.map { exit ->
            FlockMetrics.ageClass(animalsById[exit.animalId]?.birthDate, exit.exitDate)
        }
        val byAgeClass = classes.filterNotNull().groupingBy { it }.eachCount()
        val unknownAgeCount = classes.count { it == null }

        val agesAtExit = inPeriod.mapNotNull { exit ->
            val birth = animalsById[exit.animalId]?.birthDate ?: return@mapNotNull null
            ChronoUnit.DAYS.between(birth, exit.exitDate).takeIf { it >= 0 }?.toDouble()
        }
        val meanAgeAtExitDays = agesAtExit.takeIf { it.isNotEmpty() }?.average()

        val byLot = inPeriod.groupBy { animalsById[it.animalId]?.lotId }
            .map { (lotId, list) -> LotExitCount(lotId, lotId?.let { lotsById[it]?.name }, list.size) }
            .sortedWith(compareByDescending<LotExitCount> { it.count }.thenBy { it.lotName ?: "" })

        val monthly = inPeriod.groupBy { YearMonth.from(it.exitDate) }
            .map { (month, list) ->
                MonthlyExitCount(
                    month = month,
                    deaths = list.count { it.kind == ExitKind.DEATH },
                    cullings = list.count { it.kind == ExitKind.CULLING },
                    losses = list.count { it.kind == ExitKind.LOSS },
                )
            }
            .sortedBy { it.month }

        return ExitSummary(
            total = total,
            deaths = deaths,
            cullings = cullings,
            losses = losses,
            averagePopulation = averagePopulation,
            mortalityPercent = mortalityPercent,
            cullingPercent = cullingPercent,
            byCause = byCause,
            byAgeClass = byAgeClass,
            unknownAgeCount = unknownAgeCount,
            meanAgeAtExitDays = meanAgeAtExitDays,
            byLot = byLot,
            monthly = monthly,
        )
    }
}