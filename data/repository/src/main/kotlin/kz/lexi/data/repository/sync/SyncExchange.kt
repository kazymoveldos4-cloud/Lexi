package kz.lexi.data.repository.sync

import java.time.Instant
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.flow.first
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.local.*
import kz.lexi.data.network.remote.*
import kz.lexi.data.repository.LocalWrites
import kz.lexi.domain.SpacedRepetition
import kz.lexi.domain.repository.*

private const val PAGE = 100

private fun LocalTime?.micros() = this?.truncatedTo(ChronoUnit.MICROS)
private fun Instant.micros() = truncatedTo(ChronoUnit.MICROS)
private fun same(a: UserSettings, b: UserSettings) = a.zoneId == b.zoneId &&
    a.dailyReviewGoal == b.dailyReviewGoal && a.reminderTime.micros() == b.reminderTime.micros() &&
    a.translationLanguage == b.translationLanguage
private fun same(a: Word, b: Word) = a.copy(meta = b.meta) == b
private fun String.key() = trim().lowercase()

// The defaults created at sign-in have never been edited, so their two timestamps are equal.
private val RecordMeta.untouched get() = updatedAt == createdAt
private val RecordMeta.pending get() = syncStatus == SyncStatus.PENDING

/**
 * One exchange between Room and the cloud.
 *
 * Room is changed only through its existing operations. Cloud answers are replayed as events, so XP,
 * streaks and word progress stay derived from one history and an event UUID can never count twice.
 * Local writes do not take the session lock: an exercise transaction may be waiting for it.
 */
