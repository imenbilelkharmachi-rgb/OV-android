package com.ovigest.core.domain.repository

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.domain.model.AnimalExit
import com.ovigest.core.domain.model.ExitCause
import com.ovigest.core.domain.model.ExitKind
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * LOT SORTIES Cheptel — registre des sorties NON COMMERCIALES du cheptel.
 * Complète le trou fonctionnel vérifié : la bascule lifeStatus seule ne portait ni date
 * métier, ni cause, ni événement. Les ventes (SOLD) restent dans EconomicsRepository
 * (recordAnimalSale) : ce contrat ne les duplique pas.
 *
 * Toutes les écritures sont transactionnelles et journalisées (SyncWriter) :
 * statut de l'animal + sortie + événement + changelog par entité, une version par entité.
 */
interface AnimalExitRepository {

    /** Toutes les sorties actives, triées par date décroissante (registre du module). */
    fun observeExits(): Flow<List<AnimalExit>>

    /** Sorties actives d'un animal (historique de la fiche). */
    fun observeExitsForAnimal(animalId: String): Flow<List<AnimalExit>>

    /**
     * Enregistre une sortie et bascule l'animal vers le statut correspondant
     * (DEATH → DEAD, CULLING → CULLED, LOSS → LOST), atomiquement.
     * Refus : animal introuvable/supprimé/non vivant, date future ou antérieure à la
     * naissance connue, sortie active déjà présente (une seule par animal).
     */
    suspend fun recordExit(
        animalId: String,
        kind: ExitKind,
        exitDate: LocalDate,
        cause: ExitCause? = null,
        notes: String? = null,
    ): AppResult<AnimalExit>

    /** Annule une sortie précise : tombstone + retour ALIVE si le statut correspond encore. */
    suspend fun undoExit(exitId: String): AppResult<Unit>

    /** Annule la sortie ACTIVE d'un animal (idempotent : aucune sortie active → succès). */
    suspend fun undoActiveExit(animalId: String): AppResult<Unit>
}