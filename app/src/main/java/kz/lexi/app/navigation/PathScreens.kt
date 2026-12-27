package kz.lexi.app.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.lexi.app.R
import kz.lexi.core.designsystem.*
import kz.lexi.feature.onboarding.ProficiencyLevel

@Composable
private fun VocabularyTopic.label() = stringArrayResource(R.array.path_topics)[ordinal]

@Composable
internal fun LearningLesson.title() = stringResource(R.string.path_lesson, topic.label(), level.name)

@Composable
private fun Feedback(vm: PathViewModel, state: PathState) {
    Failure(state.error, vm::refresh)
    state.added?.let { Text(stringResource(R.string.path_added, it),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    if (state.plan == null && state.error == null) LexiLoadingState()
}

@Composable
private fun WordLine(word: VocabularyEntry, plan: LearningPlan, save: (() -> Unit)? = null) {
    val saved = plan.records[word.id]
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(word.text, style = LexiType.button)
            Text(saved?.takeUnless { it.removed }?.translation ?: word.translation, style = LexiType.body)
            Text(word.level.name, style = LexiType.caption, color = Adaptive.supporting)
        }
        if (saved != null) {
            Text(stringResource(if (saved.removed) R.string.path_removed else R.string.path_saved),
                style = LexiType.caption)
        } else if (save != null) TextButton(onClick = save) { Text(stringResource(R.string.path_add)) }
    }
}

@Composable
internal fun DailyCards(vm: PathViewModel, open: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    Feedback(vm, state)
    val plan = state.plan ?: return
    val day = plan.day
    LexiBentoCard(Modifier.fillMaxWidth(), Adaptive.Lilac) {
        Text(stringResource(R.string.path_today), style = LexiType.button)
        Text(stringResource(R.string.path_budget, day.minutes, day.reviews, day.fresh))
        Text(stringResource(R.string.path_answered, day.answered), style = LexiType.label)
        plan.path.current?.let { lesson ->
            Text(lesson.title(), style = LexiType.heading)
            LexiPrimaryButton(stringResource(R.string.path_next), { open(lesson.id) })
        } ?: Text(stringResource(if (plan.path.total == 0) R.string.path_empty else R.string.path_complete))
    }
    day.word?.let { word ->
        LexiCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.path_day_word), style = LexiType.button)
            Text(stringResource(R.string.path_lesson, plan.language.localName(), word.topic.label()))
            WordLine(word, plan) { vm.add(listOf(word)) }
        }
    }
}

