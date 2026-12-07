package com.ovigest.feature.lambing

import com.ovigest.core.domain.model.Animal
import com.ovigest.core.domain.model.LambBirth
import com.ovigest.core.domain.model.LambOutcome
import com.ovigest.core.domain.model.LifeStatus
import com.ovigest.core.domain.model.Vitality
import com.ovigest.core.domain.repository.LambDraft
import java.time.LocalDate

/**
 * Bilan néonatal — calculé sur les agneaux NÉS VIVANTS non supprimés.
 * Un colostrum non renseigné n'entre PAS dans le dénominateur (inconnu ≠ non reçu).
 */
data class NeonatalSummary(
    val liveCount: Int = 0,
    val vigorous: Int = 0,
    val weak: Int = 0,
    val critical: Int = 0,
    val vitalityKnown: Int = 0,
    val colostrumYes: Int = 0,
    val colostrumKnown: Int = 0,
    val adoptions: Int = 0,
    val artificialRearing: Int = 0,
)

/**
 * Règles pures de néonatalogie et de cycle de vie de l'agneau.
 * - Un mort-né / momifié ne porte AUCUN soin néonatal (normalisation à la saisie et à l'édition).
 * - Une adoption exige une mère adoptive identifiée et DISTINCTE de la mère biologique.
 * - Un décès ou un sevrage ne peut pas précéder la mise bas.
 */
internal object LambingCareLogic {

    /** Mères adoptives candidates : femelles vivantes non supprimées, jamais la mère biologique. */
    fun fosterCandidates(mothers: List<Animal>, motherId: String?): List<Animal> =
        mothers.filter { it.deletedAt == null && it.lifeStatus == LifeStatus.ALIVE && it.id != motherId }

    /** Erreur d'adoption (clé de traduction du module), null si valide ou sans objet. */
    fun fosterError(
        outcome: LambOutcome,
        adoption: Boolean,
        fosterMotherId: String?,
        motherId: String?,
    ): String? = when {
        outcome != LambOutcome.LIVE || !adoption -> null
        fosterMotherId == null -> "lambing_error_foster_required"
        fosterMotherId == motherId -> "lambing_error_foster_invalid"
        else -> null
    }

    fun fosterError(ui: LambDraftUi, motherId: String?): String? =
        fosterError(ui.outcome, ui.adoption, ui.fosterMotherId, motherId)

    /** Saisie UI → domaine : les soins néonatals sont écartés pour les agneaux non vivants. */
    fun toDraft(ui: LambDraftUi, birthWeightKg: Double?): LambDraft {
        val live = ui.outcome == LambOutcome.LIVE
        return LambDraft(
            sex = ui.sex,
            outcome = ui.outcome,
            birthWeightKg = birthWeightKg,
            vitality = if (live) ui.vitality else null,
            colostrumReceived = if (live) ui.colostrumReceived else null,
            adoption = live && ui.adoption,
            fosterMotherId = if (live && ui.adoption) ui.fosterMotherId else null,
            artificialRearing = live && ui.artificialRearing,
            notes = ui.notes.trim().ifBlank { null },
        )
    }

    /**
     * LOT 3 — édition post-naissance des soins. Seuls les champs néonatals changent :
     * poids, issue, sevrage, décès et horodatages restent intacts (le repository préserve createdAt).
     */
    fun applyCare(
        lamb: LambBirth,
        vitality: Vitality?,
        colostrumReceived: Boolean?,
        adoption: Boolean,
        fosterMotherId: String?,
        artificialRearing: Boolean,
        notes: String,
    ): LambBirth {
        val live = lamb.outcome == LambOutcome.LIVE
        return lamb.copy(
            vitality = if (live) vitality else null,
            colostrumReceived = if (live) colostrumReceived else null,
            adoption = live && adoption,
            fosterMotherId = if (live && adoption) fosterMotherId else null,
            artificialRearing = live && artificialRearing,
            notes = notes.trim().ifBlank { null },
        )
    }

    fun isDeathBeforeBirth(kindlingDate: LocalDate, deathDate: LocalDate): Boolean =
        deathDate.isBefore(kindlingDate)

    fun isWeaningBeforeBirth(kindlingDate: LocalDate, weaningDate: LocalDate): Boolean =
        weaningDate.isBefore(kindlingDate)

    /** Agneaux éligibles au sevrage de portée : vivants, non décédés, non encore sevrés. */
    fun weanableLambs(lambs: List<LambBirth>): List<LambBirth> =
        lambs.filter {
            it.deletedAt == null &&
                it.outcome == LambOutcome.LIVE &&
                it.deathDate == null &&
                it.weaningDate == null
        }

    fun summarize(lambs: List<LambBirth>): NeonatalSummary {
        val live = lambs.filter { it.deletedAt == null && it.outcome == LambOutcome.LIVE }
        return NeonatalSummary(
            liveCount = live.size,
            vigorous = live.count { it.vitality == Vitality.VIGOROUS },
            weak = live.count { it.vitality == Vitality.WEAK },
            critical = live.count { it.vitality == Vitality.CRITICAL },
            vitalityKnown = live.count { it.vitality != null },
            colostrumYes = live.count { it.colostrumReceived == true },
            colostrumKnown = live.count { it.colostrumReceived != null },
            adoptions = live.count { it.adoption },
            artificialRearing = live.count { it.artificialRearing },
        )
    }
}