package kz.lexi.app.navigation

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kz.lexi.core.designsystem.*
import org.json.JSONArray

@Composable
internal fun ExerciseScreen(vm: ExerciseSessionViewModel, home: () -> Unit, study: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    ExerciseContent(ui, vm::answer, vm::next, vm::practiceMistakes, { vm.load() },home,study,vm::draft) { vm.played = it }
}

@Composable
internal fun ExerciseContent(ui: ExerciseUiState, answer: (java.util.UUID,Int,String) -> Unit,
    next: (java.util.UUID) -> Unit, practice: () -> Unit, reload: () -> Unit,
    home: () -> Unit, study: () -> Unit, draft: (java.util.UUID,String) -> Unit = { _,_ -> }, played: (java.util.UUID?) -> Unit = {}) {
    val s = ui.snapshot
    var exit by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (s?.session?.endedAt != null) home() else exit = true }
    if (exit) ExitLessonDialog({ exit = false }, home)
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton({ exit = true }) { Text("Шығу") }
        Failure(ui.error, reload)
        if (s == null) {
            if (ui.empty) Text("Қайталауға дайын сөз жоқ") else if (ui.error == null) LexiLoadingState()
            return@Column
        }
        val q = s.current
        val first = s.attempts.filter { it.ordinal == 0 }
        val actor = remember { MascotAnimationController() }
        LaunchedEffect(s.attempts.lastOrNull()?.id, q?.id) {
            if (q == null) actor.send(MascotEvent.Correct)
            else s.attempts.lastOrNull { it.questionId == q.id }?.let {
                actor.send(if (it.correct) MascotEvent.Correct else MascotEvent.Incorrect)
            }
        }
        LexiMascot(LocalCompanion.current.type,Modifier.size(80.dp),actor)
        if (q == null) {
            val correct = first.count { it.correct }
            Text("Сабақ аяқталды!", style = LexiType.heading)
            Text("Тапсырмалар: "+first.size+" · Дұрыс: "+correct+" · Қате: "+(first.size-correct))
            Text((100*correct/first.size.coerceAtLeast(1)).toString()+"% · "+ui.xp+" XP")
            Text("Ұзақтығы: "+((s.session.endedAt ?: s.session.startedAt)-s.session.startedAt)/1000+" с")
            first.filterNot { it.correct }.forEach { Text("Қайталау: "+it.expected) }
            if (correct < first.size) TextButton(practice) { Text("Қателерді қайталау · 0 XP") }
            LexiPrimaryButton("Оқуды жалғастыру",study)
            TextButton(home) { Text("Басты бетке") }
            return@Column
        }
        val mode = ExerciseType.valueOf(q.mode.substringBefore("/"))
        val attempts = s.attempts.filter { it.questionId == q.id }
        val last = attempts.lastOrNull()
        var retry by rememberSaveable(q.id.toString(),attempts.size) { mutableStateOf(false) }
        var input by rememberSaveable(q.id.toString(),attempts.size) { mutableStateOf(if (attempts.isEmpty()) q.draft else "") }
        LexiProgressBar(q.position.toFloat()/s.questions.size.coerceAtLeast(1),"Сабақ барысы")
        Text((q.position+1).toString()+" / "+s.questions.size+" · "+mode.label)
        Text("Дұрыс жауаптар қатары: "+first.takeLastWhile { it.correct }.size)
        if (mode == ExerciseType.Flashcards) {
            var revealed by rememberSaveable(q.id.toString()) { mutableStateOf(false) }
            LexiFlipCard(q.id,revealed || last != null,!ui.busy && last == null,{ revealed = !revealed },
                controls = { settled, flip ->
                    if (last != null) LexiPrimaryButton("Келесі",{ next(q.id) },enabled=!ui.busy)
                    else if (!revealed) LexiPrimaryButton("Жауабын көру",flip,enabled=settled)
                    else kz.lexi.core.model.ReviewRating.entries.zip(listOf("Қайта","Қиын","Жақсы","Оңай")).forEach { (rating,label) ->
                        OutlinedButton({ answer(q.id,0,rating.name) },enabled=settled && !ui.busy) { Text(label) }
                    }
                }) { back ->
                LexiCard(Modifier.fillMaxWidth().heightIn(min=180.dp)) {
                    Text(if(back) q.expected else q.prompt,style=LexiType.heading)
                }
            }
            return@Column
        }
        val audio = mode == ExerciseType.Listening || mode == ExerciseType.Dictation
        val available = if (audio) voiceButtons(s.session.language,if (mode == ExerciseType.Listening) q.prompt else q.expected,q.id,played) else false
        if (available == null) return@Column
        val instruction = when (mode) {
            ExerciseType.Quiz -> "Дұрыс аударманы таңда."
            ExerciseType.Listening -> if (available) "Тыңда және жауап бер." else "Дұрыс аударманы таңда."
            ExerciseType.Dictation -> if (available) "Естіген сөзіңді жаз." else "Аудармасын жаз."
            ExerciseType.Blank -> "Сөзді толық жаз."
            else -> "Аудармасын жаз."
        }
        Text(instruction,style=LexiType.button)
        if (!audio || !available) Text(if (mode == ExerciseType.Blank) q.mask+" · "+q.prompt else q.prompt,style=LexiType.heading)
        val choices = remember(q.id) { JSONArray(q.choices).let { a -> List(a.length()) { a.getString(it) } } }
        if (choices.isEmpty()) OutlinedTextField(input,{ input=it.take(500); if (last == null) draft(q.id,input) },label={Text("Жауап")},
            enabled=last==null || retry, modifier=Modifier.fillMaxWidth(),singleLine=true)
        choices.forEach { value ->
            val label = if (last != null && !retry && value == q.expected) "✓ "+value
                else if (last != null && !retry && value == last.input) "× "+value else value
            OutlinedButton({ answer(q.id,attempts.size,value) },enabled=(!ui.busy && (last==null || retry)),
                modifier=Modifier.fillMaxWidth(), colors=ButtonDefaults.outlinedButtonColors(
                    disabledContainerColor = when {
                        last == null || retry -> androidx.compose.ui.graphics.Color.Transparent
                        value == q.expected -> MaterialTheme.colorScheme.secondaryContainer
                        value == last.input -> MaterialTheme.colorScheme.errorContainer
                        else -> androidx.compose.ui.graphics.Color.Transparent
                    },
                    disabledContentColor = MaterialTheme.colorScheme.onSurface
                )) { Text(label) }
        }
        if (choices.isEmpty() && (last==null || retry)) LexiPrimaryButton("Жауапты тексеру",
            { answer(q.id,attempts.size,input) },enabled=!ui.busy && input.isNotBlank())
        if (last!=null && !retry) {
            Text(if(last.correct) "Жарайсың!" else "Күтілетін жауап: "+q.expected,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (!last.correct) TextButton({ retry=true; input="" }) { Text("Қайталап көр · 0 XP") }
            LexiPrimaryButton("Келесі",{ next(q.id) },enabled=!ui.busy)
        }
    }
}

