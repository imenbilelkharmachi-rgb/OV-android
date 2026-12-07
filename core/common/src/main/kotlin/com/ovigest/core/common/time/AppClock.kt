package com.ovigest.core.common.time

import java.time.Instant

/** Horloge injectable : tous les horodatages métier passent par elle (testabilité). */
interface AppClock {
    fun now(): Instant
}

object SystemAppClock : AppClock {
    override fun now(): Instant = Instant.now()
}