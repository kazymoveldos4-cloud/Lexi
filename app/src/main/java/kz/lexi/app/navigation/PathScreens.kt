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
import androidx.compose.ui.graphics.Color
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
internal fun PathScreen(vm: PathViewModel, open: (String) -> Unit, back: () -> Unit) {
    WithPath(vm) { PathContent(it, back, open) }
}

@Composable
internal fun PathContent(plan: LearningPlan, back: () -> Unit, open: (String) -> Unit) {
    val path = plan.path
    val fraction by androidx.compose.animation.core.animateFloatAsState(
        path.completed.toFloat() / path.total.coerceAtLeast(1), label = "lesson progress")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("header") {
            LibraryHeader("Оқу жолы", back)
            Spacer(Modifier.height(10.dp))
            val level = if (plan.level == ProficiencyLevel.Unknown) stringResource(R.string.path_unknown) else plan.level.name
            Text("${plan.language.localName()} · $level", color = Adaptive.supporting, style = LexiType.label)
        }
        item("goal") {
            Panel(84) {
                Text("${path.completed} / ${path.total} сабақ", style = LexiType.section)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = libraryAccent, trackColor = Adaptive.text.copy(alpha = .1f), drawStopIndicator = {})
            }
        }
        itemsIndexed(path.lessons, key = { _, lesson -> lesson.id }) { i, lesson ->
            val done = lesson.status == LessonStatus.Completed
            val active = path.current == lesson
            val label = when {
                active -> "Жалғастыру"
                done -> "Аяқталды"
                lesson.status == LessonStatus.Excluded -> stringResource(R.string.path_removed)
                else -> "Құлыптаулы"
            }
            Panel(79, Modifier.animateItem().semantics { if (!done && !active) disabled() },
                click = if (active || done) ({ open(lesson.id) }) else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).background(if (active) libraryAccent else Adaptive.text.copy(alpha = .09f),
                        androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                        Text(if (done) "✓" else (i + 1).toString(), style = LexiType.section,
                            color = when { done -> Color(0xFF159B58); active -> Color.White; else -> Adaptive.supporting })
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(lesson.title(), style = LexiType.button)
                        Text(label, style = LexiType.label, color = if (active) libraryAccent else Adaptive.supporting)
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
    val plan = state.plan
    val lesson = plan?.path?.lessons?.find { it.id == id }
    when {
        plan == null -> Feedback(vm, state)
        lesson == null || lesson.status in listOf(LessonStatus.Locked, LessonStatus.Excluded) ->
            WordPage(back) { Text(stringResource(R.string.path_empty)) }
        else -> LessonPreview(plan, lesson, back, state.busy, { Failure(state.error, vm::refresh) }) {
            vm.add(lesson.words, start = true, mode = it)
        }
    }
}

@Composable
internal fun LessonPreview(plan: LearningPlan, lesson: LearningLesson, back: () -> Unit, busy: Boolean,
    feedback: @Composable () -> Unit, start: (ExerciseType) -> Unit) {
    var mode by rememberSaveable(lesson.id) { mutableStateOf(ExerciseType.Flashcards) }
    var menu by remember { mutableStateOf(false) }
    val available = lesson.words.filterNot { plan.records[it.id]?.removed == true }
    val fresh = available.count { it.id !in plan.records }
    val minutes = kotlin.math.ceil(available.size * 1.5).toInt().coerceAtLeast(1)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)) {
            item("title") {
                LibraryHeader(lesson.title(), back) {
                    if (plan.path.current == lesson) Box {
                        TextButton({ menu = true }, enabled = !busy) { Text(mode.label) }
                        DropdownMenu(menu, { menu = false }) {
                            ExerciseType.entries.forEach { option ->
                                DropdownMenuItem({ Text(option.label) }, { mode = option; menu = false })
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    LexiMascot(LocalCompanion.current.type, Modifier.size(172.dp))
                    Text("${plan.path.lessons.indexOf(lesson) + 1}-сабақ", style = LexiType.section)
                    Text("$fresh жаңа сөз · шамамен $minutes минут", style = LexiType.body, color = Adaptive.supporting)
                    feedback()
                }
            }
            items(available, key = { it.id }) { word ->
                Panel(66, radius = 18) {
                    Text(word.text, style = LexiType.button)
                    Text(plan.records[word.id]?.translation ?: word.translation, style = LexiType.body, color = Adaptive.supporting)
                }
            }
        }
        if (lesson == plan.path.current) LexiPrimaryButton(stringResource(R.string.path_start),
            { start(mode) }, Modifier.padding(vertical = 20.dp), enabled = !busy, loading = busy,
            fill = libraryAccent, foreground = Color.White)
        else Text(stringArrayResource(R.array.path_status)[lesson.status.ordinal], Modifier.padding(vertical = 16.dp))
    }
}

@Composable
internal fun TopicLibrary(vm: PathViewModel, initial: VocabularyTopic? = null, query: String = "", back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val plan = state.plan
    if (plan == null) { Feedback(vm,state); return }
    SpokenPage {
        TopicContent(plan, initial, query, state.busy, back, { vm.language(it) },
            { Feedback(vm,state) }, { vm.add(it) })
    }
}

@Composable
internal fun TopicContent(plan: LearningPlan, initial: VocabularyTopic?, query: String, busy: Boolean,
    back: () -> Unit, language: (kz.lexi.core.model.Language?) -> Unit,
    feedback: @Composable () -> Unit, add: (List<VocabularyEntry>) -> Unit) {
    var search by rememberSaveable { mutableStateOf(query) }
    var level by rememberSaveable { mutableStateOf<ProficiencyLevel?>(null) }
    var selected by rememberSaveable { mutableStateOf(initial) }
    var detail by rememberSaveable(plan.language) { mutableStateOf<String?>(null) }
    var confirm by remember(plan.language) { mutableStateOf<List<VocabularyEntry>>(emptyList()) }
    var filters by rememberSaveable { mutableStateOf(false) }
    val categories = rememberLazyListState()
    val rows = rememberLazyListState()
    val close: () -> Unit = {
        when {
            detail != null -> detail = null
            selected != initial -> selected = initial
            else -> back()
        }
    }
    androidx.activity.compose.BackHandler(detail != null || selected != initial, close)
    val entry = plan.path.lessons.flatMap { it.words }.find { it.id == detail }
    if (entry != null) {
        val record = plan.records[entry.id]
        LibraryDetail(close) {
            WordCard(entry.text, record?.takeUnless { it.removed }?.translation ?: entry.translation, plan.language)
            feedback()
            Spacer(Modifier.weight(1f))
            if (record == null) SaveWordButton(true, busy) { add(listOf(entry)) }
            else Text(stringResource(if (record.removed) R.string.path_removed else R.string.path_saved))
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        feedback()
        val labels = stringArrayResource(R.array.path_topics)
        val matches = plan.path.units.associate { unit ->
            unit.topic to unit.lessons.flatMap { it.words }.filter {
                (level == null || it.level == level) && listOf(it.text, it.translation, labels[it.topic.ordinal])
                    .any { value -> value.contains(search.trim(), ignoreCase = true) }
            }
        }.filterValues { it.isNotEmpty() }
        val topic = selected
        val words = if (topic == null) matches.values.flatten() else matches[topic].orEmpty()
        LazyColumn(Modifier.fillMaxWidth().imePadding(), state = if (topic == null) categories else rows,
            verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item {
                LibraryHeader(topic?.label() ?: stringResource(R.string.path_topics_title), close) {
                    TextButton({ filters = !filters }) { Text("Сүзгі") }
                }
                LibraryQuery(search) { search = it }
                if (filters) Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChooseLanguage(plan.language, select = language)
                    LexiChip(stringResource(R.string.path_all), level == null, { level = null })
                    ProficiencyLevel.entries.take(3).forEach { tier ->
                        LexiChip(tier.name, level == tier, { level = tier })
                    }
                }
                Text("${plan.language.localName()} · ${level?.name ?: "A1–B1"} · ${words.size} сөз",
                    modifier = Modifier.padding(top = 16.dp), style = LexiType.label, color = libraryAccent)
            }
            if (words.isEmpty()) item { LexiEmptyState(stringResource(R.string.path_empty)) }
            if (topic == null && search.isBlank()) {
                items(matches.keys.toList(), key = { it.name }) { category ->
                    Surface(onClick = { selected = category }, shape = LexiShapes.card,
                        color = Adaptive.panel, contentColor = Adaptive.text) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(category.label(), style = LexiType.button)
                            Text(stringResource(R.string.path_count, matches.getValue(category).size))
                        }
                    }
                }
            } else {
                items(words, key = { it.id }) { word ->
                    WordRow(word.text, plan.records[word.id]?.takeUnless { it.removed }?.translation ?: word.translation,
                        plan.language) { detail = word.id }
                }
                val available = words.filterNot { it.id in plan.records }
                if (topic != null && available.isNotEmpty()) item {
                    LexiSecondaryButton(stringResource(R.string.path_bulk), { confirm = available }, enabled = !busy)
                }
            }
        }
        if (confirm.isNotEmpty()) LexiDialog({ confirm = emptyList() },
            title = { Text(stringResource(R.string.path_confirm, confirm.size)) },
            confirmButton = { TextButton({ add(confirm); confirm = emptyList() }) { Text(stringResource(R.string.path_add)) } },
            dismissButton = { TextButton({ confirm = emptyList() }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
internal fun WithPath(vm: PathViewModel, content: @Composable (LearningPlan) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    if (state.plan == null || state.error != null) Feedback(vm, state)
    else state.plan?.let { content(it) }
}