@Composable
internal fun voiceButtons(language: String, word: String, question: java.util.UUID, played: (java.util.UUID?) -> Unit, compact: Boolean = false): Boolean? {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var engine by remember(language) { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember(language) { mutableStateOf<Boolean?>(null) }
    DisposableEffect(language,lifecycle,question) {
        var active = true
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        ready = null
        val tts = TextToSpeech(context) { status -> main.post {
            if (active) {
                val voice = engine?.voices?.filter { it.locale.language == language && !it.isNetworkConnectionRequired &&
                    "notInstalled" !in it.features.orEmpty() }?.maxByOrNull { it.quality }
                ready = status == TextToSpeech.SUCCESS && voice != null && engine?.setVoice(voice) == TextToSpeech.SUCCESS
            }
        } }
        engine = tts
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { main.post { if(active) played(question) } }
            @Deprecated("Android callback")
            override fun onError(id: String?) { main.post { if(active) { ready=false; played(null) } } }
        })
        val observer = LifecycleEventObserver { _,event -> if(event == Lifecycle.Event.ON_STOP) tts.stop() }
        lifecycle.addObserver(observer)
        onDispose { active=false; lifecycle.removeObserver(observer); tts.stop(); tts.shutdown() }
    }
    DisposableEffect(word) { onDispose { engine?.stop() } }
    if (compact) {
        IconButton({
            if (engine?.speak(word, TextToSpeech.QUEUE_FLUSH, null, question.toString()) != TextToSpeech.SUCCESS) ready = false
        }, enabled = ready == true, modifier = Modifier.semantics {
            contentDescription = if (ready == false) "Жергілікті дауыс қолжетімсіз" else "Тыңдау"
        }) { Text("♪", style = kz.lexi.core.designsystem.LexiType.heading) }
    } else if (ready==true) Row {
        listOf(1f to "Тыңдау",0.65f to "Баяу").forEach { (rate,label) ->
            TextButton({ engine?.setSpeechRate(rate)
                if(engine?.speak(word,TextToSpeech.QUEUE_FLUSH,null,word.hashCode().toString()) != TextToSpeech.SUCCESS) ready=false
            }) { Text(label) }
        }
    } else Text(if (ready==false) "Жергілікті дауыс қолжетімсіз. Мәтіндік тапсырма." else "Дауыс тексерілуде…")
    return ready
}
