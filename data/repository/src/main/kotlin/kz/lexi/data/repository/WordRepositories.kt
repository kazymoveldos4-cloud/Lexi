package kz.lexi.data.repository

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.network.remote.RemoteRow
import kz.lexi.data.network.remote.WordRemoteSource
import kz.lexi.domain.repository.*

class DefaultDictionaryRepository internal constructor(
    private val scope: RepositoryScope,
    private val search: suspend (String, Language, Language) -> AppResult<List<DictionaryEntry>>,
) : DictionaryRepository {
    constructor(scope: RepositoryScope, source: DictionaryRemoteSource) : this(scope, source::lookup)

    override suspend fun lookup(query: String, language: Language, target: Language): AppResult<List<DictionaryEntry>> {
        val text = query.trim()
        if (text.isEmpty()) return AppResult.Failure(ValidationError("query", ValidationError.Reason.REQUIRED))
        if (language !in Language.studyLanguages || target != Language.KAZAKH) {
            return AppResult.Failure(ValidationError("language", ValidationError.Reason.INVALID_FORMAT))
        }
        val key = scope.activeKey() ?: return AppResult.Failure(AuthenticationError.UNAUTHORIZED)
        return scope.run(key) {
            when (val result = search(text, language, target)) {
                is AppResult.Failure -> result
                is AppResult.Success -> if (result.value.isEmpty()) AppResult.Failure(NoResult) else result
            }
        }
    }
}

class OfflineWordRepository internal constructor(
    private val scope: RepositoryScope,
    private val observe: (UUID, Language?, String) -> Flow<AppResult<List<Word>>>,
    private val load: suspend (UUID, UUID) -> AppResult<Word>,
    private val persist: suspend (UUID, Word) -> AppResult<SaveOutcome>,
    private val delete: suspend (UUID, UUID, Instant) -> AppResult<Unit>,
    private val fetch: suspend (UUID, UUID) -> AppResult<RemoteRow<Word>?>,
) : WordRepository {
    constructor(scope: RepositoryScope, local: LocalStorage, writes: LocalWrites, remote: WordRemoteSource, clock: ClockProvider) :
        this(scope, local::observeWords, local::word, { owner, word -> writes.saveWord(owner, word, clock.now()) },
            local::softDelete, remote::get)

    override fun observeWords(userId: UUID, language: Language?, query: String): Flow<List<Word>> = flow {
        val key = scope.capture(userId)
        if (key == null) {
            emit(emptyList())
            return@flow
        }
        scope.observe(key) { observe(it, language, query.trim()) }.collect { result ->
            when (result) {
                is AppResult.Success -> emit(result.value)
                is AppResult.Failure -> if (result.error is AuthenticationError) emit(emptyList())
                    else throw WordObservationException(result.error)
            }
        }
    }

    override suspend fun word(userId: UUID, wordId: UUID) = scope.read(userId) { load(it, wordId) }

    override suspend fun fetchRemoteWord(userId: UUID, wordId: UUID) =
        scope.snapshot(userId) { fetch(it, wordId) }

    override suspend fun save(userId: UUID, word: Word) = scope.edit(userId) { owner ->
        when {
            word.userId != owner -> AppResult.Failure(AuthenticationError.FORBIDDEN)
            word.meta.deletedAt != null -> AppResult.Failure(NoResult)
            word.meta.syncStatus == SyncStatus.CONFLICT -> AppResult.Failure(SyncError.CONFLICT)
            else -> persist(owner, word.copy(
                text = word.text.trim(), translation = word.translation.trim(),
                meta = word.meta.copy(syncStatus = SyncStatus.PENDING),
            ))
        }
    }

    override suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant) =
        scope.edit(userId) { delete(it, wordId, at) }
}
