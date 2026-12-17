package kz.lexi.core.common

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

fun interface ClockProvider {
    fun now(): Instant

    fun today(zoneId: ZoneId): LocalDate = now().atZone(zoneId).toLocalDate()

    companion object {
        val SYSTEM = ClockProvider { Instant.now() }
    }
}

fun interface IdGenerator {
    fun nextId(): UUID

    companion object {
        val RANDOM = IdGenerator { UUID.randomUUID() }
    }
}
