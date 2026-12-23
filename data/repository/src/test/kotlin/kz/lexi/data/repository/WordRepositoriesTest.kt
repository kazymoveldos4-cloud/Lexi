package kz.lexi.data.repository

import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.domain.SaveWordUseCase
import kz.lexi.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

class WordRepositoriesTest : RepositorySessionFixture() {
    private val kk = Language.KAZAKH
    private val en = Language.ENGLISH
    private val card = Word(UUID.randomUUID(), id, en, " Water ", " Су ", meta)
    private val rows = MutableStateFlow<List<Word>>(emptyList())
    private val words = OfflineWordRepository(scope,
        { owner, language, text ->
            check(owner == id)
            rows.map { list -> AppResult.Success(list.filter {
                (language == null || language == it.language) && it.translation.contains(text)
            }) }
        },
        { owner, key ->
            rows.value.find { it.id == key && it.userId == owner }?.let { AppResult.Success(it) }
                ?: AppResult.Failure(NoResult)
        },
        { owner, row ->
            check(row.userId == owner)
            val old = rows.value.singleOrNull()
            if (old != null && old.id != row.id) AppResult.Success(SaveOutcome.DUPLICATE)
            else {
                rows.value = listOf(row)
                AppResult.Success(if (old == null) SaveOutcome.INSERTED else SaveOutcome.UPDATED)
            }
        },
        { owner, key, stamp ->
            check(owner == id && key == card.id && stamp == at)
            rows.value = emptyList()
            AppResult.Success(Unit)
        },
        { _, _ -> AppResult.Failure(NetworkError.Offline) },
    )

    @Test fun sixPairsTrimUnicodeAndKeepPartialTranslation() = runBlocking {
        login()
        val repository = DefaultDictionaryRepository(scope) { text, source, target ->
            AppResult.Success(listOf(DictionaryEntry(text, source, target, "Су", null, null, null)))
        }
        val queries = listOf("Water", "agua", "Wässer", "eau", "İçmek", "물")
        assertEquals(6, Language.studyLanguages.size)
        Language.studyLanguages.zip(queries).forEach { (source, text) ->
            val result = repository.lookup("  $text  ", source, kk)
            assertEquals(AppResult.Success(listOf(DictionaryEntry(text, source, kk, "Су", null, null, null))), result)
        }
        assertTrue(rows.value.isEmpty())
    }

    @Test fun invalidInputNeverCallsNetwork() = runBlocking {
        login()
        val repo = DefaultDictionaryRepository(scope) { _, _, _ -> error("unexpected network") }
        for (result in listOf(repo.lookup(" ", en, kk), repo.lookup("word", kk, en),
            repo.lookup("word", en, Language.FRENCH))) {
            assertTrue((result as AppResult.Failure).error is ValidationError)
        }
    }

    @Test fun emptyOrFailedNetworkDoesNotChangeSavedWords() = runBlocking {
        login()
        words.save(id, card)
        val before = words.word(id, card.id)
        val empty = DefaultDictionaryRepository(scope) { _, _, _ -> AppResult.Success(emptyList()) }
        assertEquals(AppResult.Failure(NoResult), empty.lookup("other", en, kk))
        for (error in listOf(NetworkError.Timeout, NetworkError.Offline, NetworkError.RateLimited, NoResult)) {
            val repo = DefaultDictionaryRepository(scope) { _, _, _ -> AppResult.Failure(error) }
            assertEquals(AppResult.Failure(error), repo.lookup("other", en, kk))
        }
        assertEquals(AppResult.Failure(NetworkError.Offline), words.fetchRemoteWord(id, card.id))
        assertEquals(before, words.word(id, card.id))
    }

    @Test fun offlineManualSaveEditAndDelete() = runBlocking {
        login()
        offline = true
        manager.maintain()
        check(manager.active.value!!.offline)
        val save = SaveWordUseCase(words, ClockProvider { at.plusSeconds(30) })
        assertEquals(AppResult.Success(SaveOutcome.INSERTED), save(id, card))
        val stored = rows.value.single()
        assertEquals("Water", stored.text)
        assertEquals("Су", stored.translation)
        assertEquals(listOf(stored), words.observeWords(id, en, " Су ").first())
        assertTrue(words.observeWords(id, Language.FRENCH, "").first().isEmpty())
        assertEquals(AppResult.Success(SaveOutcome.DUPLICATE), save(id, card.copy(id = UUID.randomUUID())))
        val synced = stored.copy(meta = meta.copy(syncStatus = SyncStatus.SYNCED))
        assertEquals(AppResult.Success(SaveOutcome.UPDATED), save(id, synced.copy(translation = "Сулар")))
        assertEquals(stored.copy(translation = "Сулар"), rows.value.single())
        assertEquals(AppResult.Success(Unit), words.softDelete(id, card.id, at))
        assertEquals(AppResult.Failure(NoResult), words.word(id, card.id))
        assertEquals(AppResult.Failure(NoResult), words.save(id, card.copy(meta = meta.copy(deletedAt = at))))
    }

    @Test fun ownerSwitchClearsListAndRejectsPreviousCard() = runBlocking {
        login()
        words.save(id, card)
        val seen = withTimeout(3000) {
            words.observeWords(id, null, "").onEach { if (it.isNotEmpty()) login(other) }.toList()
        }
        assertEquals(listOf(rows.value, emptyList<Word>()), seen)
        assertEquals(AppResult.Failure(AuthenticationError.FORBIDDEN), words.save(other, card))
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), words.word(id, card.id))
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), words.softDelete(id, card.id, at))
        login()
        assertTrue(words.word(id, card.id) is AppResult.Success)
        elapsed = 86_400_000
        assertTrue(words.observeWords(id, null, "").first().isEmpty())
    }

    @Test fun staleSearchAfterNewLoginIsDiscarded() = runBlocking {
        login()
        val repo = DefaultDictionaryRepository(scope) { text, source, target ->
            login(other)
            AppResult.Success(listOf(DictionaryEntry(text, source, target, "Су", null, null, null)))
        }
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), repo.lookup("water", en, kk))
        assertTrue(rows.value.isEmpty())
    }

    @Test fun logoutCancelsSearch() = runBlocking {
        login()
        val started = CompletableDeferred<Unit>()
        val repo = DefaultDictionaryRepository(scope) { _, _, _ -> started.complete(Unit); awaitCancellation() }
        val result = async { repo.lookup("water", en, kk) }
        withTimeout(3000) { started.await() }
        manager.signOut(id)
        assertEquals(AppResult.Failure(AuthenticationError.UNAUTHORIZED), withTimeout(3000) { result.await() })
    }

    @Test fun cancellationIsNotAnErrorResult() = runBlocking {
        login()
        val repo = DefaultDictionaryRepository(scope) { _, _, _ -> throw CancellationException() }
        assertTrue(runCatching { repo.lookup("water", en, kk) }.exceptionOrNull() is CancellationException)
    }
}
