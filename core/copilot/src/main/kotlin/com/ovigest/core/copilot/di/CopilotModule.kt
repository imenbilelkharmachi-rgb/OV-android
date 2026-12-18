package com.ovigest.core.copilot.di

import com.ovigest.core.copilot.CopilotPreferences
import com.ovigest.core.copilot.CopilotStore
import com.ovigest.core.copilot.DecisionFeed
import com.ovigest.core.copilot.DecisionReportSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * LOT COPILOT TRANSVERSAL — liaisons Hilt (membres d'un @Module abstrait, jamais
 * top-level : convention RepositoryModule). Les repositories métier et l'horloge
 * restent fournis par core:database (aucune duplication de binding).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class CopilotBindings {

    @Binds @Singleton
    abstract fun bindCopilotStore(impl: CopilotPreferences): CopilotStore

    @Binds @Singleton
    abstract fun bindDecisionReportSource(impl: DecisionFeed): DecisionReportSource
}