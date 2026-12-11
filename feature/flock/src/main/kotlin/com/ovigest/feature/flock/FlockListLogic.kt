package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.zootech.AgeClass
import com.ovigest.core.zootech.FlockMetrics
import java.time.LocalDate

/** Tris de la liste du cheptel (appliqués côté vue, la requête SQL reste inchangée). */
enum class FlockSort { CODE, YOUNGEST, OLDEST, RECENT }

/**
 * LOT CHEPTEL+ — logique de présentation pure : filtre par classe d'âge (post-SQL,
 * aucun changement de AnimalFilter ni du DAO) + tri. Les naissances inconnues sont
 * toujours reléguées en fin de liste pour les tris par âge (jamais de devinette).
 */
object FlockListLogic {

    fun applyView(
        animals: List<Animal>,
        ageClass: AgeClass?,
        sort: FlockSort,
        today: LocalDate,
    ): List<Animal> {
        val filtered = if (ageClass == null) animals
        else animals.filter { FlockMetrics.ageClass(it.birthDate, today) == ageClass }
        return when (sort) {
            FlockSort.CODE -> filtered.sortedBy { it.internalCode }
            FlockSort.YOUNGEST -> filtered.sortedWith(
                compareByDescending<Animal> { it.birthDate ?: LocalDate.MIN }.thenBy { it.internalCode },
            )
            FlockSort.OLDEST -> filtered.sortedWith(
                compareBy<Animal> { it.birthDate ?: LocalDate.MAX }.thenBy { it.internalCode },
            )
            FlockSort.RECENT -> filtered.sortedWith(
                compareByDescending<Animal> { it.createdAt }.thenBy { it.internalCode },
            )
        }
    }
}