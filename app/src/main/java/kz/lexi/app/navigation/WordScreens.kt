package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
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
    if (result != null) Text(stringResource(if (result == SaveOutcome.DUPLICATE) R.string.duplicate else R.string.saved))
}

@Composable
private fun ConfirmRemove(cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text(stringResource(R.string.remove_question)) },
        confirmButton = { Action(R.string.remove_word, confirm) }, dismissButton = { Action(R.string.cancel, cancel) })
}

@Composable
internal fun WordPage(back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s16),
        verticalArrangement = Arrangement.spacedBy(LexiSpace.s16)) {
        Text("lexi.", style = LexiType.heading)
        TextButton(onClick = back, contentPadding = PaddingValues(0.dp)) { Text("‹  Артқа", style = LexiType.button) }
        content()
    }
}

internal fun Language.localName() = when (this) {
    Language.ENGLISH -> "English"
    Language.SPANISH -> "Español"
    Language.GERMAN -> "Deutsch"
    Language.FRENCH -> "Français"
    Language.TURKISH -> "Türkçe"
    Language.KOREAN -> "한국어"
    Language.KAZAKH -> "Қазақша"
}

@Composable
internal fun SearchScreen(vm: SearchViewModel, back: () -> Unit, open: (Int) -> Unit) {
    val state by vm.state.collectUiState()
    SearchContent(state, vm::onAction, back, open)
}

@Composable
internal fun SearchContent(state: SearchUiState, send: (SearchUiAction) -> Unit, back: () -> Unit, open: (Int) -> Unit) {
    var languages by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    WordPage(back) {
        Text("Сөз іздеу", Modifier.semantics { heading() }, style = LexiType.heading)
        LexiTextField(state.query, { send(SearchUiAction.QueryChanged(it)) }, stringResource(R.string.word_text),
            trailing = if (state.query.isEmpty()) null else {
                { LexiIconButton("Іздеуді тазарту", { send(SearchUiAction.QueryChanged("")) }) { Text("×", style = LexiType.heading) } }
            })
        Box {
            TextButton(onClick = { languages = true }) {
                Text("${state.selectedLanguage?.localName().orEmpty()} → Қазақша", color = LexiColors.Muted)
            }
            DropdownMenu(languages, onDismissRequest = { languages = false }) {
                Language.studyLanguages.forEach { language ->
                    DropdownMenuItem({ Text(language.localName()) }, onClick = {
                        languages = false
                        send(SearchUiAction.SelectLanguage(language))
                    })
                }
            }
        }
        when (val result = state.results) {
            LoadState.Idle -> LexiPrimaryButton("Іздеу", {
                focus.clearFocus()
                send(SearchUiAction.Submit)
            }, enabled = state.query.isNotBlank())
            LoadState.Empty -> LexiEmptyState("Сөз табылмады. Басқа сөзді енгізіңіз.")
            is LoadState.Loading -> LexiLoadingState()
            is LoadState.Error -> LexiErrorState(stringResource(result.error.messageRes()), {
                send(SearchUiAction.Retry)
            })
            is LoadState.Success -> {
                val first = result.data.first()
                val appearance = remember(result) { Animatable(0f) }
                LaunchedEffect(appearance) { appearance.animateTo(1f, tween(LexiMotion.Micro)) }
                Box(Modifier.alpha(appearance.value)) {
                    SearchResultCard(first) { focus.clearFocus(); open(0) }
                }
            }
        }
    }
}

@Composable
internal fun LookupScreen(vm: SearchViewModel, index: Int, back: () -> Unit, dictionary: () -> Unit) {
    val state by vm.state.collectUiState()
    LookupContent(state, index, vm::onAction, back, dictionary)
}

@Composable
internal fun LookupContent(
    state: SearchUiState, index: Int, send: (SearchUiAction) -> Unit, back: () -> Unit, dictionary: () -> Unit,
) {
    val hits = (state.results as? LoadState.Success)?.data.orEmpty()
    val entry = hits.getOrNull(index)
    WordPage(back) {
        if (entry == null) {
            LexiEmptyState("Сөзді қайта іздеңіз.")
            return@WordPage
        }
        var translation by remember(entry) { mutableStateOf(entry.translation.orEmpty()) }
        var edit by remember(entry) { mutableStateOf(translation.isBlank()) }
        WordHero(entry.text, translation, entry.transcription ?: hits.firstNotNullOfOrNull { it.transcription }, entry.definition)
        if (!entry.translation.isNullOrBlank() && hits.all { it.definition.isNullOrBlank() && it.transcription.isNullOrBlank() }) {
            Text(stringResource(R.string.translation_only))
        }
        hits.mapNotNull { it.definition }.distinct().filter { it != entry.definition }.forEach {
            LexiCard(Modifier.fillMaxWidth()) { Text(it) }
        }
        if (state.saved != null) {
            Saved(state.saved)
            LexiPrimaryButton("Сөздікке өту", dictionary)
        } else {
            if (edit) LexiTextField(translation, { translation = it }, stringResource(R.string.translation), enabled = !state.saving)
            else TextButton(onClick = { edit = true }, enabled = !state.saving) { Text("Аударманы өзгерту") }
            Failure(state.saveError)
            LexiPrimaryButton("Сөздікке сақтау", {
                send(SearchUiAction.SaveWord(entry, translation))
            }, enabled = translation.isNotBlank(), loading = state.saving)
        }
    }
}

