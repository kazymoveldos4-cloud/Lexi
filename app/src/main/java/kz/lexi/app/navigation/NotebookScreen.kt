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
        (status==0 || (status==1 && it.pending) || (status==2 && it.status==MistakeStatus.Resolved)) &&
            (language.isEmpty() || language==it.last.language) && (type.isEmpty() || type==it.type.name) &&
            listOf(it.last.source,it.last.translation,it.last.expected).any { text -> text.contains(search.trim(),true) }
    }
    val rows = when(order) {
        1 -> filtered.sortedByDescending { it.last.time }
        2 -> filtered.sortedByDescending { it.count }
        else -> filtered
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(),contentPadding=PaddingValues(20.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(back) { Text("‹ Артқа") }
            LexiMascot(LocalCompanion.current.type,Modifier.size(76.dp))
            Text("Қателер дәптері",Modifier.semantics { heading() },style=LexiType.heading)
            Text("Қайталау қажет: "+state.pending.size+" · Түзетілген: "+state.resolved)
            Text("Қайталауға: "+state.pending.distinctBy { it.last.word }.size+" сөз")
            if (state.error != null) Text("Деректерді жүктеу мүмкін болмады")
            if (state.entries.isEmpty()) Text("Жарайсың! Қате жоқ.")
            LexiSearchBar(search,{search=it},"Сөз немесе аударма")
            ChooseLanguage(studyLanguage(language),all=true) { language=it?.code.orEmpty() }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf("Барлығы","Қайталау қажет","Түзетілген").forEachIndexed { i,label ->
                    LexiChip(label,status==i,{status=i})
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                LexiChip("Барлық жаттығулар",type.isEmpty(),{type=""})
                ExerciseType.entries.drop(1).forEach { mode -> LexiChip(mode.label,type==mode.name,{type=mode.name}) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf("Басымдық","Соңғы","Жиі").forEachIndexed { i,label -> LexiChip(label,order==i,{order=i}) }
            }
            val pending = rows.filter { it.pending }
            if (pending.isNotEmpty()) LexiPrimaryButton("Қателерді қайталау · "+pending.first().last.language,
                { train(pending) },enabled=!state.busy)
            if (rows.isEmpty() && state.entries.isNotEmpty()) Text("Сәйкес сөз табылмады")
        }
        items(rows,key={it.last.question.toString()}) { entry ->
            val fact = entry.last
            LexiCard(Modifier.fillMaxWidth()) {
                Text(fact.source+" · "+fact.translation,style=LexiType.button)
                Text(fact.language+" · "+entry.type.label+" · "+entry.difficulty.label)
                Text("Сенің жауабың: "+fact.input)
                Text("Күтілетін жауап: "+fact.expected)
                Text("Қате саны: "+entry.count+" · "+Instant.ofEpochMilli(fact.time).atZone(ZoneId.systemDefault()).toLocalDate())
                Text(if(fact.removed) "Сөз жойылған" else entry.status.label)
            }
        }
    }
}
