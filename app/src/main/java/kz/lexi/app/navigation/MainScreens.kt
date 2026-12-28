package kz.lexi.app.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kz.lexi.app.R
import kz.lexi.core.designsystem.*
import kz.lexi.feature.home.HomeUiState

@Composable internal fun MainColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
        .padding(top = 14.dp, bottom = 18.dp), content = content)
}

@Composable internal fun MainTitle(title: String, icon: Int? = null, label: String = "", click: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = LexiType.display.copy(fontSize = 32.sp))
        if (icon != null) IconButton(click, Modifier.size(48.dp).background(Adaptive.panel, CircleShape)) {
            Icon(painterResource(icon), label, tint = if (icon == R.drawable.main_mistakes)
                LocalCompanion.current.type.accent else Adaptive.text)
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable internal fun Panel(
    height: Int, modifier: Modifier = Modifier, radius: Int = 20, color: Color = Adaptive.panel,
    click: (() -> Unit)? = null, align: Arrangement.Vertical = Arrangement.Center, content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(radius.dp), color = color,
        contentColor = if (color == Adaptive.panel) Adaptive.text else Color.White) {
        Column((if (click == null) Modifier else Modifier.clickable(onClick = click))
            .heightIn(min = height.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = align, content = content)
    }
}

@Composable private fun Section(text: String) {
    Text(text, Modifier.padding(top = 22.dp, bottom = 12.dp).semantics { heading() },
        style = LexiType.section.copy(fontSize = 22.sp))
}

@Composable private fun TileGrid(labels: List<String>, icons: List<Int>, library: Boolean, click: (Int) -> Unit) {
    labels.indices.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            row.forEach { i ->
                Panel(if (library) 92 else 132, Modifier.weight(1f).fillMaxHeight(),
                    if (library) 18 else 20, click = { click(i) },
                    align = if (library) Arrangement.Center else Arrangement.Top) {
                    if (!library) Spacer(Modifier.height(6.dp))
                    Icon(painterResource(icons[i]), null, Modifier.size(if (library) 28.dp else 32.dp),
                        tint = LocalCompanion.current.type.accent)
                    Spacer(Modifier.height(if (library) 6.dp else 12.dp))
                    Text(labels[i], style = if (library) LexiType.label else LexiType.button.copy(fontSize = 16.sp))
                }
            }
        }
        Spacer(Modifier.height(if (library) 12.dp else 14.dp))
    }
}

@Composable internal fun PathPanel(plan: LearningPlan, home: Boolean, path: () -> Unit, lesson: (String) -> Unit) {
    val current = plan.path.current
    val next = { if (current != null) lesson(current.id) else path() }
    Panel(if (home) 154 else 104, color = LocalCompanion.current.type.accent, click = path) {
        Text("Оқу жолы", style = LexiType.label)
        Spacer(Modifier.height(6.dp))
        Text(if (current == null) stringResource(if (plan.path.total == 0) R.string.path_empty else R.string.path_complete)
            else current.title(), style = LexiType.heading.copy(fontSize = 23.sp))
        if (home && current != null) {
            val fresh = current.words.count { it.id !in plan.records }
            Text("${plan.path.lessons.indexOf(current) + 1}-сабақ · $fresh жаңа сөз", style = LexiType.body)
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().heightIn(min = if (home) 44.dp else 32.dp).clickable(onClick = next),
            contentAlignment = if (home) Alignment.Center else Alignment.CenterStart) {
            Text(if (current != null) "Жалғастыру" else "Оқу жолы", if (home)
                Modifier.fillMaxWidth().background(Color.White, CircleShape).padding(vertical = 8.dp) else Modifier,
                color = if (home) Color(0xFF15171C) else Color.White, textAlign = if (home) TextAlign.Center else TextAlign.Start,
                style = LexiType.label)
        }
    }
}

