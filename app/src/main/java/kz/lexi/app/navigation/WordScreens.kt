package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kz.lexi.core.designsystem.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kz.lexi.app.R
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.repository.SaveOutcome
import kz.lexi.feature.dictionary.*
import kz.lexi.feature.learning.*
import kz.lexi.feature.profile.*
import kz.lexi.feature.search.*
import kz.lexi.feature.statistics.*

@Composable
internal fun Failure(error: AppError?, retry: (() -> Unit)? = null) {
    if (error == null) return
    Text(stringResource(error.messageRes()), color = MaterialTheme.colorScheme.error)
    if (retry != null) Action(R.string.try_again, retry)
}

@Composable
internal fun <T> Loaded(value: LoadState<T>, retry: () -> Unit, content: @Composable (T) -> Unit) {
    when (value) {
        LoadState.Idle -> Unit
        LoadState.Empty -> Text(stringResource(R.string.empty_list))
        is LoadState.Loading -> CircularProgressIndicator()
        is LoadState.Error -> Failure(value.error, retry)
        is LoadState.Success -> content(value.data)
    }
}

@Composable
internal fun Field(label: Int, value: String, update: (String) -> Unit) {
    OutlinedTextField(value, update, label = { Text(stringResource(label)) }, singleLine = true)
}

@Composable
internal fun ChooseLanguage(
    current: Language?, all: Boolean = false, target: Boolean = false, select: (Language?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(stringResource(current?.let { labels.getValue(it) } ?: R.string.all_languages))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (all) DropdownMenuItem(text = { Text(stringResource(R.string.all_languages)) },
                onClick = { open = false; select(null) })
            (if (target) Language.entries else Language.studyLanguages).forEach { lang ->
                DropdownMenuItem(text = { Text(stringResource(labels.getValue(lang))) },
                    onClick = { open = false; select(lang) })
            }
        }
    }
}

@Composable
private fun Saved(result: SaveOutcome?) {
    if (result != null) LexiSnackbar(stringResource(if (result == SaveOutcome.DUPLICATE) R.string.duplicate else R.string.saved))
}

@Composable
private fun ConfirmRemove(cancel: () -> Unit, confirm: () -> Unit) {
    kz.lexi.core.designsystem.LexiDialog(onDismissRequest = cancel, title = { Text(stringResource(R.string.remove_question)) },
        confirmButton = { Action(R.string.remove_word, confirm) }, dismissButton = { Action(R.string.cancel, cancel) })
}

@Composable
internal fun WordPage(back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s16),
        verticalArrangement = Arrangement.spacedBy(LexiSpace.s16)) {
        Text(stringResource(R.string.v4_word_screens_brand), style = LexiType.heading)
        TextButton(onClick = back, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.v4_word_screens_back), style = LexiType.button) }
        content()
    }
}

@Composable
internal fun Language.localName() = when (this) {
    Language.ENGLISH -> stringResource(R.string.v4_word_screens_en)
    Language.SPANISH -> stringResource(R.string.v4_word_screens_es)
    Language.GERMAN -> stringResource(R.string.v4_word_screens_de)
    Language.FRENCH -> stringResource(R.string.v4_word_screens_fr)
    Language.TURKISH -> stringResource(R.string.v4_word_screens_tr)
    Language.KOREAN -> stringResource(R.string.v4_word_screens_ko)
    Language.KAZAKH -> stringResource(R.string.v4_word_screens_kk)
}

@Composable
internal fun SearchScreen(vm: SearchViewModel, back: () -> Unit, open: (Int) -> Unit) {
    val state by vm.state.collectUiState()
    SpokenPage { SearchContent(state, vm::onAction, back, open) }
}

