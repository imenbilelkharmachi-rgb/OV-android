package com.ovigest.feature.flock

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.zootech.AgeClass
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FlockListLogicTest {

    private val today = LocalDate.of(2026, 6, 1)

    private fun animal(
        id: String,
        birth: LocalDate? = null,
        createdAt: Instant = Instant.EPOCH,
    ) = Animal(
        id = id, internalCode = id, birthDate = birth,
        createdAt = createdAt, updatedAt = createdAt,
    )

    @Test
    fun ageClassFilter_keepsMatchingClass_excludesUnknown() {
        val animals = listOf(
            animal("lamb", today.minusDays(30)),
            animal("adult", today.minusDays(1000)),
            animal("unknown", null),
        )
        val result = FlockListLogic.applyView(animals, AgeClass.SUCKLING, FlockSort.CODE, today)
        assertEquals(listOf("lamb"), result.map { it.id })
    }

    @Test
    fun noAgeFilter_keepsEverything() {
        val animals = listOf(animal("b"), animal("a"))
        val result = FlockListLogic.applyView(animals, null, FlockSort.CODE, today)
        assertEquals(listOf("a", "b"), result.map { it.id })
    }

    @Test
    fun youngest_unknownBirthLast_tieByCode() {
        val animals = listOf(
            animal("old", today.minusDays(900)),
            animal("z", today.minusDays(10)),
            animal("a", today.minusDays(10)),
            animal("unknown", null),
        )
        val result = FlockListLogic.applyView(animals, null, FlockSort.YOUNGEST, today)
        assertEquals(listOf("a", "z", "old", "unknown"), result.map { it.id })
    }

    @Test
    fun oldest_unknownBirthLast() {
        val animals = listOf(
            animal("young", today.minusDays(10)),
            animal("old", today.minusDays(900)),
            animal("unknown", null),
        )
        val result = FlockListLogic.applyView(animals, null, FlockSort.OLDEST, today)
        assertEquals(listOf("old", "young", "unknown"), result.map { it.id })
    }

    @Test
    fun recent_sortsByCreatedAtDesc() {
        val animals = listOf(
            animal("first", createdAt = Instant.ofEpochSecond(100)),
            animal("last", createdAt = Instant.ofEpochSecond(300)),
            animal("mid", createdAt = Instant.ofEpochSecond(200)),
        )
        val result = FlockListLogic.applyView(animals, null, FlockSort.RECENT, today)
        assertEquals(listOf("last", "mid", "first"), result.map { it.id })
    }

    @Test
    fun ageFilterAndSort_combine() {
        val animals = listOf(
            animal("lambOld", today.minusDays(80)),
            animal("lambYoung", today.minusDays(5)),
            animal("adult", today.minusDays(1000)),
        )
        val result = FlockListLogic.applyView(animals, AgeClass.SUCKLING, FlockSort.OLDEST, today)
        assertEquals(listOf("lambOld", "lambYoung"), result.map { it.id })
    }
}