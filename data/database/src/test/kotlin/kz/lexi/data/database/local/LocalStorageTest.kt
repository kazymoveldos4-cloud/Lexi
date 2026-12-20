package kz.lexi.data.database.local

import java.io.IOException
import java.time.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.mapper.*
import kz.lexi.data.database.transaction.classifyStorageFailure
import org.junit.Assert.*
import org.junit.Test

class LocalStorageTest {
    private val owner = UUID(1, 1)
    private val at = Instant.parse("2026-10-25T00:00:00.123456789Z")
    private val meta = RecordMeta(at, at.plusNanos(1))
    private val word = Word(UUID(0, 2), owner, Language.TURKISH, " İSTANBUL ", " ҚАЛА ", meta)

    @Test fun accountAndProfileKeepOwner() {
        val user = User(owner, meta)
        val profile = UserProfile(owner, "Әлия", meta)
        assertEquals(user, user.entity().model())
        assertEquals(profile, profile.entity().model())
    }

    @Test fun settingsIncludeAllLanguagesAndNullableReminder() {
        for (time in listOf(null, LocalTime.MAX)) {
            val settings = UserSettings(owner, ZoneId.of("Asia/Almaty"), 17, time, meta, Language.FRENCH)
            assertEquals(settings, settings.entity().model())
        }
    }

    @Test fun wordPreservesSourceAndDerivesUnicodeKeys() {
        val row = word.entity()
        assertEquals("i\u0307stanbul", row.normalizedText)
        assertEquals("қала", row.normalizedTranslation)
        assertEquals("active", row.activeKey)
        assertEquals(word, row.model())
    }

    @Test fun tombstoneDerivesKeyAndRetainsMetadata() {
        for (status in SyncStatus.entries) {
            val deleted = word.copy(meta = meta.copy(deletedAt = at, syncStatus = status),
                definition = "city", transcription = "example", audioUrl = java.net.URI("https://example.org/a%20b"))
            val row = deleted.entity()
            assertEquals(deleted.id.toString(), row.activeKey)
            assertEquals(deleted, row.model())
        }
    }

    @Test fun openAndFinishedSessionKeepNanoseconds() {
        val s = LearningSession(UUID(0, 3), owner, Language.KOREAN, at, null, meta)
        assertEquals(s, s.entity().model())
        val ended = s.copy(endedAt = at.plusNanos(1))
        assertEquals(ended, ended.entity().model())
    }

    @Test fun equalAndRewoundClockCannotReuseRevision() {
        val clock = ClockProvider { at }
        val first = requireNotNull(revision(at, clock.now()))
        assertEquals(at.plusNanos(1), first)
        assertEquals(at.plusNanos(2), revision(first, clock.now()))
        assertEquals(first.plusNanos(1), revision(first, Instant.MIN))
        assertEquals(at.plusSeconds(5), revision(first, at.plusSeconds(5)))
    }

    @Test fun neverWrapAtMaximum() {
        assertEquals(Instant.MAX, revision(Instant.MAX.minusNanos(1), Instant.MAX))
        assertNull(revision(Instant.MAX, Instant.MAX))
        assertNull(revision(Instant.MAX, Instant.MIN))
    }

    @Test fun readFailuresDoNotLookLikeEmptyResults() = runBlocking {
        val stream = flow<List<Word>> { throw IOException("internal") }
        assertEquals(AppResult.Failure(StorageError.READ), stream.results().first())
        assertEquals(StorageError.WRITE, classifyStorageFailure(IOException()))
        assertEquals(AppResult.Failure(SyncError.CONFLICT), affected(0))
    }

    @Test fun cancelledFlowPropagates() {
        assertThrows(CancellationException::class.java) {
            runBlocking { flow<Int> { throw CancellationException() }.results().first() }
        }
    }

    @Test fun downstreamExceptionsAreNotStorageErrors() {
        assertThrows(IOException::class.java) {
            runBlocking {
                kotlinx.coroutines.flow.flowOf(1).results().collect { throw IOException() }
            }
        }
    }
}
