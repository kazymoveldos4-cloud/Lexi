package kz.lexi.data.repository.sync

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.AppResult
import kz.lexi.core.model.*
import kz.lexi.data.network.remote.*

/** Cloud operations used by synchronization. Revisions always come from the server. */
interface CloudRecords {
    suspend fun profile(owner: UUID): AppResult<RemoteRow<UserProfile>?>
    suspend fun ensure(value: UserProfile): AppResult<RemoteRow<UserProfile>>
    suspend fun update(value: UserProfile, expected: Long): AppResult<RemoteRow<UserProfile>>
    suspend fun settings(owner: UUID): AppResult<RemoteRow<UserSettings>?>
    suspend fun ensure(value: UserSettings): AppResult<RemoteRow<UserSettings>>
    suspend fun update(value: UserSettings, expected: Long): AppResult<RemoteRow<UserSettings>>
    suspend fun word(owner: UUID, id: UUID): AppResult<RemoteRow<Word>?>
    suspend fun create(word: Word): AppResult<RemoteRow<Word>>
    suspend fun update(word: Word, expected: Long): AppResult<RemoteRow<Word>>
    suspend fun delete(owner: UUID, id: UUID, expected: Long, at: Instant): AppResult<RemoteRow<Word>>
    suspend fun session(owner: UUID, id: UUID): AppResult<RemoteRow<LearningSession>?>
    suspend fun create(session: LearningSession): AppResult<RemoteRow<LearningSession>>
    suspend fun finish(owner: UUID, id: UUID, at: Instant): AppResult<RemoteRow<LearningSession>>
    suspend fun progress(owner: UUID, word: UUID): AppResult<RemoteRow<WordProgress>?>
    suspend fun event(owner: UUID, id: UUID): AppResult<RemoteRow<ReviewHistory>?>
    suspend fun commit(event: ReviewHistory, expected: Long): AppResult<ReviewReceipt>
    suspend fun changes(cursor: RemoteCursor, limit: Int): AppResult<ChangeBatch>
}

class RestCloud(
    private val users: UserRemoteSource,
    private val preferences: SettingsRemoteSource,
    private val words: WordRemoteSource,
    private val sessions: SessionRemoteSource,
    private val answers: ProgressRemoteSource,
    private val reviews: ReviewRemoteSource,
    private val feed: RemoteChanges,
) : CloudRecords {
    override suspend fun profile(owner: UUID) = users.own(owner)
    override suspend fun ensure(value: UserProfile) = users.ensure(value)
    override suspend fun update(value: UserProfile, expected: Long) = users.update(value, expected)
    override suspend fun settings(owner: UUID) = preferences.own(owner)
    override suspend fun ensure(value: UserSettings) = preferences.ensure(value)
    override suspend fun update(value: UserSettings, expected: Long) = preferences.update(value, expected)
    override suspend fun word(owner: UUID, id: UUID) = words.get(owner, id)
    override suspend fun create(word: Word) = words.create(word)
    override suspend fun update(word: Word, expected: Long) = words.update(word, expected)
    override suspend fun delete(owner: UUID, id: UUID, expected: Long, at: Instant) =
        words.softDelete(owner, id, expected, at)
    override suspend fun session(owner: UUID, id: UUID) = sessions.get(owner, id)
    override suspend fun create(session: LearningSession) = sessions.create(session)
    override suspend fun finish(owner: UUID, id: UUID, at: Instant) = sessions.finish(owner, id, at)
    override suspend fun progress(owner: UUID, word: UUID) = answers.get(owner, word)
    override suspend fun event(owner: UUID, id: UUID) = reviews.event(owner, id)
    override suspend fun commit(event: ReviewHistory, expected: Long) = reviews.commit(event, expected)
    override suspend fun changes(cursor: RemoteCursor, limit: Int) = feed.pull(cursor, limit)
}
