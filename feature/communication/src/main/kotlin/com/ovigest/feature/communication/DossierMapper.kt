package com.ovigest.feature.communication

import android.content.Context
import com.ovigest.core.designsystem.component.administrationRouteLabel
import com.ovigest.core.designsystem.component.categoryLabel
import com.ovigest.core.designsystem.component.healthRecordTypeLabel
import com.ovigest.core.designsystem.component.lifeStatusLabel
import com.ovigest.core.designsystem.component.sexLabel
import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.HealthRecord
import com.ovigest.core.domain.model.Treatment
import com.ovigest.core.domain.model.Vaccination
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * ADAPTATEUR — SEUL fichier qui lit les CHAMPS des modèles métier existants.
 * Champs RÉELS vérifiés dans core/domain/model (FlockModels.kt / HealthModels.kt) :
 *   Animal      : internalCode, earTag, sex, category, birthDate, lifeStatus, notes (PAS de champ « name »)
 *   HealthRecord: recordDate, type, diagnosis, notes, symptoms (PAS de champ « description »)
 *   Treatment   : startDate, medicationName, doseAmount, doseUnit, route, withdrawalMeatDays, withdrawalMilkDays
 *   Vaccination : vaccinationDate, vaccineId (le nom du vaccin est résolu via [vaccineNames]), nextDueDate
 * Les libellés d'enums réutilisent EnumLabels du design system (source unique fr/ar/en).
 */
object DossierMapper {

    fun map(
        context: Context,
        locale: Locale,
        animal: Animal,
        records: List<HealthRecord>,
        treatments: List<Treatment>,
        vaccinations: List<Vaccination>,
        photos: List<DossierPhoto>,
        vaccineNames: Map<String, String> = emptyMap(),
    ): DossierAnimal {
        val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        fun fmt(d: LocalDate?): String? = d?.format(dateFmt)

        return DossierAnimal(
            code = animal.internalCode,
            // Le modèle Animal ne porte pas de nom : l'identification se fait par code + boucle.
            name = null,
            earTag = animal.earTag,
            sexLabel = context.getString(sexLabel(animal.sex)),
            categoryLabel = context.getString(categoryLabel(animal.category)),
            lifeStatusLabel = context.getString(lifeStatusLabel(animal.lifeStatus)),
            birthDate = fmt(animal.birthDate),
            notes = animal.notes,
            treatments = treatments.sortedByDescending { it.startDate }.map { t ->
                DossierTreatment(
                    date = t.startDate.format(dateFmt),
                    product = t.medicationName,
                    dose = t.doseAmount?.let { amount ->
                        listOfNotNull(amount.toString(), t.doseUnit).joinToString(" ")
                    },
                    routeLabel = t.route?.let { context.getString(administrationRouteLabel(it)) },
                    waitMeatDays = t.withdrawalMeatDays,
                    waitMilkDays = t.withdrawalMilkDays,
                )
            },
            vaccinations = vaccinations.sortedByDescending { it.vaccinationDate }.map { v ->
                DossierVaccination(
                    date = v.vaccinationDate.format(dateFmt),
                    vaccine = vaccineNames[v.vaccineId] ?: v.vaccineId,
                    nextDue = fmt(v.nextDueDate),
                )
            },
            observations = records.sortedByDescending { it.recordDate }.map { r ->
                DossierObservation(
                    date = r.recordDate.format(dateFmt),
                    typeLabel = context.getString(healthRecordTypeLabel(r.type)),
                    text = observationText(r),
                )
            },
            photos = photos,
        )
    }

    /** Texte d'une observation : diagnostic + notes, repli sur les symptômes saisis. */
    private fun observationText(r: HealthRecord): String {
        val main = listOfNotNull(r.diagnosis?.takeIf { it.isNotBlank() }, r.notes?.takeIf { it.isNotBlank() })
            .joinToString(" — ")
        return main.ifBlank { r.symptoms.joinToString(", ") }
    }
}