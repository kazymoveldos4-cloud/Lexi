package kz.lexi.data.database.local

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.database.mapper.model

enum class RecordKind { USER, USER_PROFILE, USER_SETTINGS, WORD, WORD_PROGRESS, LEARNING_SESSION, REVIEW_HISTORY }

sealed interface SyncRow {
    data class UserRow(val value: User) : SyncRow
    data class UserProfileRow(val value: UserProfile) : SyncRow
    data class UserSettingsRow(val value: UserSettings) : SyncRow
    data class WordRow(val value: Word) : SyncRow
    data class WordProgressRow(val value: WordProgress) : SyncRow
    data class LearningSessionRow(val value: LearningSession) : SyncRow
    data class ReviewHistoryRow(val value: ReviewHistory) : SyncRow
}

class LocalSync internal constructor(private val db: LexiDatabase) {
    suspend fun batch(owner: UUID, kind: RecordKind, status: SyncStatus, limit: Int): AppResult<List<SyncRow>> {
        if (limit !in 1..100 || status == SyncStatus.SYNCED) return AppResult.Failure(SyncError.REJECTED)
        val isPending = status == SyncStatus.PENDING
        return guarded {
            val rows = when (kind) {
                RecordKind.USER -> db.userDao().run {
                    listOfNotNull(if (isPending) pending(owner) else conflicts(owner))
                }.map { SyncRow.UserRow(it.model()) }
                RecordKind.USER_PROFILE -> db.userProfileDao().run {
                    listOfNotNull(if (isPending) pending(owner) else conflicts(owner))
                }.map { SyncRow.UserProfileRow(it.model()) }
                RecordKind.USER_SETTINGS -> db.userSettingsDao().run {
                    listOfNotNull(if (isPending) pending(owner) else conflicts(owner))
                }.map { SyncRow.UserSettingsRow(it.model()) }
                RecordKind.WORD -> db.wordDao().run {
                    if (isPending) pending(owner, limit) else conflicts(owner, limit)
                }.map { SyncRow.WordRow(it.model()) }
                RecordKind.WORD_PROGRESS -> db.wordProgressDao().run {
                    if (isPending) pending(owner, limit) else conflicts(owner, limit)
                }.map { SyncRow.WordProgressRow(it.model()) }
                RecordKind.LEARNING_SESSION -> db.learningSessionDao().run {
                    if (isPending) pending(owner, limit) else conflicts(owner, limit)
                }.map { SyncRow.LearningSessionRow(it.model()) }
                RecordKind.REVIEW_HISTORY -> db.reviewHistoryDao().run {
                    if (isPending) pending(owner, limit) else conflicts(owner, limit)
                }.map { SyncRow.ReviewHistoryRow(it.model()) }
            }
            AppResult.Success(rows)
        }
    }

    suspend fun acknowledge(
        owner: UUID,
        kind: RecordKind,
        id: UUID,
        expectedAt: Instant,
        conflict: Boolean,
    ): AppResult<Unit> = guarded(false) {
        if (kind in setOf(RecordKind.USER, RecordKind.USER_PROFILE, RecordKind.USER_SETTINGS) && id != owner) {
            return@guarded AppResult.Failure(AuthenticationError.FORBIDDEN)
        }
        affected(when (kind) {
            RecordKind.USER -> db.userDao().acknowledge(owner, expectedAt, conflict)
            RecordKind.USER_PROFILE -> db.userProfileDao().acknowledge(owner, expectedAt, conflict)
            RecordKind.USER_SETTINGS -> db.userSettingsDao().acknowledge(owner, expectedAt, conflict)
            RecordKind.WORD -> db.wordDao().acknowledge(owner, id, expectedAt, conflict)
            RecordKind.WORD_PROGRESS -> db.wordProgressDao().acknowledge(owner, id, expectedAt, conflict)
            RecordKind.LEARNING_SESSION -> db.learningSessionDao().acknowledge(owner, id, expectedAt, conflict)
            RecordKind.REVIEW_HISTORY -> db.reviewHistoryDao().acknowledge(owner, id, expectedAt, conflict)
        })
    }
}
