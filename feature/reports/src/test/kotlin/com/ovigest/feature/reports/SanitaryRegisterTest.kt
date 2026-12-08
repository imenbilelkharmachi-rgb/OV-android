package com.ovigest.feature.reports

import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.QuarantineStatus
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SanitaryRegisterTest {

    private val e = Instant.EPOCH
    private val from = LocalDate.of(2026, 11, 1)
    private val to = LocalDate.of(2026, 11, 30)

    private fun treatment(
        id: String, date: LocalDate,
        meat: LocalDate? = null, milk: LocalDate? = null, deleted: Boolean = false,
    ) = Treatment(
        id, "a1", null, null, "Antibio", 5.0, "ml", AdministrationRoute.INTRAMUSCULAR,
        date, 3, 7, 3, meat, milk, "Vét", null, null, e, e, if (deleted) e else null,
    )

    @Test fun merge_isChronological_andComplete() {
        val rows = SanitaryRegister.build(
            treatments = listOf(treatment("t", LocalDate.of(2026, 11, 10))),
            records = listOf(HealthRecord("r", "a2", LocalDate.of(2026, 11, 5), HealthRecordType.OBSERVATION, listOf("toux"), null, "Vét", null, e, e, null)),
            vaccinations = listOf(Vaccination("v", "a1", "vac1", LocalDate.of(2026, 11, 20), "L42", null, "Éleveur", null, e, e, null)),
            coprology = listOf(CoprologyTest("c", "a3", LocalDate.of(2026, 11, 15), 350, "McMaster", 3, null, e, e, null)),
            quarantines = listOf(Quarantine("q", "a4", null, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 23), null, QuarantineStatus.ACTIVE, "Achat", null, e, e, null)),
            from = from, to = to,
        )
        assertEquals(listOf("q", "r", "t", "c", "v"), rows.map { it.label.takeIf { l -> l.isNotEmpty() } ?: idOf(rows, it) })
        assertEquals(5, rows.size)
        assertEquals(rows.map { it.date }, rows.map { it.date }.sorted())
    }

    private fun idOf(rows: List<RegisterRow>, row: RegisterRow): String = when (row.kind) {
        RegisterKind.TREATMENT -> "t"
        RegisterKind.RECORD -> "r"
        RegisterKind.VACCINATION -> "v"
        RegisterKind.COPROLOGY -> "c"
        RegisterKind.QUARANTINE -> "q"
    }

    @Test fun periodFilter_andSoftDelete_excluded() {
        val rows = SanitaryRegister.build(
            treatments = listOf(
                treatment("in", LocalDate.of(2026, 11, 10)),
                treatment("out", LocalDate.of(2026, 10, 10)),
                treatment("del", LocalDate.of(2026, 11, 12), deleted = true),
            ),
            records = emptyList(), vaccinations = emptyList(), coprology = emptyList(), quarantines = emptyList(),
            from = from, to = to,
        )
        assertEquals(1, rows.size)
        assertEquals("Antibio", rows.first().label)
    }

    @Test fun withdrawalEnd_isMaxOfMeatAndMilk() {
        val rows = SanitaryRegister.build(
            treatments = listOf(
                treatment("t", LocalDate.of(2026, 11, 10), meat = LocalDate.of(2026, 11, 20), milk = LocalDate.of(2026, 11, 16)),
            ),
            records = emptyList(), vaccinations = emptyList(), coprology = emptyList(), quarantines = emptyList(),
            from = from, to = to,
        )
        assertEquals(LocalDate.of(2026, 11, 20), rows.first().withdrawalEnd)
        assertEquals("5.0 ml", rows.first().detail)
        assertEquals(3, rows.first().durationDays)
        assertEquals("Vét", rows.first().actor)
    }

    @Test fun vaccination_batchAndActor_preserved() {
        val rows = SanitaryRegister.build(
            treatments = emptyList(), records = emptyList(),
            vaccinations = listOf(Vaccination("v", "a1", "vac1", LocalDate.of(2026, 11, 20), "L42", null, "Éleveur", null, e, e, null)),
            coprology = emptyList(), quarantines = emptyList(), from = from, to = to,
        )
        assertEquals("vac1", rows.first().vaccineId)
        assertEquals("L42", rows.first().batch)
        assertEquals("Éleveur", rows.first().actor)
        assertTrue(rows.first().withdrawalEnd == null)
    }
}