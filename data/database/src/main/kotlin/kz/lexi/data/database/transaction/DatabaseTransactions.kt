package kz.lexi.data.database.transaction

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import androidx.room.withTransaction
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kz.lexi.core.common.*
import kz.lexi.core.model.ReviewHistory
import kz.lexi.core.model.SyncStatus
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.database.local.revision
import kz.lexi.data.database.entity.*
import kz.lexi.data.database.mapper.entity
import kz.lexi.data.database.mapper.model

enum class WordSave { INSERTED, UPDATED, DUPLICATE }

private class Abort(val error: AppError) : RuntimeException()
private fun reject(error: AppError): Nothing = throw Abort(error)
private fun ownerMatches(matches: Boolean) {
    if (!matches) reject(AuthenticationError.FORBIDDEN)
}

internal fun classifyStorageFailure(error: Exception, reading: Boolean = false): AppError = when (error) {
    is CancellationException -> throw error
    is Abort -> error.error
    is SQLiteFullException -> StorageError.FULL
    is SQLiteDatabaseCorruptException, is DateTimeException, is IllegalArgumentException -> StorageError.CORRUPTED
    is SQLiteConstraintException -> SyncError.CONFLICT
    is SQLiteException, is IOException, is IllegalStateException ->
        if (reading) StorageError.READ else StorageError.WRITE
    else -> throw error
}

/** The caller supplies the authenticated owner independently of the submitted rows. */
class DatabaseTransactions(internal val db: LexiDatabase) {
    private suspend fun <T> atomic(
        onConstraint: (suspend () -> T)? = null,
        write: suspend () -> T,
    ): AppResult<T> = try {
        val result = try {
            db.withTransaction { write() }
        } catch (error: SQLiteConstraintException) {
            // The failed transaction is already rolled back. Never retry the mutation here.
            if (onConstraint == null) throw error
            db.withTransaction { onConstraint() }
        }
        AppResult.Success(result)
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        AppResult.Failure(classifyStorageFailure(error))
    }

    private suspend fun receipt(owner: UUID, request: ReviewHistory): ReviewHistory? {
        ownerMatches(request.userId == owner)
        val stored = db.reviewHistoryDao().event(owner, request.id)?.model() ?: return null
        if (!stored.matches(request)) reject(SyncError.CONFLICT)
        return stored
    }

    suspend fun commitReview(owner: UUID, change: ReviewChange): AppResult<ReviewHistory> {
        val h = change.history
        return atomic(onConstraint = {
            receipt(owner, h) ?: reject(SyncError.CONFLICT)
        }) {
            receipt(owner, h)?.let { return@atomic it }
            val word = db.wordDao().getWord(owner, h.wordId) ?: reject(NoResult)
            val session = db.learningSessionDao().getSession(owner, h.sessionId) ?: reject(NoResult)
            if (session.endedAt != null || session.language != word.language) {
                reject(ValidationError("session", ValidationError.Reason.INVALID_FORMAT))
            }
            if (h.reviewedAt < session.startedAt || h.reviewedAt < word.meta.createdAt) {
                reject(SyncError.CONFLICT)
            }
            change.problem(owner)?.let { reject(it) }
            val progress = db.wordProgressDao()
            val expected = change.expected?.entity()
            // Includes tombstones. An absent active projection need not mean an absent PK.
            if (progress.stored(owner, word.id) != expected) reject(SyncError.CONFLICT)

            val proposed = change.updated.entity()
            val updated = if (expected == null) proposed else {
                val stamp = revision(expected.meta.updatedAt, proposed.meta.updatedAt)
                    ?: reject(SyncError.CONFLICT)
                proposed.copy(meta = proposed.meta.copy(updatedAt = stamp))
            }
            db.reviewHistoryDao().insert(owner, h.entity())
            if (expected == null) {
                progress.insert(owner, updated)
            } else if (progress.updateIfCurrent(owner, expected, updated) != 1) {
                reject(SyncError.CONFLICT)
            }
            receipt(owner, h) ?: reject(StorageError.WRITE)
        }
    }

    suspend fun initializeAccount(
        owner: UUID,
        user: UserEntity,
        profile: UserProfileEntity,
        settings: UserSettingsEntity,
    ): AppResult<Unit> = atomic {
        ownerMatches(user.id == owner && profile.userId == owner && settings.userId == owner)
        for (meta in listOf(user.meta, profile.meta, settings.meta)) {
            if (meta.deletedAt != null || meta.syncStatus != SyncStatus.PENDING) reject(SyncError.REJECTED)
        }
        // Missing active rows may be tombstones. ABORT on their PK preserves the deletion.
        if (db.userDao().getUser(owner) == null) db.userDao().insert(owner, user)
        if (db.userProfileDao().getProfile(owner) == null) db.userProfileDao().insert(owner, profile)
        if (db.userSettingsDao().getSettings(owner) == null) db.userSettingsDao().insert(owner, settings)
    }

    // Unlike an explicit user edit, catalog import never changes an existing row, even a tombstone.
    suspend fun importCatalog(owner: UUID, rows: List<WordEntity>): AppResult<Int> = atomic {
        if (db.userDao().getUser(owner) == null) reject(NoResult)
        val dao = db.wordDao()
        var count = 0
        for (row in rows) {
            ownerMatches(row.userId == owner)
            if (dao.catalogMatch(owner, row.id, row.language, row.translationLanguage, row.normalizedText)) continue
            dao.insert(owner, row)
            db.wordProgressDao().insert(owner, WordProgressEntity(owner, row.id, 0, 0, 0, null, meta = row.meta))
            count++
        }
        count
    }

    suspend fun saveWord(owner: UUID, row: WordEntity, at: java.time.Instant = row.meta.updatedAt): AppResult<WordSave> {
        val words = db.wordDao()
        return atomic(onConstraint = {
            val duplicate = words.findDuplicate(owner, row)
            if (duplicate != null && duplicate != row.id) WordSave.DUPLICATE else reject(SyncError.CONFLICT)
        }) {
            ownerMatches(row.userId == owner)
            if (row.meta.deletedAt != null) reject(NoResult)
            if (row.meta.syncStatus != SyncStatus.PENDING) reject(SyncError.CONFLICT)
            if (db.userDao().getUser(owner) == null) reject(NoResult)
            val previous = words.getWord(owner, row.id)
            if (previous == null) {
                words.insert(owner, row)
                db.wordProgressDao().insert(owner, WordProgressEntity(
                    owner, row.id, 0, 0, 0, null, meta = row.meta,
                ))
                WordSave.INSERTED
            } else {
                if (previous.meta.syncStatus == SyncStatus.CONFLICT ||
                    row.meta.updatedAt != previous.meta.updatedAt || row.meta.createdAt != previous.meta.createdAt
                ) reject(SyncError.CONFLICT)
                if (row.copy(meta = previous.meta) == previous) return@atomic WordSave.DUPLICATE
                val stamp = revision(previous.meta.updatedAt, at) ?: reject(SyncError.CONFLICT)
                val edit = row.copy(meta = row.meta.copy(updatedAt = stamp))
                if (words.edit(owner, edit) != 1) reject(SyncError.CONFLICT)
                WordSave.UPDATED
            }
        }
    }
}