@Composable
internal fun SearchContent(state: SearchUiState, send: (SearchUiAction) -> Unit, back: () -> Unit, open: (Int) -> Unit) {
    val focus = LocalFocusManager.current
    val language = state.selectedLanguage ?: Language.ENGLISH
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("header") { LibraryHeader("Іздеу", back) }
        item("query") { LibraryQuery(state.query) { send(SearchUiAction.QueryChanged(it)) } }
        item("language") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Іздеу нәтижелері", Modifier.weight(1f), style = LexiType.label, color = libraryAccent)
                ChooseLanguage(language) { it?.let { send(SearchUiAction.SelectLanguage(it)) } }
            }
        }
        when (val result = state.results) {
            LoadState.Idle -> if (state.query.isNotBlank()) item { LexiLoadingState() }
            LoadState.Empty -> item { LexiEmptyState(stringResource(R.string.v4_word_screens_none)) }
            is LoadState.Loading -> item { LexiLoadingState() }
            is LoadState.Error -> item { LexiErrorState(stringResource(result.error.messageRes()), { send(SearchUiAction.Retry) }) }
            is LoadState.Success -> {
                val rows = result.data.withIndex().distinctBy { it.value.language to it.value.text.lowercase() }
                items(rows, key = { "${it.value.language.code}:${it.value.text}" }) { (index, entry) ->
                    WordRow(entry.text, entry.translation, entry.language, entry.audioUrl) {
                        focus.clearFocus()
                        open(index)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LookupScreen(vm: SearchViewModel, index: Int, back: () -> Unit, dictionary: () -> Unit) {
    val state by vm.state.collectUiState()
    val entry = (state.results as? LoadState.Success)?.data?.getOrNull(index)
    val stored by remember(vm, entry) { vm.isSaved(entry) }.collectAsStateWithLifecycle(false)
    SpokenPage { LookupContent(state, index, vm::onAction, back, dictionary, stored) }
}

@Composable
internal fun LookupContent(
    state: SearchUiState, index: Int, send: (SearchUiAction) -> Unit, back: () -> Unit, dictionary: () -> Unit,
    stored: Boolean = false,
) {
    val hits = (state.results as? LoadState.Success)?.data.orEmpty()
    val entry = hits.getOrNull(index)
    LibraryDetail(back) {
        if (entry == null) {
            if (state.results is LoadState.Loading) LexiLoadingState()
            else LexiEmptyState(stringResource(R.string.v4_word_screens_retry))
            return@LibraryDetail
        }
        val senses = hits.filter { it.language == entry.language && it.text.equals(entry.text, true) }
        var translation by remember(entry) { mutableStateOf(entry.translation.orEmpty()) }
        var edit by remember(entry) { mutableStateOf(translation.isBlank()) }
        WordCard(entry.text, translation, entry.language, senses.firstNotNullOfOrNull { it.transcription },
            entry.partOfSpeech, senses.firstNotNullOfOrNull { it.example }, entry.definition,
            senses.firstNotNullOfOrNull { it.audioUrl })
        if (stored || state.saved != null) {
            if (state.saved != null) Saved(state.saved)
            else Text(stringResource(R.string.saved), style = LexiType.label)
            LexiPrimaryButton(stringResource(R.string.v4_word_screens_dictionary), dictionary)
        } else {
            if (edit) LexiTextField(translation, { translation = it }, stringResource(R.string.translation), enabled = !state.saving)
            else TextButton({ edit = true }, enabled = !state.saving) { Text(stringResource(R.string.v4_word_screens_edit_translation)) }
            Failure(state.saveError)
            Spacer(Modifier.weight(1f))
            SaveWordButton(translation.isNotBlank(), state.saving) { send(SearchUiAction.SaveWord(entry, translation)) }
        }
    }
}

@Composable
internal fun DictionaryScreen(vm: DictionaryViewModel, study: Language, search: () -> Unit,
                              details: (UUID) -> Unit, back: () -> Unit, topics: () -> Unit) {
    val state by vm.state.collectUiState()
    SpokenPage { DictionaryContent(state, study, search, details, vm::onAction, vm::clearOutcome, vm::mastery, topics, back) }
}

@Composable
internal fun DictionaryContent(
    state: DictionaryUiState, study: Language, search: () -> Unit, details: (UUID) -> Unit,
    send: (DictionaryUiAction) -> Unit, clear: () -> Unit, mastery: suspend (UUID) -> Int?, topics: (() -> Unit)? = null, back: () -> Unit = {},
) {
    var manual by remember { mutableStateOf(false) }
    var filters by remember { mutableStateOf(false) }
    val retry = { send(DictionaryUiAction.Retry) }
    if (manual) {
        fun close() { manual = false; clear() }
        androidx.activity.compose.BackHandler { if (!state.saving) close() }
        WordPage({ if (!state.saving) close() }) {
            var text by remember { mutableStateOf("") }
            var translation by remember { mutableStateOf("") }
            var language by remember(study) { mutableStateOf(study) }
            Text(stringResource(R.string.add_word), Modifier.semantics { heading() }, style = LexiType.heading)
            ChooseLanguage(language) { if (it != null) language = it }
            LexiTextField(text, { text = it; clear() }, stringResource(R.string.word_text), enabled = !state.saving)
            LexiTextField(translation, { translation = it; clear() }, stringResource(R.string.translation), enabled = !state.saving)
            Failure(state.deleteError)
            Saved(state.saved)
            if (state.saved == SaveOutcome.INSERTED) {
                LexiPrimaryButton(stringResource(R.string.v4_word_screens_dictionary), ::close)
            } else LexiPrimaryButton(stringResource(R.string.v4_word_screens_save_word), {
                send(DictionaryUiAction.Add(text, translation, language))
            }, enabled = text.isNotBlank() && translation.isNotBlank(), loading = state.saving)
        }
        return
    }
    val list = key(state.searchQuery, state.languageFilter) { rememberLazyListState() }
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("header") {
            LibraryHeader("Сақталған сөздер", back) {
                IconButton({ filters = !filters }, Modifier.semantics { contentDescription = "Сүзгілер" }) {
                    Text("⋯", style = LexiType.section)
                }
                IconButton({ clear(); manual = true }, Modifier.semantics { contentDescription = "Сөз қосу" }) {
                    Text("+", style = LexiType.heading)
                }
            }
        }
        item("query") {
            LibraryQuery(state.searchQuery) { send(DictionaryUiAction.Search(it)) }
            if (filters || state.languageFilter != null) {
                ChooseLanguage(state.languageFilter, all = true) { send(DictionaryUiAction.Filter(it)) }
                TextButton(search) { Text("Сөз іздеу") }
                if (topics != null) TextButton(topics) { Text("Тақырыптар") }
            }
        }
        item("counts") {
            val count = (state.savedWords as? LoadState.Success)?.data?.size
            Text("${count ?: if (state.savedWords == LoadState.Empty) 0 else "—"} сөз",
                Modifier.padding(top = 8.dp), style = LexiType.label, color = libraryAccent)
            if (state.offline) Text(stringResource(R.string.v4_word_screens_offline), style = LexiType.label)
            Failure(state.summaryError, retry)
        }
        when (val rows = state.savedWords) {
            is LoadState.Loading, LoadState.Idle -> item { LexiLoadingState() }
            is LoadState.Error -> item { LexiErrorState(stringResource(rows.error.messageRes()), retry) }
            LoadState.Empty -> item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    LexiMascot(LocalCompanion.current.type, Modifier.size(72.dp), active = false, onTap = null)
                    LexiEmptyState(if (state.searchQuery.isBlank() && state.languageFilter == null)
                        stringResource(R.string.v4_word_screens_empty) else stringResource(R.string.v4_word_screens_filtered))
                }
            }
            is LoadState.Success -> itemsIndexed(rows.data, key = { _, word -> word.id.toString() }) { index, word ->
                WordRow(word.text, word.translation, word.language, word.audioUrl) { details(word.id) }
            }
        }
    }
}

@Composable
internal fun OnceResumed(key: Any?, block: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(block)
    LaunchedEffect(owner, key) {
        if (key != null) {
            var sent = false
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (!sent) {
                    sent = true
                    current()
                }
            }
        }
    }
}

