package com.ovigest.feature.taskassistant

import com.ovigest.core.domain.model.TaskRecurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invariants du catalogue : clés stables, étapes uniques, couverture de TOUTES les fréquences. */
class TaskCatalogTest {

    @Test fun keys_areUniqueAndNamespaced() {
        val keys = TaskCatalog.entries.map { it.key }
        assertEquals(keys.size, keys.distinct().size)
        val pattern = Regex("^[a-z]+_[a-z0-9_]+$")
        keys.forEach { assertTrue("Clé non namespacée : $it", pattern.matches(it)) }
    }

    @Test fun stepIds_areUnique_perEntry_andNamespacedByKey() {
        TaskCatalog.entries.forEach { entry ->
            val ids = entry.steps.map { it.id }
            assertEquals(ids.size, ids.distinct().size)
            ids.forEach { assertTrue(it.startsWith(entry.key + ".s")) }
            assertTrue(entry.steps.isNotEmpty())
        }
    }

    @Test fun allFrequencies_areCovered() {
        val covered = TaskCatalog.entries.map { entry ->
            when (val rec = entry.recurrence) {
                is TaskRecurrence.Once -> "once"
                TaskRecurrence.Daily -> "daily"
                is TaskRecurrence.Weekly -> "weekly"
                is TaskRecurrence.Monthly -> "monthly"
                is TaskRecurrence.EveryNMonths -> if (rec.months == 3) "quarterly" else "semiannual"
                is TaskRecurrence.Yearly -> "yearly"
                is TaskRecurrence.Seasonal -> "seasonal"
            }
        }.toSet()
        assertEquals(8, covered.size)
    }

    @Test fun byKey_resolvesEveryEntry_andRejectsUnknown() {
        TaskCatalog.entries.forEach { assertEquals(it, TaskCatalog.byKey(it.key)) }
        assertEquals(null, TaskCatalog.byKey(null))
        assertEquals(null, TaskCatalog.byKey("unknown_key"))
    }

    @Test fun durations_andGrace_areSane() {
        TaskCatalog.entries.forEach {
            assertTrue(it.estimatedMinutes > 0)
            assertTrue(it.graceDays >= 0)
        }
    }
}