internal class SyncExchange(
    private val local: LocalStorage,
    private val writes: LocalWrites,
    private val cloud: CloudRecords,
    private val transaction: LocalTransaction,
    private val clock: ClockProvider,
    private val memory: SyncMemory,
) {
    private val owner = memory.account.owner
    private var deferred = false

    private suspend fun acknowledge(kind: RecordKind, id: UUID, at: Instant): Boolean =
        when (val result = local.sync.acknowledge(owner, kind, id, at, false)) {
            is AppResult.Success -> true
            // Edited while the request was in flight. The newer version stays pending.
            is AppResult.Failure -> if (result.error == SyncError.CONFLICT) false else throw Stop(result.error)
        }

    private suspend fun acknowledged(kind: RecordKind, id: UUID, at: Instant) {
        if (!acknowledge(kind, id, at)) throw Stop(SyncError.CONFLICT)
    }

    private fun <T> AppResult<T>.found(): T? =
        if (this is AppResult.Failure && error == NoResult) null else orStop()

    // An answer in progress has already read the word progress. Do not move it underneath.
    private suspend fun busy() = local.active(owner).orStop() != null

    /** Returns false if the change must wait for the open lesson. */
    private suspend fun whileIdle(change: suspend () -> Unit): Boolean {
        var done = false
        transaction.run {
            if (!busy()) {
                change()
                done = true
            }
        }
        if (!done) deferred = true
        return done
    }

    // region Cloud to device

    suspend fun pull() {
        var cursor = memory.cursor
        val words = mutableListOf<RemoteRow<Word>>()
        val sessions = mutableListOf<LearningSession>()
        val events = mutableListOf<ReviewHistory>()
        var more: Boolean
        do {
            val batch = cloud.changes(cursor, PAGE).orStop()
            words += batch.word
            sessions += batch.session.map { it.value }.filter { it.meta.deletedAt == null }
            events += batch.review.map { it.value }.filter { it.meta.deletedAt == null }
            cursor = batch.next
            more = listOf(batch.word, batch.progress, batch.session, batch.review).any { it.size == PAGE }
        } while (more)

        optional { profile() }
        optional { settings() }
        for (row in local.sync.batch(owner, RecordKind.USER, SyncStatus.PENDING, 1).orStop())
            if (row is SyncRow.UserRow) acknowledge(RecordKind.USER, owner, row.value.meta.updatedAt)

        val expired = words(words, events.groupBy { it.wordId }.mapValues { (_, list) -> list.minOf { it.reviewedAt } })
        sessions(sessions, events)
        for (id in expired) local.word(owner, id).found()?.let { remove(it) }
        // Whatever was postponed is read again next time.
        if (!deferred) memory.cursor = cursor
    }

    // For example, the server does not know this time zone. Learning data must not wait for it.
    private suspend fun optional(action: suspend () -> Unit) = try {
        action()
    } catch (e: Stop) {
        if (e.error !is SyncError) throw e
        memory.incomplete = true
    }

    private suspend fun profile() {
        val mine = local.profile(owner).orStop()
        val row = cloud.profile(owner).orStop() ?: cloud.ensure(mine).orStop()
        val name = row.value.displayName
        when {
            row.serverMeta.deletedAt != null -> throw Stop(SyncError.REJECTED)
            mine.displayName == name -> if (mine.meta.pending) acknowledge(RecordKind.USER_PROFILE, owner, mine.meta.updatedAt)
            mine.meta.pending && !mine.meta.untouched && mine.meta.updatedAt > row.serverMeta.updatedAt -> {
                cloud.update(mine, row.revision).orStop()
                acknowledge(RecordKind.USER_PROFILE, owner, mine.meta.updatedAt)
            }
            else -> transaction.run {
                if (local.profile(owner).orStop() != mine) return@run
                local.rename(owner, name).orStop()
                acknowledged(RecordKind.USER_PROFILE, owner, local.profile(owner).orStop().meta.updatedAt)
            }
        }
    }

    private suspend fun settings() {
        val mine = local.settings(owner).orStop()
        val row = cloud.settings(owner).orStop() ?: cloud.ensure(mine).orStop()
        val theirs = row.value
        when {
            row.serverMeta.deletedAt != null -> throw Stop(SyncError.REJECTED)
            same(mine, theirs) -> if (mine.meta.pending) acknowledge(RecordKind.USER_SETTINGS, owner, mine.meta.updatedAt)
            mine.meta.pending && !mine.meta.untouched && mine.meta.updatedAt > row.serverMeta.updatedAt -> {
                cloud.update(mine, row.revision).orStop()
                acknowledge(RecordKind.USER_SETTINGS, owner, mine.meta.updatedAt)
            }
            // One transaction: a half-applied row would look like a local edit.
            else -> transaction.run {
                if (local.settings(owner).orStop() != mine) return@run
                if (mine.zoneId != theirs.zoneId) local.updateZone(owner, theirs.zoneId).orStop()
                if (mine.dailyReviewGoal != theirs.dailyReviewGoal) local.updateGoal(owner, theirs.dailyReviewGoal).orStop()
                if (mine.reminderTime != theirs.reminderTime) local.updateReminder(owner, theirs.reminderTime).orStop()
                if (mine.translationLanguage != theirs.translationLanguage)
                    local.updateTranslationLanguage(owner, theirs.translationLanguage).orStop()
                acknowledged(RecordKind.USER_SETTINGS, owner, local.settings(owner).orStop().meta.updatedAt)
            }
        }
    }

    /** Returns words that exist only to receive their history and are deleted afterwards. */
    private suspend fun words(rows: List<RemoteRow<Word>>, first: Map<UUID, Instant>): List<UUID> {
        val expired = mutableListOf<UUID>()
        for (row in rows) {
            val theirs = row.value
            val gone = row.serverMeta.deletedAt != null
            val mine = local.word(owner, theirs.id).found()
            when {
                mine == null && !gone -> if (!insert(theirs, first[theirs.id])) replaceTwin(theirs, first[theirs.id])
                mine == null -> if (theirs.id in first && insert(theirs, first[theirs.id])) expired += theirs.id
                gone -> if (theirs.id in first) expired += theirs.id else remove(mine)
                same(mine, theirs) -> {
                    memory.revisions[theirs.id] = row.revision
                    if (mine.meta.pending) acknowledge(RecordKind.WORD, mine.id, mine.meta.updatedAt)
                }
                !mine.meta.pending -> overwrite(mine, row)
                // A pending edit is compared with the cloud version when it is sent.
            }
        }
        return expired
    }

    // The word must be as old as its first answer, otherwise Room refuses the history.
    private suspend fun insert(word: Word, first: Instant?): Boolean = try {
        transaction.run { store(word, first) }
        true
    } catch (e: Stop) {
        // The id belongs to a local tombstone, or the same pair is saved under another id.
        if (e.error == SyncError.CONFLICT) false else throw e
    }

    private suspend fun store(word: Word, first: Instant?) {
        val at = if (first == null) word.meta.createdAt else minOf(first, word.meta.createdAt)
        val outcome = writes.saveWord(owner, word.copy(meta = RecordMeta(at, at)), at).orStop()
        if (outcome != SaveOutcome.INSERTED) throw Stop(SyncError.CONFLICT)
        acknowledged(RecordKind.WORD, word.id, at)
    }

    /** The same pair was saved on two devices. An unused local copy gives way to the cloud word. */
    private suspend fun replaceTwin(theirs: Word, first: Instant?) {
        val twin = local.observeWords(owner, theirs.language, theirs.text).first().orStop().find {
            it.id != theirs.id && it.translationLanguage == theirs.translationLanguage &&
                it.text.key() == theirs.text.key() && it.translation.key() == theirs.translation.key()
        } ?: return
        val answers = local.progress(owner, twin.id).orStop()
        if (!twin.meta.pending || (answers != null && answers.correctCount + answers.incorrectCount > 0)) {
            memory.conflicts += twin.id
            return
        }
        try {
            whileIdle {
                erase(twin)
                store(theirs, first)
            }
        } catch (e: Stop) {
            if (e.error != SyncError.CONFLICT) throw e
            memory.conflicts += twin.id
        }
    }

    private suspend fun erase(word: Word) {
        val at = maxOf(clock.now(), word.meta.updatedAt.plusNanos(1))
        local.softDelete(owner, word.id, at).orStop()
        acknowledged(RecordKind.WORD, word.id, at)
    }

    private suspend fun remove(word: Word) = whileIdle {
        erase(local.word(owner, word.id).found() ?: return@whileIdle)
        memory.conflicts -= word.id
    }

    private suspend fun overwrite(mine: Word, row: RemoteRow<Word>) = try {
        transaction.run {
            val edit = row.value.copy(meta = mine.meta.copy(syncStatus = SyncStatus.PENDING))
            writes.saveWord(owner, edit, clock.now()).orStop()
            acknowledged(RecordKind.WORD, mine.id, local.word(owner, mine.id).orStop().meta.updatedAt)
        }
        memory.revisions[mine.id] = row.revision
    } catch (e: Stop) {
        if (e.error != SyncError.CONFLICT) throw e
        memory.conflicts += mine.id
    }

    private suspend fun sessions(rows: List<LearningSession>, events: List<ReviewHistory>) {
        val missing = mutableListOf<ReviewHistory>()
        for (event in events) {
            val mine = local.event(owner, event.id).orStop()
            if (mine == null) missing += event
            else if (mine.meta.pending) acknowledge(RecordKind.REVIEW_HISTORY, mine.id, mine.meta.updatedAt)
        }
        val answers = missing.groupBy { it.sessionId }.toMutableMap()
        for (row in rows.sortedBy { it.startedAt }) {
            val ended = row.endedAt ?: continue
            val list = answers.remove(row.id).orEmpty()
            if (local.session(owner, row.id).found() != null) {
                if (list.isNotEmpty()) memory.incomplete = true
                continue
            }
            try {
                // An open lesson on this device would be mistaken for the restored one.
                if (!whileIdle { restore(row, ended, list.sortedBy { it.reviewedAt }) }) return
            } catch (e: Stop) {
                if (e.error !is SyncError) throw e
                memory.incomplete = true
            }
        }
        // The lesson is still open on another device. Its answers arrive after it ends.
        for (id in answers.keys)
            if (local.session(owner, id).found() == null) deferred = true else memory.incomplete = true
    }

    private suspend fun restore(row: LearningSession, ended: Instant, events: List<ReviewHistory>) {
        val start = row.startedAt
        local.start(owner, LearningSession(row.id, owner, row.language, start, null, RecordMeta(start, start))).orStop()
        for (event in events) if (!replay(event, row)) memory.incomplete = true
        val closed = local.finish(owner, row.id, ended).orStop()
        acknowledged(RecordKind.LEARNING_SESSION, row.id, closed.meta.updatedAt)
    }

    // Checked in advance: a refused Room operation would roll back the whole session.
    private suspend fun replay(event: ReviewHistory, session: LearningSession): Boolean {
        val at = event.reviewedAt
        val word = local.word(owner, event.wordId).found() ?: return false
        val previous = local.progress(owner, word.id).orStop()
        val current = previous ?: WordProgress(owner, word.id, 0, 0, 0, null, RecordMeta(at, at))
        if (word.language != session.language || at < word.meta.createdAt || at < session.startedAt ||
            session.endedAt?.let { at > it } == true || current.meta.syncStatus == SyncStatus.CONFLICT ||
            !current.acceptsReviewAt(at) || event.earnedXp != event.rating.awardXp) return false
        val updated = SpacedRepetition.calculate(current, event.rating, at).progress
        writes.commitReview(owner, ReviewWrite(event.copy(meta = RecordMeta(at, at)), previous, updated)).orStop()
        acknowledged(RecordKind.REVIEW_HISTORY, event.id, at)
        return true
    }

    // endregion
    // region Device to cloud

    private val stuck = mutableSetOf<UUID>()
    private val uploaded = mutableSetOf<UUID>()
    private val opened = mutableSetOf<UUID>()
    private val progress = mutableMapOf<UUID, Long>()

    private suspend inline fun <reified R : SyncRow> pending(kind: RecordKind) =
        local.sync.batch(owner, kind, SyncStatus.PENDING, PAGE).orStop().filterIsInstance<R>()

    private suspend fun pendingWords() =
        pending<SyncRow.WordRow>(RecordKind.WORD).map { it.value }.filter { it.id !in stuck }

    /** Fixed order: words, answers in time order, closed lessons, deletions. */
    suspend fun push() {
        do {
            var moved = false
            val rows = pendingWords()
            for (word in rows) if (word.meta.deletedAt == null && word.id !in uploaded) moved = send(word) || moved
            val answers = answers(rows.filter { it.meta.deletedAt != null }.associateBy { it.id })
            moved = answers.moved || moved
            if (answers.waiting.isEmpty()) moved = lessons() || moved
            for (word in rows) if (word.meta.deletedAt != null && word.id !in answers.waiting) moved = delete(word) || moved
        } while (moved)
    }

    /** Creating first saves a request, and a repeated creation is recognized by the word id. */
    private suspend fun send(word: Word): Boolean {
        when (val reply = cloud.create(word)) {
            is AppResult.Success -> return sent(word, reply.value)
            is AppResult.Failure -> when (reply.error) {
                SyncError.CONFLICT -> Unit
                SyncError.REJECTED -> return refuse(word)
                else -> throw Stop(reply.error)
            }
        }
        val row = cloud.word(owner, word.id).orStop() ?: return refuse(word)
        if (row.serverMeta.deletedAt != null) {
            // The server keeps deletions forever. Keep the word on screen until the lesson ends.
            if (!remove(word)) stuck += word.id
            return word.id !in stuck
        }
        uploaded += word.id
        if (same(word, row.value)) return sent(word, row)
        val stale = memory.revisions[word.id] != row.revision && row.serverMeta.updatedAt > word.meta.updatedAt
        if (stale) return refuse(word)
        return when (val reply = cloud.update(word, row.revision)) {
            is AppResult.Success -> sent(word, reply.value)
            is AppResult.Failure -> if (reply.error is SyncError) refuse(word) else throw Stop(reply.error)
        }
    }

    private suspend fun sent(word: Word, row: RemoteRow<Word>): Boolean {
        uploaded += word.id
        memory.revisions[word.id] = row.revision
        memory.conflicts -= word.id
        return acknowledge(RecordKind.WORD, word.id, word.meta.updatedAt)
    }

    private fun refuse(word: Word): Boolean {
        stuck += word.id
        memory.conflicts += word.id
        return false
    }

    private class Answers(val moved: Boolean, val waiting: Set<UUID>)

    private suspend fun answers(deleted: Map<UUID, Word>): Answers {
        var moved = false
        while (true) {
            val rows = pending<SyncRow.ReviewHistoryRow>(RecordKind.REVIEW_HISTORY).map { it.value }
            var step = false
            for (event in rows.filter { it.id !in stuck }.sortedBy { it.reviewedAt })
                if (hasWord(event.wordId, deleted) && hasSession(event.sessionId)) step = send(event) || step
            if (!step) {
                return Answers(moved, rows.filter { it.id !in stuck }.mapTo(mutableSetOf()) { it.wordId })
            }
            moved = true
        }
    }

    private suspend fun hasWord(id: UUID, deleted: Map<UUID, Word>): Boolean {
        if (id in uploaded) return true
        val word = local.word(owner, id).found()
        when {
            word != null && !word.meta.pending -> uploaded += id
            word != null -> if (id !in stuck) send(word)
            else -> {
                val row = cloud.word(owner, id).orStop()
                val mine = deleted[id]
                if (row != null) uploaded += id
                else if (mine != null) {
                    // Its answers still count, so the word is created before it is deleted.
                    val reply = cloud.create(mine.copy(meta = mine.meta.copy(deletedAt = null)))
                    if (reply is AppResult.Failure && reply.error is SyncError) refuse(mine) else {
                        reply.orStop()
                        uploaded += id
                    }
                }
            }
        }
        return id in uploaded
    }

    private suspend fun hasSession(id: UUID): Boolean {
        if (id in opened) return true
        val session = local.session(owner, id).found() ?: return false
        if (session.meta.pending) {
            val reply = cloud.create(session.copy(endedAt = null))
            if (reply is AppResult.Failure &&
                (reply.error != SyncError.CONFLICT || cloud.session(owner, id).orStop() == null)) throw Stop(reply.error)
            if (session.endedAt == null) acknowledge(RecordKind.LEARNING_SESSION, id, session.meta.updatedAt)
        }
        opened += id
        return true
    }

    /** XP is calculated by the server. A lost reply is recognized by the event id, never sent as a new answer. */
    private suspend fun send(event: ReviewHistory): Boolean {
        for (attempt in 1..2) {
            val expected = progress[event.wordId]
                ?: (cloud.progress(owner, event.wordId).orStop()?.revision ?: 0L).also { progress[event.wordId] = it }
            when (val reply = cloud.commit(event, expected)) {
                is AppResult.Success -> {
                    progress[event.wordId] = reply.value.progress.revision
                    return acknowledge(RecordKind.REVIEW_HISTORY, event.id, event.meta.updatedAt)
                }
                is AppResult.Failure -> when (reply.error) {
                    SyncError.CONFLICT -> {
                        progress -= event.wordId
                        val stored = cloud.event(owner, event.id).orStop()?.value
                        if (stored != null) {
                            if (stored.wordId != event.wordId || stored.sessionId != event.sessionId ||
                                stored.rating != event.rating) break
                            return acknowledge(RecordKind.REVIEW_HISTORY, event.id, event.meta.updatedAt)
                        }
                    }
                    // For example, another device has already sent a later answer for this word.
                    SyncError.REJECTED, AuthenticationError.FORBIDDEN -> break
                    else -> throw Stop(reply.error)
                }
            }
        }
        stuck += event.id
        memory.incomplete = true
        return false
    }

    private suspend fun lessons(): Boolean {
        var moved = false
        for (row in pending<SyncRow.LearningSessionRow>(RecordKind.LEARNING_SESSION)) {
            val session = row.value
            if (session.id in stuck) continue
            hasSession(session.id)
            val ended = session.endedAt ?: continue
            when (val reply = cloud.finish(owner, session.id, ended)) {
                is AppResult.Success -> moved = acknowledge(RecordKind.LEARNING_SESSION, session.id, session.meta.updatedAt) || moved
                is AppResult.Failure -> when (reply.error) {
                    is SyncError, AuthenticationError.FORBIDDEN -> {
                        stuck += session.id
                        memory.incomplete = true
                    }
                    else -> throw Stop(reply.error)
                }
            }
        }
        return moved
    }

    private suspend fun delete(word: Word): Boolean {
        val row = cloud.word(owner, word.id).orStop()
        if (row != null && row.serverMeta.deletedAt == null) {
            val reply = cloud.delete(owner, word.id, row.revision, word.meta.deletedAt ?: word.meta.updatedAt)
            if (reply is AppResult.Failure && reply.error is SyncError) {
                stuck += word.id
                return false
            }
            reply.orStop()
        }
        memory.conflicts -= word.id
        return acknowledge(RecordKind.WORD, word.id, word.meta.updatedAt)
    }

    // endregion

    suspend fun resolve(id: UUID, resolution: Resolution) {
        val mine = local.word(owner, id).found()
        if (id !in memory.conflicts || mine == null) throw Stop(SyncError.REJECTED)
        val row = cloud.word(owner, id).orStop()
        when (resolution) {
            // Without a cloud row the same pair already exists there under another id.
            Resolution.KEEP_LOCAL -> {
                if (row == null) throw Stop(SyncError.REJECTED)
                sent(mine, cloud.update(mine, row.revision).orStop())
            }
            Resolution.ACCEPT_REMOTE -> {
                if (row == null || row.serverMeta.deletedAt != null) {
                    if (!remove(mine)) throw Stop(SyncError.CONFLICT)
                } else {
                    overwrite(mine, row)
                    if (memory.revisions[id] != row.revision) throw Stop(SyncError.CONFLICT)
                    memory.conflicts -= id
                }
            }
        }
    }
}