@Composable
internal fun DetailsScreen(vm: WordDetailsViewModel, back: () -> Unit) {
    val state by vm.state.collectUiState()
    var confirm by remember { mutableStateOf(false) }
    OnceResumed(state.deleted.takeIf { it }, back)
    SpokenPage { LibraryDetail(back) {
        Loaded(state.word, vm::retry) { row ->
            var text by remember(row) { mutableStateOf(row.text) }
            var translation by remember(row) { mutableStateOf(row.translation) }
            var editing by remember(row) { mutableStateOf(false) }
            WordCard(row.text, row.translation, row.language, row.transcription, definition = row.definition, audio = row.audioUrl)
            state.progress?.let { Text(stringResource(R.string.review_progress, it.masteryPercent)) }
            state.progress?.nextReviewAt?.let {
                Text(stringResource(R.string.next_review, DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                    .format(it.atZone(ZoneId.systemDefault()))))
            }
            if (editing) {
                LexiTextField(text, { text = it }, stringResource(R.string.word_text), enabled = !state.busy)
                LexiTextField(translation, { translation = it }, stringResource(R.string.translation), enabled = !state.busy)
                LexiPrimaryButton(stringResource(R.string.v4_word_screens_save), { vm.edit(text, translation) },
                    enabled = text.isNotBlank() && translation.isNotBlank() &&
                        (text.trim() != row.text || translation.trim() != row.translation), loading = state.busy)
            } else LexiPrimaryButton(stringResource(R.string.v4_word_screens_edit), { editing = true })
            LexiSecondaryButton(stringResource(R.string.remove_word), { confirm = true }, enabled = !state.busy)
            if (confirm) ConfirmRemove({ confirm = false }) { confirm = false; vm.remove() }
        }
        Failure(state.error)
    }
}
}
