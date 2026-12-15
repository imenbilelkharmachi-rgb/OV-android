package com.ovigest.core.database.di

import com.ovigest.core.database.repository.*
import com.ovigest.core.domain.repository.*
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Liaisons repository → implémentation Room (scope Singleton).
 *
 * CORRECTIF KSP/DAGGER — « No enclosing TypeElement for: bindTaskAssistantRepository » :
 * les deux liaisons du LOT ASSISTANT avaient été insérées AU NIVEAU FICHIER (entre les
 * imports et la classe), sous la forme `@Binds @Singleton fun …` sans corps ni `abstract`.
 * Dagger exige que TOUTE méthode @Binds soit membre d'un type annoté @Module :
 * SuperficialValidator.throwIfNearestEnclosingTypeNotValid →
 * XElements.closestEnclosingTypeElement lève IllegalStateException quand la fonction
 * n'a pas de TypeElement englobant (fonction top-level = parent KSFile, pas une classe).
 *
 * Règle structurelle : aucune fonction @Binds/@Provides en dehors d'un @Module ;
 * dans un module abstrait, elles sont `abstract`, jamais top-level, jamais `open`.
 *
 * CORRECTIF Dagger/MissingBinding — les liaisons `breed` et `attachment` avaient été
 * perdues lors de la restructuration du module : restaurées ici (une seule copie chacune).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds @Singleton abstract fun breed(impl: BreedRepositoryImpl): BreedRepository
    @Binds @Singleton abstract fun flock(impl: FlockRepositoryImpl): FlockRepository
    @Binds @Singleton abstract fun health(impl: HealthRepositoryImpl): HealthRepository
    @Binds @Singleton abstract fun nutrition(impl: NutritionRepositoryImpl): NutritionRepository
    @Binds @Singleton abstract fun reproduction(impl: ReproductionRepositoryImpl): ReproductionRepository
    @Binds @Singleton abstract fun economics(impl: EconomicsRepositoryImpl): EconomicsRepository
    @Binds @Singleton abstract fun growth(impl: GrowthRepositoryImpl): GrowthRepository
    @Binds @Singleton abstract fun production(impl: ProductionRepositoryImpl): ProductionRepository
    @Binds @Singleton abstract fun infrastructure(impl: InfrastructureRepositoryImpl): InfrastructureRepository
    @Binds @Singleton abstract fun attachment(impl: AttachmentRepositoryImpl): AttachmentRepository
    @Binds @Singleton abstract fun resource(impl: ResourceRepositoryImpl): ResourceRepository
    @Binds @Singleton abstract fun event(impl: EventRepositoryImpl): EventRepository
    @Binds @Singleton abstract fun dashboard(impl: DashboardRepositoryImpl): DashboardRepository
    @Binds @Singleton abstract fun dashboardDomain(impl: DashboardDomainRepositoryImpl): DashboardDomainRepository
    @Binds @Singleton abstract fun bindCommunicationRepository(impl: CommunicationRepositoryImpl): CommunicationRepository
    @Binds @Singleton abstract fun bindDossierSourceRepository(impl: DossierSourceRepositoryImpl): DossierSourceRepository

    // LOT ASSISTANT — membres du module (jamais au niveau fichier), une seule copie.
    @Binds @Singleton abstract fun bindTaskAssistantRepository(impl: TaskRepositoryImpl): TaskAssistantRepository
    @Binds @Singleton abstract fun bindTaskFarmSignals(impl: TaskFarmAdapter): TaskFarmSignals

    // LOT SORTIES Cheptel — membre du module (jamais au niveau fichier), une seule copie.
    @Binds @Singleton abstract fun animalExit(impl: AnimalExitRepositoryImpl): AnimalExitRepository

    // LOT G4 — notes d'état corporel (NEC). Contrat séparé de GrowthRepository : aucune
    // signature existante modifiée, membre du module (jamais au niveau fichier), une seule copie.
    @Binds @Singleton abstract fun bodyCondition(impl: BodyConditionRepositoryImpl): BodyConditionRepository
}