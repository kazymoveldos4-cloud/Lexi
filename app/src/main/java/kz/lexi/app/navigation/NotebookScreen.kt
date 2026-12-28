package kz.lexi.app.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import kz.lexi.core.designsystem.*

@Composable
internal fun MistakeBento(vm: MistakeNotebookViewModel, stats: Boolean = false, open: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LexiCard(Modifier.fillMaxWidth()) {
        Text("Қателермен жұмыс",style=LexiType.button)
        if (stats) {
            Text("Өз бетіңше: "+state.correct+" / "+state.checked+" · "+state.percent)
            Text("Қате: "+(state.checked-state.correct)+" · Көмекпен: "+state.corrections)
            if (state.hardest.isNotEmpty()) Text(state.hardest.joinToString("   "))
        } else {
            val words = state.pending.filter { it.last.language == state.language }.map { it.last.source }.distinct().take(3)
            if (words.isNotEmpty()) Text(words.joinToString(" · "))
        }
        Text("Қайталау қажет: "+state.pending.size+" · Түзетілген: "+state.resolved)
        TextButton(open,Modifier.heightIn(min=48.dp)) { Text("Қателер дәптері") }
    }
}

@Composable
internal fun NotebookScreen(vm: MistakeNotebookViewModel, back: () -> Unit, start: (Learning) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    OnceResumed(state.launch) { state.launch?.let { vm.consumed(); start(it) } }
    NotebookContent(state,back,vm::train)
}

@Composable
internal fun NotebookContent(state: NotebookState, back: () -> Unit, train: (List<MistakeEntry>) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var language by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("") }
    val filtered = state.entries.filter {
        it.status == MistakeStatus.entries[status] &&
            (language.isEmpty() || language==it.last.language) && (type.isEmpty() || type==it.type.name) &&
            listOf(it.last.source,it.last.translation,it.last.expected).any { text -> text.contains(search.trim(),true) }
    }
    val rows = when(order) {
        1 -> filtered.sortedByDescending { it.last.time }
        2 -> filtered.sortedByDescending { it.count }
        else -> filtered
    }
    var extra by rememberSaveable { mutableStateOf(false) }
    val pending = rows.filter { it.pending }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal=24.dp)) {
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(vertical=16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                LibraryHeader("Қателер дәптері",back) {
                    TextButton({ extra = !extra }) { Text("Сүзгі") }
                }
                Spacer(Modifier.height(14.dp))
                Panel(104) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${state.pending.distinctBy { it.last.word }.size} сөз",style=LexiType.heading,color=libraryAccent)
                            Text("Қайталауды қажет етеді",style=LexiType.label,color=Adaptive.supporting)
                        }
                        LexiMascot(LocalCompanion.current.type,Modifier.size(80.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                LibraryQuery(search) { search=it }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("Белсенді","Жаттығылған","Меңгерілген").forEachIndexed { i,label ->
                        Surface(onClick={status=i},modifier=Modifier.weight(1f).semantics { selected=status==i },
                            shape=androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                            color=if(status==i) libraryAccent else Adaptive.panel,
                            contentColor=if(status==i) Color.White else Adaptive.text) {
                            Box(Modifier.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                                Text(label,style=LexiType.label.copy(fontSize=12.sp))
                            }
                        }
                    }
                }
                if (extra) {
                    ChooseLanguage(studyLanguage(language),all=true) { language=it?.code.orEmpty() }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        LexiChip("Барлық жаттығулар",type.isEmpty(),{type=""})
                        ExerciseType.entries.drop(1).forEach { mode -> LexiChip(mode.label,type==mode.name,{type=mode.name}) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Басымдық","Соңғы","Жиі").forEachIndexed { i,label -> LexiChip(label,order==i,{order=i}) }
                    }
                }
                when {
                    state.error != null -> Text("Деректерді жүктеу мүмкін болмады")
                    state.busy -> LexiLoadingState()
                    state.entries.isEmpty() -> Text("Жарайсың! Қате жоқ.")
                    rows.isEmpty() -> Text("Сәйкес сөз табылмады")
                }
            }
            items(rows,key={it.last.question.toString()}) { entry ->
                val fact = entry.last
                var expanded by rememberSaveable { mutableStateOf(false) }
                Panel(64,radius=16,click={expanded = !expanded}) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(fact.source,style=LexiType.button)
                            Text(fact.translation,style=LexiType.caption,color=Adaptive.supporting)
                        }
                        Text("${entry.count} қате",style=LexiType.label,color=Color(0xFFD94B50))
                    }
                    if (expanded) {
                        Text(fact.language+" · "+entry.type.label+" · "+entry.difficulty.label)
                        Text("Сенің жауабың: "+fact.input)
                        Text("Күтілетін жауап: "+fact.expected)
                        Text(Instant.ofEpochMilli(fact.time).atZone(ZoneId.systemDefault()).toLocalDate().toString())
                        Text(if(fact.removed) "Сөз жойылған" else entry.status.label)
                    }
                }
            }
        }
        if (pending.isNotEmpty()) LexiPrimaryButton("Қайталау", { train(pending) },
            Modifier.padding(vertical=16.dp),enabled=!state.busy,fill=libraryAccent,foreground=Color.White)
    }
}
