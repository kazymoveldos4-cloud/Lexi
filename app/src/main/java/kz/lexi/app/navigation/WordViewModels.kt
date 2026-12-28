package kz.lexi.app.navigation

import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import kz.lexi.feature.search.*
import kz.lexi.feature.dictionary.*

private fun newWord(
    owner: UUID, text: String, translation: String, language: Language,
    clock: ClockProvider, ids: IdGenerator, entry: DictionaryEntry? = null,
): Word {
    if (text.isBlank() || translation.isBlank() || language !in Language.studyLanguages) invalidField("word")
    val now = clock.now()
    return Word(ids.nextId(), owner, language, text.trim(), translation.trim(), RecordMeta(now, now),
        definition = entry?.definition, transcription = entry?.transcription, audioUrl = entry?.audioUrl)
}

internal class SearchViewModel(
    session: ScreenSession, dictionary: DictionaryRepository, private val words: WordRepository,
    private val clock: ClockProvider, private val ids: IdGenerator,
    study: Language = Language.ENGLISH,
) : AccountViewModel<SearchUiState>(session, SearchUiState(selectedLanguage = study)) {
    private var debounce: Job? = null
    private val lookup = SearchDictionaryUseCase(dictionary)
    private val save = SaveWordUseCase(words, clock)
    private data class Key(val owner: UUID, val epoch: UUID, val query: String, val language: Language)
    private val request = LatestRequest<Key, List<DictionaryEntry>>(work, { it.isEmpty() }) {
        try { lookup(it.query, it.language) } catch (e: Exception) { AppResult.Failure(e.problem()) }
    }

    init {
        work.launch { request.state.collect { result -> change { it.copy(results = result) } } }
    }

    fun isSaved(entry: DictionaryEntry?): Flow<Boolean> {
        if (entry == null) return flowOf(false)
        return words.observeWords(owner, entry.language, entry.text).map { rows ->
            session.valid() && rows.any { it.userId == owner && it.language == entry.language &&
                it.meta.deletedAt == null && it.text.equals(entry.text, true) }
        }.catch { emit(false) }
    }

    fun clearOutcome() = change { it.copy(saved = null, saveError = null) }

    fun onAction(action: SearchUiAction) {
        val old = state.value
        if (!session.valid() || old.saving) return
        when (action) {
            is SearchUiAction.QueryChanged, is SearchUiAction.SelectLanguage -> {
                val text = (action as? SearchUiAction.QueryChanged)?.query ?: old.query
                val language = (action as? SearchUiAction.SelectLanguage)?.language ?: old.selectedLanguage
                if (language !in Language.studyLanguages) return
                if (text.trim() != old.query.trim() || language != old.selectedLanguage) {
                    debounce?.cancel()
                    request.clear()
                    if (text.isNotBlank()) debounce = work.launch {
                        delay(550)
                        onAction(SearchUiAction.Submit)
                    }
                    change { SearchUiState(text, language) }
                } else change { it.copy(query = text) }
            }
            SearchUiAction.Submit, SearchUiAction.Retry -> {
                debounce?.cancel()
                if (old.query.isBlank() || old.results is LoadState.Loading) return
                val language = old.selectedLanguage ?: return
                request.request(Key(owner, session.key.epoch, old.query.trim(), language), action == SearchUiAction.Retry)
            }
            is SearchUiAction.SaveWord -> {
                val hits = (request.state.value as? LoadState.Success)?.data ?: return
                if (action.entry !in hits) return
                change { it.copy(saving = true, saveError = null, saved = null) }
                task({ e -> change { it.copy(saving = false, saveError = e) } }) {
                    val word = newWord(owner, action.entry.text, action.translation, action.entry.language, clock, ids, action.entry)
                    val result = save(owner, word).get()
                    change { it.copy(saving = false, saved = result) }
                }
            }
        }
    }
}

