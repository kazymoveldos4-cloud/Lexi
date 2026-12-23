package kz.lexi.data.repository

import java.time.Instant
import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.network.remote.*
import kz.lexi.domain.repository.LearningRepository
import kz.lexi.domain.repository.ReviewWrite

class OfflineLearningRepository internal constructor(
    private val scope: RepositoryScope,
    private val queue: suspend (UUID, Language, Instant) -> AppResult<List<Word>>,
    private val fresh: suspend (UUID, Language) -> AppResult<List<Word>>,
    private val state: suspend (UUID, UUID) -> AppResult<WordProgress?>,
    private val open: suspend (UUID, LearningSession) -> AppResult<LearningSession>,
    private val current: suspend (UUID) -> AppResult<LearningSession?>,
    private val past: suspend (UUID, Language?) -> AppResult<List<LearningSession>>,
    private val find: suspend (UUID, UUID) -> AppResult<LearningSession>,
    private val close: suspend (UUID, UUID, Instant) -> AppResult<LearningSession>,
    private val answers: suspend (UUID, UUID) -> AppResult<List<ReviewHistory>>,
    private val receipt: suspend (UUID, UUID) -> AppResult<ReviewHistory?>,
    private val commit: suspend (UUID, ReviewWrite) -> AppResult<ReviewHistory>,
    private val remoteProgress: suspend (UUID, UUID) -> AppResult<RemoteRow<WordProgress>?>,
    private val remoteSession: suspend (UUID, UUID) -> AppResult<RemoteRow<LearningSession>?>,
    private val remoteEvent: suspend (UUID, UUID) -> AppResult<RemoteRow<ReviewHistory>?>,
) : LearningRepository {
    constructor(
        scope: RepositoryScope, local: LocalStorage, writes: LocalWrites,
        progress: ProgressRemoteSource, sessions: SessionRemoteSource, reviews: ReviewRemoteSource,
    ) : this(scope, local::due, local::newWords, local::progress, local::start, local::active,
        local::completed, local::session, local::finish, local::history, local::event,
        writes::commitReview, progress::get, sessions::get, reviews::event)

    override suspend fun due(userId: UUID, language: Language, at: Instant) =
        scope.read(userId) { queue(it, language, at) }

    override suspend fun newWords(userId: UUID, language: Language) =
        scope.read(userId) { fresh(it, language) }

    override suspend fun progress(userId: UUID, wordId: UUID) =
        scope.read(userId) { state(it, wordId) }

    override suspend fun start(session: LearningSession) = scope.edit(session.userId) { open(it, session) }

    override suspend fun active(userId: UUID) = scope.read(userId, current)

    override suspend fun completed(userId: UUID, language: Language?) =
        scope.read(userId) { past(it, language) }

    override suspend fun session(userId: UUID, sessionId: UUID) =
        scope.read(userId) { find(it, sessionId) }

    override suspend fun finish(userId: UUID, sessionId: UUID, at: Instant) =
        scope.edit(userId) { close(it, sessionId, at) }

    override suspend fun history(userId: UUID, sessionId: UUID) =
        scope.read(userId) { answers(it, sessionId) }

    override suspend fun event(userId: UUID, eventId: UUID) =
        scope.read(userId) { receipt(it, eventId) }

    // Room checks the event UUID before the session and the complete progress snapshot.
    override suspend fun commitReview(write: ReviewWrite) = scope.edit(write.history.userId) { owner ->
        if (write.updated.userId != owner || (write.expected != null && write.expected?.userId != owner)) {
            AppResult.Failure(AuthenticationError.FORBIDDEN)
        } else commit(owner, write)
    }

    override suspend fun fetchRemoteProgress(userId: UUID, wordId: UUID) =
        scope.snapshot(userId) { remoteProgress(it, wordId) }

    override suspend fun fetchRemoteSession(userId: UUID, sessionId: UUID) =
        scope.snapshot(userId) { remoteSession(it, sessionId) }

    override suspend fun fetchRemoteEvent(userId: UUID, eventId: UUID) =
        scope.snapshot(userId) { remoteEvent(it, eventId) }
}
