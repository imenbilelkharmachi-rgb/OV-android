package com.ovigest.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.common.time.SystemAppClock
import com.ovigest.core.database.OvigestDatabase
import com.ovigest.core.database.dao.TaskDao
import com.ovigest.core.database.identity.DeviceIdProviderImpl
import com.ovigest.core.database.migration.MIGRATION_8_9
import com.ovigest.core.database.migration.MIGRATION_9_10
import com.ovigest.core.database.migration.Migrations
import com.ovigest.core.database.seed.SeedData
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton




@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseBindings {
    @Binds @Singleton
    abstract fun bindDeviceIdProvider(impl: DeviceIdProviderImpl): DeviceIdProvider
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun provideClock(): AppClock = SystemAppClock

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OvigestDatabase =
        Room.databaseBuilder(context, OvigestDatabase::class.java, OvigestDatabase.NAME)
            // LOT SORTIES : MIGRATION_8_9 vit dans Migration8To9.kt ; LOT G4 : MIGRATION_9_10
            // vit dans Migration9To10.kt (même convention que Migration4To5.kt) ; enregistrées
            // aux côtés du registre historique Migrations.ALL.
            .addMigrations(*Migrations.ALL, MIGRATION_8_9, MIGRATION_9_10)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    SeedData.seed(db)
                }
            })
            .build()

    @Provides fun provideBreedDao(db: OvigestDatabase) = db.breedDao()
    @Provides fun provideFlockDao(db: OvigestDatabase) = db.flockDao()
    @Provides fun provideReproductionDao(db: OvigestDatabase) = db.reproductionDao()
    @Provides fun provideGrowthDao(db: OvigestDatabase) = db.growthDao()
    @Provides fun provideBodyConditionScoreDao(db: OvigestDatabase) = db.bodyConditionScoreDao()
    @Provides fun provideHealthDao(db: OvigestDatabase) = db.healthDao()
    @Provides fun provideNutritionDao(db: OvigestDatabase) = db.nutritionDao()
    @Provides fun provideProductionDao(db: OvigestDatabase) = db.productionDao()
    @Provides fun provideEconomicsDao(db: OvigestDatabase) = db.economicsDao()
    @Provides fun provideInfrastructureDao(db: OvigestDatabase) = db.infrastructureDao()
    @Provides fun provideAttachmentDao(db: OvigestDatabase) = db.attachmentDao()
    @Provides fun provideResourceDao(db: OvigestDatabase) = db.resourceDao()
    @Provides fun provideEventDao(db: OvigestDatabase) = db.eventDao()
    @Provides fun provideDashboardDao(db: OvigestDatabase) = db.dashboardDao()
    @Provides fun provideDashboardDomainDao(db: OvigestDatabase) = db.dashboardDomainDao()
    @Provides fun provideSyncDao(db: OvigestDatabase) = db.syncDao()
    @Provides fun provideBackupDao(db: OvigestDatabase) = db.backupDao()
    @Provides fun provideCommunicationDao(db: OvigestDatabase) = db.communicationDao()
    @Provides fun provideTaskDao(db: OvigestDatabase): TaskDao = db.taskDao()
    @Provides fun provideAnimalExitDao(db: OvigestDatabase) = db.animalExitDao()
}