@Composable
internal fun PathScreen(vm: PathViewModel, open: (String) -> Unit, review: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val plan = state.plan
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Feedback(vm, state) }
        if (plan != null) {
            val path = plan.path
            item {
                LexiBentoCard(Modifier.fillMaxWidth(), Adaptive.Lilac) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.path_title, state.name),
                                Modifier.semantics { heading() }, style = LexiType.heading)
                            Text(stringResource(R.string.path_lesson, plan.language.localName(),
                                if (plan.level == ProficiencyLevel.Unknown) stringResource(R.string.path_unknown)
                                else plan.level.name))
                        }
                        LexiMascot(LocalCompanion.current.type, Modifier.size(90.dp))
                    }
                    val progress = stringResource(R.string.path_progress, path.completed, path.total)
                    Text(progress, style = LexiType.label)
                    LexiProgressBar(path.completed.toFloat() / path.total.coerceAtLeast(1), progress, track = Adaptive.panel)
                    Spacer(Modifier.height(12.dp))
                    path.current?.let { lesson ->
                        Text(lesson.title(), style = LexiType.button)
                        LexiPrimaryButton(stringResource(R.string.path_next), { open(lesson.id) })
                    } ?: Text(stringResource(if (path.total == 0) R.string.path_empty else R.string.path_complete))
                    TextButton(onClick = review) { Text(stringResource(R.string.path_review)) }
                }
            }
            item { Text(stringResource(R.string.path_coverage), style = LexiType.caption) }
            for (unit in path.units) {
                item { Text(unit.topic.label(), style = LexiType.heading) }
                items(unit.lessons, key = { it.id }) { lesson ->
                    val active = lesson == path.current
                    Surface(onClick = { open(lesson.id) }, enabled = active || lesson.status == LessonStatus.Completed,
                        shape = LexiShapes.large, color = if (active) Adaptive.selected else Adaptive.panel,
                        contentColor = Adaptive.text) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(lesson.title(), style = LexiType.button)
                            Text(stringArrayResource(R.array.path_status)[lesson.status.ordinal], style = LexiType.label)
                            Text(stringResource(R.string.path_done, lesson.progress.answered, lesson.progress.total))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LessonDetailsScreen(vm: PathViewModel, id: String, back: () -> Unit, start: (Learning) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    OnceResumed(state.launch) { state.launch?.let { vm.consumed(); start(it) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(back) { Text(stringResource(R.string.path_back)) }
        Feedback(vm, state)
        val plan = state.plan ?: return@Column
        val lesson = plan.path.lessons.find { it.id == id }
        if (lesson == null || lesson.status in listOf(LessonStatus.Locked, LessonStatus.Excluded)) {
            Text(stringResource(R.string.path_empty))
            return@Column
        }
        Text(lesson.title(), style = LexiType.heading)
        val progress = lesson.progress
        Text(stringResource(R.string.path_minutes, progress.total))
        LexiProgressCard(stringResource(R.string.path_done, progress.answered, progress.total),
            progress.answered.toFloat() / progress.total)
        LexiCard { lesson.words.forEach { WordLine(it, plan) } }
        Text(stringResource(R.string.path_rule), style = LexiType.caption)
        var mode by rememberSaveable { mutableStateOf(ExerciseType.Flashcards) }
        if (lesson == plan.path.current) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExerciseType.entries.forEach { item -> LexiChip(item.label, mode == item, { mode = item }) }
            }
        }
        if (lesson == plan.path.current) LexiPrimaryButton(stringResource(R.string.path_start),
            { vm.add(lesson.words, start = true, mode = mode) }, enabled = !state.busy)
        else Text(stringArrayResource(R.array.path_status)[lesson.status.ordinal])
    }
}

@Composable
internal fun TopicLibrary(vm: PathViewModel, initial: VocabularyTopic? = null, query: String = "", back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf(query) }
    var level by rememberSaveable { mutableStateOf<ProficiencyLevel?>(null) }
    var selected by rememberSaveable { mutableStateOf<VocabularyTopic?>(initial) }
    var confirm by remember { mutableStateOf<List<VocabularyEntry>>(emptyList()) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        TextButton(back) { Text(stringResource(R.string.path_mine)) }
        Feedback(vm, state)
        val plan = state.plan ?: return@Column
        val labels = stringArrayResource(R.array.path_topics)
        val matches = plan.path.units.associate { unit ->
            unit.topic to unit.lessons.flatMap { it.words }.filter {
                (level == null || it.level == level) && listOf(it.text, it.translation, labels[it.topic.ordinal])
                    .any { value -> value.contains(search.trim(), ignoreCase = true) }
            }
        }.filterValues { it.isNotEmpty() }
        LazyColumn(Modifier.fillMaxWidth().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(stringResource(R.string.path_topics_title), style = LexiType.heading)
                ChooseLanguage(plan.language) { confirm = emptyList(); vm.language(it) }
                LexiSearchBar(search, { search = it }, stringResource(R.string.path_filter))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LexiChip(stringResource(R.string.path_all), level == null, { level = null })
                    ProficiencyLevel.entries.take(3).forEach { tier ->
                        LexiChip(tier.name, level == tier, { level = tier })
                    }
                }
            }
            if (matches.isEmpty()) item { LexiEmptyState(stringResource(R.string.path_empty)) }
            for ((topic, words) in matches.entries.sortedBy { it.key != initial }) {
                item(topic.name) {
                    val expanded = selected == topic || search.isNotBlank()
                    Surface(onClick = { selected = if (selected == topic) null else topic },
                        shape = LexiShapes.card, color = if (expanded) Adaptive.selected else Adaptive.panel,
                        contentColor = Adaptive.text) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(topic.label(), style = LexiType.button)
                            Text(stringResource(R.string.path_count, words.size))
                        }
                    }
                }
                if (selected == topic || search.isNotBlank()) {
                    val available = words.filterNot { it.id in plan.records }
                    if (available.isNotEmpty()) item {
                        LexiSecondaryButton(stringResource(R.string.path_bulk), { confirm = available }, enabled = !state.busy)
                    }
                    items(words, key = { it.id }) { word ->
                        LexiCard { WordLine(word, plan) { vm.add(listOf(word)) } }
                    }
                }
            }
        }
        if (confirm.isNotEmpty()) LexiDialog({ confirm = emptyList() },
            title = { Text(stringResource(R.string.path_confirm, confirm.size)) },
            confirmButton = { TextButton({ vm.add(confirm); confirm = emptyList() }) { Text(stringResource(R.string.path_add)) } },
            dismissButton = { TextButton({ confirm = emptyList() }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
internal fun WithPath(vm: PathViewModel, content: @Composable (LearningPlan) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    if (state.plan == null || state.error != null) Feedback(vm, state)
    else state.plan?.let { content(it) }
}
