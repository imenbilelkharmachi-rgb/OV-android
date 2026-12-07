package com.ovigest.core.zootech

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.AnimalCategory
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Sex
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Classes d'âge ovines — bornes en JOURS, [maxDaysExclusive] EXCLU.
 * Date de naissance absente ou future → aucune classe (null) : « âge inconnu ».
 */
enum class AgeClass(val minDays: Int, val maxDaysExclusive: Int) {
    SUCKLING(0, 91),
    WEANED(91, 181),
    HOGGET(181, 366),
    YEARLING(366, 731),
    ADULT(731, 2191),
    AGED(2191, Int.MAX_VALUE),
}

data class BreedGroup(
    val breedId: String?,
    val total: Int,
    val alive: Int,
    val females: Int,
    val males: Int,
    val meanAgeDays: Double?,
    val ageSampleSize: Int,
    val sharePercent: Double?,
)

data class FlockStructure(
    val total: Int,
    val alive: Int,
    val bySex: Map<Sex, Int>,
    val byCategory: Map<AnimalCategory, Int>,
    val byStatus: Map<LifeStatus, Int>,
    val byAgeClass: Map<AgeClass, Int>,
    val unknownAgeCount: Int,
    val byBreed: List<BreedGroup>,
    val meanAgeDays: Double?,
    val ageSampleSize: Int,
    val breedingEwes: Int,
    val rams: Int,
)

/** LOT 1 — structure du cheptel. Fonctions pures, mêmes garde-fous que les autres moteurs. */
object FlockMetrics {

    private const val DAYS_PER_YEAR = 365.25

    fun ageDays(birthDate: LocalDate, today: LocalDate): ZootechResult<Int> {
        val days = ChronoUnit.DAYS.between(birthDate, today)
        if (days < 0) return undefined(UndefinedReason.NEGATIVE_TIME_INTERVAL)
        return ZootechResult.Calculated(days.toInt(), Units.DAYS)
    }

    fun ageClass(birthDate: LocalDate?, today: LocalDate): AgeClass? {
        if (birthDate == null) return null
        val days = ageDays(birthDate, today).valueOrNull() ?: return null
        return AgeClass.entries.firstOrNull { days >= it.minDays && days < it.maxDaysExclusive }
    }

    fun sharePercent(part: Int, total: Int): ZootechResult<Double> {
        if (part < 0 || total < 0 || part > total) return invalidInput()
        if (total == 0) return zeroDenominator()
        return ZootechResult.Calculated(part.toDouble() / total * 100.0, Units.PERCENT)
    }

    fun meanAgeDays(birthDates: List<LocalDate?>, today: LocalDate): ZootechResult<Double> {
        val valid = birthDates.mapNotNull { it?.let { b -> ageDays(b, today).valueOrNull() } }
        if (valid.isEmpty()) return insufficientData()
        return ZootechResult.Calculated(valid.average(), Units.DAYS)
    }

    fun daysToYears(days: Double): Double = days / DAYS_PER_YEAR

    /** Synthèse complète ; les supprimés logiques sont exclus par défense. */
    fun summarize(animals: List<Animal>, today: LocalDate): FlockStructure {
        val rows = animals.filter { it.deletedAt == null }
        val total = rows.size
        val classes = rows.map { ageClass(it.birthDate, today) }
        val byBreed = rows.groupBy { it.breedId }.map { (id, group) ->
            BreedGroup(
                breedId = id,
                total = group.size,
                alive = group.count { it.lifeStatus == LifeStatus.ALIVE },
                females = group.count { it.sex == Sex.FEMALE },
                males = group.count { it.sex == Sex.MALE },
                meanAgeDays = meanAgeDays(group.map { it.birthDate }, today).valueOrNull(),
                ageSampleSize = group.count { ageClass(it.birthDate, today) != null },
                sharePercent = sharePercent(group.size, total).valueOrNull(),
            )
        }.sortedWith(compareBy<BreedGroup> { it.breedId == null }.thenByDescending { it.total })

        return FlockStructure(
            total = total,
            alive = rows.count { it.lifeStatus == LifeStatus.ALIVE },
            bySex = rows.groupingBy { it.sex }.eachCount(),
            byCategory = rows.groupingBy { it.category }.eachCount(),
            byStatus = rows.groupingBy { it.lifeStatus }.eachCount(),
            byAgeClass = classes.filterNotNull().groupingBy { it }.eachCount(),
            unknownAgeCount = classes.count { it == null },
            byBreed = byBreed,
            meanAgeDays = meanAgeDays(rows.map { it.birthDate }, today).valueOrNull(),
            ageSampleSize = rows.count { ageClass(it.birthDate, today) != null },
            breedingEwes = rows.count {
                it.category == AnimalCategory.BREEDING_EWE && it.lifeStatus == LifeStatus.ALIVE
            },
            rams = rows.count { it.category == AnimalCategory.RAM && it.lifeStatus == LifeStatus.ALIVE },
        )
    }
}