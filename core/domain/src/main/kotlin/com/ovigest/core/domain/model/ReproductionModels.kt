package com.ovigest.core.domain.model

import java.time.Instant
import java.time.LocalDate

/** Campagne de lutte (lutte libre, contrôlée ou IA). */
data class MatingCampaign(
    val id: String,
    val name: String,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val method: MatingMethod = MatingMethod.FREE,
    val lotId: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Saillie ou insémination. [expectedKindlingDate] est CALCULÉE (date + gestation race). */
data class Mating(
    val id: String,
    val campaignId: String? = null,
    val eweId: String,
    val ramId: String? = null,
    val method: MatingMethod,
    val matingDate: LocalDate,
    val expectedKindlingDate: LocalDate? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Diagnostic de gestation (écho, palpation, dosage). */
data class PregnancyCheck(
    val id: String,
    val animalId: String,
    val matingId: String? = null,
    val checkDate: LocalDate,
    val result: PregnancyResult,
    val method: String? = null,
    val expectedKindlingDate: LocalDate? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Mise bas. Les compteurs sont MESURÉS à la saisie ; les agneaux vivants deviennent des animaux. */
data class Kindling(
    val id: String,
    val motherId: String,
    val fatherId: String? = null,
    val matingId: String? = null,
    val kindlingDate: LocalDate,
    val ease: KindlingEase = KindlingEase.NORMAL,
    val birthType: BirthType = BirthType.SINGLE,
    val bornAliveCount: Int = 0,
    val stillbornCount: Int = 0,
    val mummifiedCount: Int = 0,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Agneau né : relié à l'agnelage ; [animalId] renseigné si créé comme animal (né vivant). */
data class LambBirth(
    val id: String,
    val kindlingId: String,
    val animalId: String? = null,
    val sex: Sex = Sex.UNKNOWN,
    val outcome: LambOutcome = LambOutcome.LIVE,
    val birthWeightKg: Double? = null,
    val weightKind: WeightKind = WeightKind.MEASURED,
    val vitality: Vitality? = null,
    val colostrumReceived: Boolean? = null,
    val adoption: Boolean = false,
    val fosterMotherId: String? = null,
    val artificialRearing: Boolean = false,
    val weaningDate: LocalDate? = null,
    val weaningWeightKg: Double? = null,
    val deathDate: LocalDate? = null,
    val deathCause: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Observation de chaleurs (œstrus) chez une brebis. Donnée déclarée par l'éleveur. */
data class HeatObservation(
    val id: String,
    val eweId: String,
    val observedDate: LocalDate,
    val notes: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)