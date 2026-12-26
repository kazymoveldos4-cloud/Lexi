package kz.lexi.app.di

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.remote.*
import kz.lexi.data.repository.sync.CloudRecords
import kz.lexi.domain.SpacedRepetition

/** In-memory copy of the rules in supabase/migrations. It holds the rows of one account. */
internal class FakeCloud(private val owner: UUID, private val clock: ClockProvider) : CloudRecords {
    private class Denied(val error: AppError) : RuntimeException()

    private var revision = 0L
    var profile: RemoteRow<UserProfile>? = null
    var settings: RemoteRow<UserSettings>? = null
    val words = linkedMapOf<UUID, RemoteRow<Word>>()
    val sessions = linkedMapOf<UUID, RemoteRow<LearningSession>>()
    val progress = linkedMapOf<UUID, RemoteRow<WordProgress>>()
    val events = linkedMapOf<UUID, RemoteRow<ReviewHistory>>()
    val calls = mutableListOf<String>()

    /** Fails the request before the server has seen it. */
    var before: (String) -> AppError? = { null }
    /** Loses the reply after the server has applied the request. */
    var after: (String) -> AppError? = { null }

    val xp get() = events.values.sumOf { it.value.earnedXp }

    private fun fail(error: AppError): Nothing = throw Denied(error)

    private suspend fun <T> call(name: String, id: UUID, action: suspend () -> T): AppResult<T> {
        calls += name
        before(name)?.let { return AppResult.Failure(it) }
        return try {
            if (id != owner) fail(AuthenticationError.FORBIDDEN)
            val result = action()
            after(name)?.let { AppResult.Failure(it) } ?: AppResult.Success(result)
        } catch (e: Denied) { AppResult.Failure(e.error) }
    }

    private fun <T> stamp(value: (RecordMeta) -> T, old: RecordMeta? = null, deleted: Boolean = false): RemoteRow<T> {
        val now = clock.now()
        val meta = RecordMeta(old?.createdAt ?: now, now, if (deleted) now else null, SyncStatus.SYNCED)
        return RemoteRow(value(meta), ++revision, meta)
    }

    private fun <T> RemoteRow<T>?.expect(expected: Long): RemoteRow<T> {
        if (this == null || revision != expected || serverMeta.deletedAt != null) fail(SyncError.CONFLICT)
        return this
    }

    override suspend fun profile(owner: UUID) = call("profile", owner) { profile }
    override suspend fun ensure(value: UserProfile) = call("ensureProfile", value.userId) {
        profile ?: stamp({ value.copy(meta = it) }).also { profile = it }
    }
    override suspend fun update(value: UserProfile, expected: Long) = call("updateProfile", value.userId) {
        stamp({ value.copy(meta = it) }, profile.expect(expected).serverMeta).also { profile = it }
    }
    override suspend fun settings(owner: UUID) = call("settings", owner) { settings }
    override suspend fun ensure(value: UserSettings) = call("ensureSettings", value.userId) {
        settings ?: stamp({ value.copy(meta = it) }).also { settings = it }
    }
    override suspend fun update(value: UserSettings, expected: Long) = call("updateSettings", value.userId) {
        stamp({ value.copy(meta = it) }, settings.expect(expected).serverMeta).also { settings = it }
    }

    private fun unique(word: Word) {
        fun pair(w: Word) = listOf(w.language, w.translationLanguage, w.text.trim().lowercase(), w.translation.trim().lowercase())
        if (words.values.any { it.value.id != word.id && it.serverMeta.deletedAt == null && pair(it.value) == pair(word) })
            fail(SyncError.CONFLICT)
    }

