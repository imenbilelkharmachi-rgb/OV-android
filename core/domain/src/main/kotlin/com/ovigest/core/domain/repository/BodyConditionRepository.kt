package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.BodyConditionScore
import kotlinx.coroutines.flow.Flow

/**
 * LOT G4 — contrat des notes d'état corporel (NEC).
 * Implémentation Room dans core/database ; écritures transactionnelles journalisées dans le
 * changelog de synchronisation (même politique que GrowthRepository / AnimalExitRepository).
 *
 * Contrat SÉPARÉ de GrowthRepository (aucune signature existante modifiée) : le module
 * Croissance consomme les deux via Hilt, sans duplication fonctionnelle (les pesées restent
 * dans GrowthRepository, les NEC ici).
 */
interface BodyConditionRepository {

    /** Notes actives d'un animal, triées par date décroissante (historique de la fiche). */
    fun observeScores(animalId: String): Flow<List<BodyConditionScore>>

    /** Toutes les notes actives (synthèses troupeau / lot), triées par date décroissante. */
    fun observeAllScores(): Flow<List<BodyConditionScore>>

    /**
     * Ajout d'une note. Refus : animal introuvable/supprimé/non vivant, note non finie ou
     * hors [0, 5], date future. Crée l'entité + événement + changelog (atomique).
     */
    suspend fun addScore(score: BodyConditionScore): AppResult<BodyConditionScore>

    /** Upsert (édition) : createdAt préservé, changelog CREATE ou UPDATE, mêmes gardes. */
    suspend fun saveScore(score: BodyConditionScore): AppResult<BodyConditionScore>

    /** Suppression LOGIQUE (tombstone + changelog). */
    suspend fun deleteScore(id: String): AppResult<Unit>
}