@Composable internal fun MainHome(state: HomeUiState, plan: LearningPlan, path: () -> Unit,
    lesson: (String) -> Unit, review: () -> Unit, picker: () -> Unit, dayWord: (VocabularyEntry) -> Unit = {}, voice: @Composable (VocabularyEntry) -> Unit) {
    val type = LocalCompanion.current.type
    MainColumn {
        Box(Modifier.fillMaxWidth()) {
            Text("lexi.", style = LexiType.display)
            LexiMascot(type, Modifier.align(Alignment.TopCenter).size(128.dp), onTap = picker)
        }
        Text(plan.language.localName() + " · " + if (plan.level.name == "Unknown") stringResource(R.string.path_unknown)
            else plan.level.name, Modifier.align(Alignment.CenterHorizontally), style = LexiType.label, color = type.accent)
        Spacer(Modifier.height(16.dp))
        Panel(88) {
            val goal = state.dailyGoal
            val answered = state.dailyStats?.reviewCount ?: plan.day.answered
            Row {
                Text("Күндік мақсат", Modifier.weight(1f), style = LexiType.label)
                Text("$answered / ${goal ?: "—"} сөз", style = LexiType.label, color = type.accent)
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { (answered.toFloat() / (goal ?: 1).coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(9.dp), color = type.accent,
                trackColor = Adaptive.text.copy(alpha = .1f), drawStopIndicator = {})
            Spacer(Modifier.height(4.dp))
            Text("${plan.day.minutes} минут · күн сайын", style = LexiType.caption, color = Adaptive.supporting)
        }
        Spacer(Modifier.height(14.dp))
        PathPanel(plan, true, path, lesson)
        plan.day.word?.let { word ->
            Section("Бүгінгі сөз")
            Panel(68, click = { dayWord(word) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(word.text, Modifier.weight(1f), style = LexiType.heading.copy(fontSize = 23.sp))
                    voice(word)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Panel(68, click = review) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Сөздерді қайталау", style = LexiType.button)
                    Text("Қайталауға дайын сөздер · ${state.dueWordsCount ?: "—"}", style = LexiType.caption, color = Adaptive.supporting)
                }
                Text("›", style = LexiType.heading, color = type.accent)
            }
        }
    }
}

@Composable internal fun LibraryMain(count: Long?, search: () -> Unit, saved: () -> Unit, topics: (VocabularyTopic?) -> Unit) {
    val categories = listOf(VocabularyTopic.Technology, VocabularyTopic.Travel, VocabularyTopic.Daily,
        VocabularyTopic.Education, VocabularyTopic.Work, VocabularyTopic.Culture)
    MainColumn {
        MainTitle("Кітапхана")
        Panel(54, radius = 18, click = search) { Text("⌕  Сөз іздеу", style = LexiType.input, color = Adaptive.supporting) }
        Spacer(Modifier.height(16.dp))
        Panel(80, radius = 18, color = LocalCompanion.current.type.accent, click = saved) {
            Text("Сақталған сөздер", style = LexiType.section)
            Text("${count ?: "—"} сөз", style = LexiType.body)
        }
        Section("Тақырыптар")
        val labels = stringArrayResource(R.array.path_topics)
        TileGrid(categories.map { labels[it.ordinal] }, listOf(R.drawable.main_tech, R.drawable.main_travel,
            R.drawable.main_daily, R.drawable.main_education, R.drawable.main_work, R.drawable.main_culture), true) {
            topics(categories[it])
        }
        Spacer(Modifier.height(14.dp))
        Panel(62, radius = 18, click = { topics(null) }) {
            Row { Text("Барлық сөздер", Modifier.weight(1f), style = LexiType.button)
                Text("›", style = LexiType.section, color = LocalCompanion.current.type.accent) }
        }
    }
}

@Composable internal fun StudyMain(plan: LearningPlan, path: () -> Unit, lesson: (String) -> Unit,
    notebook: () -> Unit, start: (ExerciseType) -> Unit) {
    val modes = listOf(ExerciseType.Flashcards, ExerciseType.Writing, ExerciseType.Listening,
        ExerciseType.Dictation, ExerciseType.Quiz, ExerciseType.Blank)
    MainColumn {
        MainTitle("Оқу", R.drawable.main_mistakes, "Қателер дәптері", notebook)
        PathPanel(plan, false, path, lesson)
        Section("Жаттығулар")
        TileGrid(modes.map { it.label }, listOf(R.drawable.main_cards, R.drawable.main_writing,
            R.drawable.main_listening, R.drawable.main_dictation, R.drawable.main_quiz, R.drawable.main_blank), false) {
            start(modes[it])
        }
    }
}

@Composable internal fun ProfileMain(name: String, personal: () -> Unit, plan: () -> Unit, picker: () -> Unit,
    notifications: () -> Unit, logout: () -> Unit, appearance: () -> Unit = picker) {
    val type = LocalCompanion.current.type
    var confirm by rememberSaveable { mutableStateOf(false) }
    val actions = listOf(personal, plan, picker, appearance, notifications, { confirm = true })
    val icons = listOf(R.drawable.main_person, R.drawable.main_plan, R.drawable.main_companion,
        R.drawable.main_theme, R.drawable.main_bell, R.drawable.main_logout)
    MainColumn {
        MainTitle("Профиль")
        LexiMascot(type, Modifier.align(Alignment.CenterHorizontally).size(140.dp), onTap = picker)
        Text(name, Modifier.align(Alignment.CenterHorizontally), style = LexiType.heading)
        Text(type.name, Modifier.align(Alignment.CenterHorizontally), color = type.accent, style = LexiType.label)
        Spacer(Modifier.height(18.dp))
        listOf("Жеке мәліметтер", "Оқу параметрлері", "Серігіңді өзгерту", "Көрініс",
            "Хабарландырулар", "Аккаунттан шығу").forEachIndexed { i, label ->
            val color = if (i == 5) Color(0xFFD94B50) else type.accent
            Panel(58, click = actions[i]) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(icons[i]), null, tint = color)
                    Text(label, Modifier.weight(1f).padding(horizontal = 12.dp),
                        style = LexiType.button.copy(fontSize = 16.sp), color = if (i == 5) color else Adaptive.text)
                    Text("›", color = color, style = LexiType.section)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Аккаунттан шығу керек пе?") },
        confirmButton = { TextButton({ confirm = false; logout() }) { Text("Шығу") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Бас тарту") } })
}