    override suspend fun word(owner: UUID, id: UUID) = call("word", owner) { words[id] }
    override suspend fun create(word: Word) = call("createWord", word.userId) {
        if (word.meta.deletedAt != null) fail(SyncError.REJECTED)
        if (word.id in words) fail(SyncError.CONFLICT)
        unique(word)
        stamp({ word.copy(meta = it) }).also { words[word.id] = it }
    }
    override suspend fun update(word: Word, expected: Long) = call("updateWord", word.userId) {
        val old = words[word.id].expect(expected)
        unique(word)
        stamp({ word.copy(meta = it) }, old.serverMeta).also { words[word.id] = it }
    }
    override suspend fun delete(owner: UUID, id: UUID, expected: Long, at: Instant) = call("deleteWord", owner) {
        val old = words[id].expect(expected)
        stamp({ old.value.copy(meta = it) }, old.serverMeta, deleted = true).also { words[id] = it }
    }

    override suspend fun session(owner: UUID, id: UUID) = call("session", owner) { sessions[id] }
    override suspend fun create(session: LearningSession) = call("createSession", session.userId) {
        if (session.endedAt != null) fail(SyncError.REJECTED)
        if (session.id in sessions) fail(SyncError.CONFLICT)
        stamp({ session.copy(meta = it) }).also { sessions[session.id] = it }
    }
    override suspend fun finish(owner: UUID, id: UUID, at: Instant) = call("finish", owner) {
        val row = sessions[id] ?: fail(AuthenticationError.FORBIDDEN)
        val ended = row.value.endedAt
        if (ended != null) {
            if (ended != at) fail(SyncError.CONFLICT)
            row
        } else {
            if (at < row.value.startedAt || events.values.any { it.value.sessionId == id && it.value.reviewedAt > at })
                fail(SyncError.REJECTED)
            stamp({ row.value.copy(endedAt = at, meta = it) }, row.serverMeta).also { sessions[id] = it }
        }
    }

    override suspend fun progress(owner: UUID, word: UUID) = call("progress", owner) { progress[word] }
    override suspend fun event(owner: UUID, id: UUID) = call("event", owner) { events[id] }
    override suspend fun commit(event: ReviewHistory, expected: Long) = call("commit", event.userId) {
        if (event.id in events) fail(SyncError.CONFLICT)
        val word = words[event.wordId]
        val session = sessions[event.sessionId]
        if (word == null || session == null || word.serverMeta.deletedAt != null || session.value.endedAt != null ||
            word.value.language != session.value.language) fail(AuthenticationError.FORBIDDEN)
        val old = progress[event.wordId]
        if ((old?.revision ?: 0L) != expected) fail(SyncError.CONFLICT)
        val at = event.reviewedAt
        if (at < session.value.startedAt || events.values.any { it.value.wordId == event.wordId && it.value.reviewedAt > at })
            fail(SyncError.REJECTED)
        val current = old?.value ?: WordProgress(owner, event.wordId, 0, 0, 0, null, RecordMeta(at, at))
        val decision = SpacedRepetition.calculate(current.copy(meta = RecordMeta(minOf(at, current.meta.createdAt), at)), event.rating, at)
        val next = stamp({ decision.progress.copy(meta = RecordMeta(minOf(at, it.createdAt), it.updatedAt, null, SyncStatus.SYNCED)) },
            old?.serverMeta)
        progress[event.wordId] = next
        val saved = stamp({ event.copy(earnedXp = event.rating.awardXp, meta = it) })
        events[event.id] = saved
        ReviewReceipt(saved, next)
    }

    override suspend fun changes(cursor: RemoteCursor, limit: Int) = call("changes", cursor.owner) {
        fun <T> page(rows: Collection<RemoteRow<T>>, after: Long) =
            rows.filter { it.revision > after }.sortedBy { it.revision }.take(limit)
        val word = page(words.values, cursor.word)
        val step = page(progress.values, cursor.progress)
        val session = page(sessions.values, cursor.session)
        val review = page(events.values, cursor.review)
        ChangeBatch(emptyList(), emptyList(), word, step, session, review, cursor.copy(
            word = word.lastOrNull()?.revision ?: cursor.word, progress = step.lastOrNull()?.revision ?: cursor.progress,
            session = session.lastOrNull()?.revision ?: cursor.session, review = review.lastOrNull()?.revision ?: cursor.review))
    }
}
