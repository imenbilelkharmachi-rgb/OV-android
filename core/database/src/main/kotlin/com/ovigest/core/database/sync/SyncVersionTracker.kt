package com.ovigest.core.database.sync

import com.ovigest.core.common.id.DeviceIdProvider
import com.ovigest.core.database.OvigestDatabase
import dagger.Lazy
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class SyncVersionTracker @Inject constructor(
    private val database: Lazy<OvigestDatabase>,
    private val deviceIdProvider: DeviceIdProvider,
) {
    private val counter = AtomicLong(-1L)

    suspend fun next(): Long {
        val device = deviceIdProvider.deviceId()
        val persistedMax = database.get().syncDao().maxLocalVersion(device) ?: 0L
        return counter.updateAndGet { current -> maxOf(current, persistedMax) + 1L }
    }
}