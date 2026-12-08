package com.ovigest.core.database

import android.content.Context
import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.common.time.AppClock
import com.ovigest.core.database.repository.TaskRepositoryImpl
import com.ovigest.core.database.sync.SyncVersionTracker
import com.ovigest.core.database.sync.SyncWriter
import dagger.Lazy
import java.time.Instant

/**
 * Harness de test partagé (même pattern que Lot1ReproductionTest) : horloge et identité
 * d'appareil fixes, SyncWriter réel sur la base en mémoire. Référencé par
 * TaskAssistantRepositoryTest (référence auparavant manquante → échec de compilation).
 */
object TestGraph {

    @Suppress("UNUSED_PARAMETER")
    fun taskRepository(
        context: Context,
        db: OvigestDatabase,
        now: Instant,
        device: String,
    ): TaskRepositoryImpl {
        val clock = object : AppClock { override fun now(): Instant = now }
        val deviceId = object : DeviceIdProvider { override suspend fun deviceId(): String = device }
        val tracker = SyncVersionTracker(Lazy { db }, deviceId)
        val writer = SyncWriter(db, clock, deviceId, tracker)
        return TaskRepositoryImpl(db.taskDao(), writer, deviceId, clock)
    }
}