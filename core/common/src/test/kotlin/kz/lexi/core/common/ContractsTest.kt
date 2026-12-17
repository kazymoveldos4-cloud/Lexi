package kz.lexi.core.common

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class ContractsTest {
    @Test fun generatedIdsAreDistinctRoundTrippableV4() {
        val ids = List(100) { IdGenerator.RANDOM.nextId() }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach {
            assertEquals(4, it.version())
            assertEquals(it, UUID.fromString(it.toString()))
        }
    }

    @Test fun fixedClockUsesCallerZoneAcrossYearBoundary() {
        val clock = ClockProvider { Instant.parse("2026-12-31T20:00:00Z") }
        assertEquals(LocalDate.of(2026, 12, 31), clock.today(ZoneOffset.UTC))
        assertEquals(LocalDate.of(2027, 1, 1), clock.today(ZoneId.of("Asia/Qyzylorda")))
    }

    @Test fun successTransformsPayload() {
        val id = UUID.randomUUID()
        assertEquals(AppResult.Success(id), AppResult.Success(id.toString()).map(UUID::fromString))
    }

    @Test fun failuresSkipTransformation() {
        listOf(NoResult, NetworkError.Offline, StorageError.READ, SyncError.CONFLICT).forEach {
            val failure: AppResult<String> = AppResult.Failure(it)
            assertSame(failure, failure.map { error("unexpected transformation") })
        }
    }

    @Test fun cancellationEscapesUnchanged() {
        val cancellation = CancellationException()
        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            AppResult.Success(Unit).map { throw cancellation }
        })
    }

    @Test fun classifiesClientErrorsWithoutAssumingSyncContext() {
        assertEquals(AuthenticationError.UNAUTHORIZED, classifyHttpError(401))
        assertEquals(AuthenticationError.FORBIDDEN, classifyHttpError(403))
        assertEquals(NetworkError.NotFound, classifyHttpError(404))
        assertEquals(NetworkError.Timeout, classifyHttpError(408))
        assertEquals(NetworkError.RateLimited, classifyHttpError(429))
        assertEquals(NetworkError.OtherHttp(409), classifyHttpError(409))
    }

    @Test fun preservesServerCodesWithinRange() {
        for (status in 500..599) assertEquals(NetworkError.Server(status), classifyHttpError(status))
        assertEquals(UnknownError, classifyHttpError(600))
        assertThrows(IllegalArgumentException::class.java) { NetworkError.Server(499) }
    }
}