internal class DictionaryViewModel(
    session: ScreenSession, words: WordRepository, private val clock: ClockProvider, private val ids: IdGenerator,
    private val stats: StatisticsRepository, private val learning: LearningRepository,
) : AccountViewModel<DictionaryUiState>(session, DictionaryUiState()) {
    private val observe = ObserveWordsUseCase(words)
    private val save = SaveWordUseCase(words, clock)
    private val delete = DeleteWordUseCase(words, clock)
    private var subscription: Job? = null
    private var totals: Job? = null
    init {
        reload()
        summary()
        work.launch {
            session.source.collect { account ->
                change { it.copy(offline = (account as? AuthState.Confirmed)?.offline == true) }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun summary() {
        totals?.cancel()
        totals = task({ error -> change { it.copy(summaryError = error) } }) {
            ticks(clock).flatMapLatest { stats.vocabulary(owner, it) }.collect { counts ->
                change { it.copy(summary = counts, summaryError = null) }
            }
        }
    }

    // Read only visible rows. Leaving the list cancels the caller's LaunchedEffect.
    suspend fun mastery(id: UUID): Int? {
        if (!session.valid()) return null
        val result = learning.progress(owner, id)
        return (result as? AppResult.Success)?.value?.takeIf {
            session.valid() && it.userId == owner && it.wordId == id
        }?.masteryPercent
    }

    fun clearOutcome() = change { it.copy(saved = null, deleteError = null) }

    private fun reload() {
        subscription?.cancel()
        val filter = state.value
        change { it.copy(savedWords = LoadState.Loading(null), confirm = null) }
        subscription = task({ e -> change { it.copy(savedWords = LoadState.Error(e, null)) } }) {
            observe(owner, filter.languageFilter, filter.searchQuery).collect { list ->
                currentCoroutineContext().ensureActive()
                change { it.copy(savedWords = if (list.isEmpty()) LoadState.Empty else LoadState.Success(list)) }
            }
        }
    }

    fun onAction(action: DictionaryUiAction) {
        val old = state.value
        if (old.saving) return
        when (action) {
            is DictionaryUiAction.Search -> { change { it.copy(searchQuery = action.query) }; reload() }
            is DictionaryUiAction.Filter -> { change { it.copy(languageFilter = action.language) }; reload() }
            DictionaryUiAction.Retry -> { reload(); summary() }
            DictionaryUiAction.Cancel -> change { it.copy(confirm = null) }
            is DictionaryUiAction.DeleteWord -> change { it.copy(confirm = action.wordId) }
            is DictionaryUiAction.Add, DictionaryUiAction.Confirm -> {
                if (action == DictionaryUiAction.Confirm && old.confirm == null) return
                change { it.copy(saving = true, saved = null, deleteError = null) }
                task({ e -> change { it.copy(saving = false, deleteError = e, confirm = null) } }) {
                    val outcome = if (action is DictionaryUiAction.Add) {
                        save(owner, newWord(owner, action.text, action.translation, action.language, clock, ids)).get()
                    } else {
                        delete(owner, checkNotNull(old.confirm)).get()
                        null
                    }
                    change { it.copy(saving = false, confirm = null, saved = outcome) }
                }
            }
        }
    }
}

internal data class DetailsState(
    val word: LoadState<Word> = LoadState.Loading(null), val progress: WordProgress? = null,
    val busy: Boolean = false, val deleted: Boolean = false, val error: AppError? = null,
) : UiState

internal class WordDetailsViewModel(
    session: ScreenSession, private val id: UUID?, private val words: WordRepository,
    private val learning: LearningRepository, clock: ClockProvider,
) : AccountViewModel<DetailsState>(session, DetailsState()) {
    constructor(session: ScreenSession, handle: SavedStateHandle, models: ScreenModels) :
        this(session, validId(handle.toRoute<WordDetails>().wordId), models.words, models.learning, models.clock)
    private val save = SaveWordUseCase(words, clock)
    private val delete = DeleteWordUseCase(words, clock)
    private var loading: Job? = null
    init { retry() }

    fun retry() {
        loading?.cancel()
        change { DetailsState() }
        loading = task({ e -> change { DetailsState(if (e == NoResult) LoadState.Empty else LoadState.Error(e, null)) } }) {
            val key = id ?: throw ActionFailure(NoResult)
            val row = words.word(owner, key).get()
            if (row.userId != owner || row.id != key || row.meta.deletedAt != null) throw ActionFailure(NoResult)
            val progress = learning.progress(owner, key).get()
            currentCoroutineContext().ensureActive()
            change { DetailsState(LoadState.Success(row), progress) }
        }
    }

    fun edit(text: String, translation: String) = mutate { word ->
        if (text.isBlank() || translation.isBlank()) invalidField("word")
        if (word.text == text.trim() && word.translation == translation.trim()) {
            change { it.copy(busy = false, error = null) }
            return@mutate
        }
        if (save(owner, word.copy(text = text, translation = translation)).get() == SaveOutcome.DUPLICATE)
            throw ActionFailure(SyncError.CONFLICT)
        retry()
    }

    fun remove() = mutate { word ->
        delete(owner, word.id).get()
        change { DetailsState(LoadState.Empty, deleted = true) }
    }

    private fun mutate(action: suspend (Word) -> Unit) {
        val row = (state.value.word as? LoadState.Success)?.data ?: return
        if (state.value.busy) return
        change { it.copy(busy = true, error = null) }
        task({ e -> change { it.copy(busy = false, error = e) } }) { action(row) }
    }
}
