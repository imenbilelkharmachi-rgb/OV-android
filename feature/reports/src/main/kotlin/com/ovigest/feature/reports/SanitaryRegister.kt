package com.ovigest.feature.reports

import com.ovigest.core.domain.model.AdministrationRoute
import com.ovigest.core.domain.model.CoprologyTest
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.HealthRecordType
import com.ovigest.core.domain.model.Quarantine
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import java.time.LocalDate

/** Nature d'un acte du registre (ordre = ordre d'affichage à date égale). */
enum class RegisterKind { TREATMENT, RECORD, VACCINATION, COPROLOGY, QUARANTINE }

/**
 * Ligne NEUTRE du registre d'élevage (pur JVM). Les libellés localisés (type d'observation,
 * voie d'administration, nom du vaccin, code animal) sont résolus par le ViewModel.
 * [label] : nom du médicament (TREATMENT) ; [vaccineId]/[recordType] : références à résoudre.
 */
data class RegisterRow(
    val date: LocalDate,
    val kind: RegisterKind,
    val animalId: String,
    val label: String = "",
    val vaccineId: String? = null,
    val recordType: HealthRecordType? = null,
    val route: AdministrationRoute? = null,
    val detail: String = "",
    val durationDays: Int? = null,
    val batch: String? = null,
    val actor: String? = null,
    val withdrawalEnd: LocalDate? = null,
)

/**
 * Fusion chronologique COMPLÈTE des actes sanitaires sur la période — sans troncature.
 * Les supprimés logiques sont exclus (tombstones = sync, jamais les registres).
 * Fin d'attente d'un traitement = max(viande, lait) — date de lever la plus tardive.
 */
object SanitaryRegister {

    fun build(
        treatments: List<Treatment>,
        records: List<HealthRecord>,
        vaccinations: List<Vaccination>,
        coprology: List<CoprologyTest>,
        quarantines: List<Quarantine>,
        from: LocalDate,
        to: LocalDate,
    ): List<RegisterRow> {
        val rows = mutableListOf<RegisterRow>()
        treatments.forEach { t ->
            if (t.deletedAt != null || t.startDate !in from..to) return@forEach
            rows += RegisterRow(
                date = t.startDate, kind = RegisterKind.TREATMENT, animalId = t.animalId,
                label = t.medicationName, route = t.route,
                detail = t.doseAmount?.let { "$it ${t.doseUnit.orEmpty()}".trim() }.orEmpty(),
                durationDays = t.durationDays, actor = t.prescribedBy,
                withdrawalEnd = listOfNotNull(t.withdrawalMeatUntil, t.withdrawalMilkUntil).maxOrNull(),
            )
        }
        records.forEach { r ->
            if (r.deletedAt != null || r.recordDate !in from..to) return@forEach
            rows += RegisterRow(
                date = r.recordDate, kind = RegisterKind.RECORD, animalId = r.animalId,
                recordType = r.type,
                detail = r.diagnosis ?: r.symptoms.joinToString(", "),
                actor = r.veterinarian,
            )
        }
        vaccinations.forEach { v ->
            if (v.deletedAt != null || v.vaccinationDate !in from..to) return@forEach
            rows += RegisterRow(
                date = v.vaccinationDate, kind = RegisterKind.VACCINATION, animalId = v.animalId,
                vaccineId = v.vaccineId, batch = v.batchNumber, actor = v.administeredBy,
            )
        }
        coprology.forEach { c ->
            if (c.deletedAt != null || c.testDate !in from..to) return@forEach
            rows += RegisterRow(
                date = c.testDate, kind = RegisterKind.COPROLOGY, animalId = c.animalId,
                detail = listOfNotNull(
                    c.epg?.let { "OPG $it" },
                    c.famachaScore?.let { "FAMACHA $it" },
                    c.method,
                ).joinToString(" · "),
            )
        }
        quarantines.forEach { q ->
            if (q.deletedAt != null || q.startDate !in from..to) return@forEach
            rows += RegisterRow(
                date = q.startDate, kind = RegisterKind.QUARANTINE, animalId = q.animalId,
                detail = q.reason.orEmpty(),
            )
        }
        return rows.sortedWith(compareBy({ it.date }, { it.kind.ordinal }, { it.animalId }))
    }
}