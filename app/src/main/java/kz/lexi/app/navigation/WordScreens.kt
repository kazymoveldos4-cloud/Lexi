package kz.lexi.app.navigation

import androidx.compose.foundation.layout.*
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
internal fun SearchScreen(vm: SearchViewModel) {
    val state by vm.state.collectUiState()
    Page(R.string.search) {
        ChooseLanguage(state.selectedLanguage) { it?.let { vm.onAction(SearchUiAction.SelectLanguage(it)) } }
        Field(R.string.word_text, state.query) { vm.onAction(SearchUiAction.QueryChanged(it)) }
        Action(R.string.search) { vm.onAction(SearchUiAction.Submit) }
        Loaded(state.results, { vm.onAction(SearchUiAction.Retry) }) { hits ->
            hits.forEach { entry ->
                var translation by remember(entry) { mutableStateOf(entry.translation.orEmpty()) }
                Text(entry.text, style = MaterialTheme.typography.titleLarge)
                entry.transcription?.let { Text(it) }
                entry.definition?.let { Text(it) }
                if (entry.definition == null && entry.transcription == null && entry.audioUrl == null)
                    Text(stringResource(R.string.translation_only))
                Field(R.string.translation, translation) { translation = it }
                Action(R.string.save) { vm.onAction(SearchUiAction.SaveWord(entry, translation)) }
            }
        }
        if (state.saving) CircularProgressIndicator()
        Saved(state.saved)
        Failure(state.saveError)
    }
}

@Composable
internal fun DictionaryScreen(vm: DictionaryViewModel, study: Language, search: () -> Unit, details: (UUID) -> Unit) {
    val state by vm.state.collectUiState()
    var text by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    var language by remember(study) { mutableStateOf(study) }
    Page(R.string.dictionary) {
        Action(R.string.search, search)
        Field(R.string.search, state.searchQuery) { vm.onAction(DictionaryUiAction.Search(it)) }
        ChooseLanguage(state.languageFilter, all = true) { vm.onAction(DictionaryUiAction.Filter(it)) }
        Text(stringResource(R.string.add_word))
        ChooseLanguage(language) { if (it != null) language = it }
        Field(R.string.word_text, text) { text = it }
        Field(R.string.translation, translation) { translation = it }
        Action(R.string.add_word) { vm.onAction(DictionaryUiAction.Add(text, translation, language)) }
        Saved(state.saved)
        Failure(state.deleteError)
        if (state.saving) CircularProgressIndicator()
        if (state.confirm != null) ConfirmRemove({ vm.onAction(DictionaryUiAction.Cancel) },
            { vm.onAction(DictionaryUiAction.Confirm) })
        Loaded(state.savedWords, { vm.onAction(DictionaryUiAction.Retry) }) { rows ->
            rows.forEach { row ->
                HorizontalDivider()
                TextButton(onClick = { details(row.id) }) { Text(row.text + " — " + row.translation) }
                TextButton(onClick = { vm.onAction(DictionaryUiAction.DeleteWord(row.id)) }) {
                    Text(stringResource(R.string.remove_word))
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
    Page(R.string.details) {
        Loaded(state.word, vm::retry) { row ->
            var text by remember(row) { mutableStateOf(row.text) }
            var translation by remember(row) { mutableStateOf(row.translation) }
            Field(R.string.word_text, text) { text = it }
            Field(R.string.translation, translation) { translation = it }
            row.transcription?.let { Text(it) }
            row.definition?.let { Text(it) }
            Text(stringResource(R.string.review_progress, state.progress?.masteryPercent ?: 0))
            state.progress?.nextReviewAt?.let {
                Text(stringResource(R.string.next_review, DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                    .format(it.atZone(ZoneId.systemDefault()))))
            }
            Action(R.string.save) { vm.edit(text, translation) }
            Action(R.string.remove_word) { confirm = true }
            if (confirm) ConfirmRemove({ confirm = false }) { confirm = false; vm.remove() }
        }
        Failure(state.error)
    }
}
