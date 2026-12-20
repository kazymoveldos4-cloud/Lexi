package kz.lexi.data.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kz.lexi.core.model.Language
import kz.lexi.core.model.ReviewRating
import kz.lexi.data.database.entity.*
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before

internal val a = UUID(0, 1)
internal val b = UUID(0, 2)
internal val start = Instant.parse("2026-03-28T22:59:59.123456789Z")
internal val now = start.plusSeconds(60)
internal val meta = RecordMetaColumns(start, start)
internal val en = Language.ENGLISH

internal fun word(n: Long, owner: UUID = a, text: String = "Word${n}",
    translation: String = "Сөз${n}", language: Language = en, stamp: RecordMetaColumns = meta) =
    WordEntity(UUID(0, n), owner, language, text, translation,
        definition = "Meaning", transcription = "test", audioUrl = URI.create("https://example.org/a%20b"),
        meta = stamp)

internal fun session(owner: UUID = a) =
    LearningSessionEntity(UUID(1, owner.leastSignificantBits), owner, en, start, null, meta)

internal fun progress(w: WordEntity, due: Instant? = now) =
    WordProgressEntity(w.userId, w.id, 1, 0, 25, due, interval = due?.let { Duration.ofNanos(123456789) }, meta = meta)

internal fun event(n: Long, w: WordEntity, at: Instant = now, xp: Int = 7) =
    ReviewHistoryEntity(UUID(2, n), w.userId, session(w.userId).id, w.id, ReviewRating.GOOD,
        xp, at, RecordMetaColumns(at, at))

internal suspend fun LexiDatabase.seed(vararg words: WordEntity) {
    for (owner in listOf(a, b)) {
        userDao().insert(owner, UserEntity(owner, meta))
        learningSessionDao().insert(owner, session(owner))
    }
    for (w in words) wordDao().insert(w.userId, w)
}

internal fun checkRoom(block: suspend CoroutineScope.() -> Unit) {
    runBlocking(Dispatchers.IO) { withTimeout(30_000, block) }
}

internal suspend fun constraint(block: suspend () -> Unit) {
    try {
        block()
        fail("Expected SQLite constraint failure")
    } catch (_: SQLiteConstraintException) {
        // Android framework SQLite driver.
    }
}

abstract class MemoryFixture {
    protected lateinit var db: LexiDatabase

    @Before fun openDatabase() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), LexiDatabase::class.java
        ).build()
    }

    @After fun closeDatabase() {
        if (::db.isInitialized) db.close()
    }
}