@Composable
internal fun DictionaryScreen(vm: DictionaryViewModel, study: Language, search: () -> Unit, details: (UUID) -> Unit) {
    val state by vm.state.collectUiState()
    DictionaryContent(state, study, search, details, vm::onAction, vm::clearOutcome, vm::mastery)
}

@Composable
internal fun DictionaryContent(
    state: DictionaryUiState, study: Language, search: () -> Unit, details: (UUID) -> Unit,
    send: (DictionaryUiAction) -> Unit, clear: () -> Unit, mastery: suspend (UUID) -> Int?,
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
                LexiPrimaryButton("Сөздікке өту", ::close)
            } else LexiPrimaryButton("Сөздікке сақтау", {
                send(DictionaryUiAction.Add(text, translation, language))
            }, enabled = text.isNotBlank() && translation.isNotBlank(), loading = state.saving)
        }
        return
    }
    val list = rememberLazyListState()
    LaunchedEffect(state.searchQuery, state.languageFilter) { list.scrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize().imePadding(), state = list,
        contentPadding = PaddingValues(horizontal = LexiSpace.screen, vertical = LexiSpace.s16),
        verticalArrangement = Arrangement.spacedBy(LexiSpace.s12),
    ) {
        item("header") {
            Text("lexi.", style = LexiType.heading)
            Spacer(Modifier.height(LexiSpace.s24))
            Text("Менің сөздігім", Modifier.semantics { heading() }, style = LexiType.heading)
            if (state.offline) Text("Офлайн режим", style = LexiType.label)
        }
        item("counts") {
            state.summary?.let { VocabularySummary(it.total, it.due) }
            Failure(state.summaryError, retry)
        }
        item("actions") {
            Surface(onClick = search, shape = LexiShapes.card, color = LexiColors.panel) {
                Text("Сөз іздеу  +", Modifier.fillMaxWidth().padding(LexiSpace.s16), style = LexiType.button)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { clear(); manual = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.add_word)) }
                TextButton(onClick = { filters = !filters }, modifier = Modifier.weight(1f)) {
                    Text(if (filters) "Жабу" else "Сүзгі")
                }
            }
            if (filters || state.searchQuery.isNotEmpty() || state.languageFilter != null) {
                LexiTextField(state.searchQuery, { send(DictionaryUiAction.Search(it)) }, "Сөздіктен іздеу")
                ChooseLanguage(state.languageFilter, all = true) { send(DictionaryUiAction.Filter(it)) }
            }
        }
        when (val rows = state.savedWords) {
            is LoadState.Loading, LoadState.Idle -> item { LexiLoadingState() }
            is LoadState.Error -> item { LexiErrorState(stringResource(rows.error.messageRes()), retry) }
            LoadState.Empty -> item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    LexiCharacterBadge(Sticker.Pencil, size = 92.dp)
                    LexiEmptyState(if (state.searchQuery.isBlank() && state.languageFilter == null)
                        "Сөздік бос. Алғашқы сөзіңізді қосыңыз." else "Сүзгіге сәйкес сөз табылмады.")
                }
            }
            is LoadState.Success -> itemsIndexed(rows.data, key = { _, word -> word.id.toString() }) { index, word ->
                val progress by produceState<Int?>(null, word) { value = mastery(word.id) }
                Box(Modifier.animateItem(fadeInSpec = tween(LexiMotion.Micro))) {
                    WordTile(word, index, progress) { details(word.id) }
                }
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
    WordPage(back) {
        Loaded(state.word, vm::retry) { row ->
            var text by remember(row) { mutableStateOf(row.text) }
            var translation by remember(row) { mutableStateOf(row.translation) }
            var editing by remember(row) { mutableStateOf(false) }
            WordHero(row.text, row.translation, row.transcription, row.definition)
            state.progress?.let { Text(stringResource(R.string.review_progress, it.masteryPercent)) }
            state.progress?.nextReviewAt?.let {
                Text(stringResource(R.string.next_review, DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                    .format(it.atZone(ZoneId.systemDefault()))))
            }
            if (editing) {
                LexiTextField(text, { text = it }, stringResource(R.string.word_text), enabled = !state.busy)
                LexiTextField(translation, { translation = it }, stringResource(R.string.translation), enabled = !state.busy)
                LexiPrimaryButton("Сақтау", { vm.edit(text, translation) },
                    enabled = text.isNotBlank() && translation.isNotBlank() &&
                        (text.trim() != row.text || translation.trim() != row.translation), loading = state.busy)
            } else LexiPrimaryButton("Өзгерту", { editing = true })
            LexiSecondaryButton(stringResource(R.string.remove_word), { confirm = true }, enabled = !state.busy)
            if (confirm) ConfirmRemove({ confirm = false }) { confirm = false; vm.remove() }
        }
        Failure(state.error)
    }
}
