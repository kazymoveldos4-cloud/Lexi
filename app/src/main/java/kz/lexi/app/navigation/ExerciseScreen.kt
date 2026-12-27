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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import kz.lexi.app.R
import kz.lexi.core.model.ReviewRating
import kz.lexi.domain.SpacedRepetition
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
    val q = s?.current
    key(s?.session?.id, q?.id) {
        val actor = remember { MascotAnimationController() }
        val attempts = s?.attempts.orEmpty().filter { it.questionId == q?.id }
        val last = attempts.lastOrNull()
        var retry by rememberSaveable(attempts.size) { mutableStateOf(false) }
        val feedback = last?.takeUnless { retry }
        LaunchedEffect(ui.busy, feedback, s?.session?.endedAt) {
            actor.send(when {
                ui.busy -> MascotEvent.Thinking
                s?.session?.endedAt != null || feedback?.correct == true -> MascotEvent.Correct
                feedback != null -> MascotEvent.Incorrect
                else -> MascotEvent.Reset
            })
        }
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
            val height = (maxHeight - 48.dp).coerceAtLeast(0.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)
                .heightIn(min = height), horizontalAlignment = Alignment.CenterHorizontally) {
                Failure(ui.error, reload)
                if (s == null) {
                    TextButton({ exit = true }) { Text("Шығу") }
                    if (ui.empty) Text("Қайталауға дайын сөз жоқ") else if (ui.error == null) LexiLoadingState()
                    return@Column
                }
                if (q == null) {
                    val first = s.attempts.filter { it.ordinal == 0 }
                    Completion(actor, first.count { it.correct }, s.questions.size, s.earnedXp,
                        study, home, practice, first.filterNot { it.correct }.map { it.expected },
                        ((s.session.endedAt ?: s.session.startedAt)-s.session.startedAt)/1000)
                    return@Column
                }
                val mode = ExerciseType.valueOf(q.mode.substringBefore("/"))
                ExerciseHeader(mode.label, q.position + 1, s.questions.size) { exit = true }
                LexiMascot(LocalCompanion.current.type, Modifier.size(if (feedback?.correct == false) 118.dp else 146.dp), actor)
                if (mode == ExerciseType.Flashcards) {
                    var revealed by rememberSaveable { mutableStateOf(false) }
                    LexiFlipCard(q.id, revealed || last != null, !ui.busy && last == null, { revealed = !revealed },
                        controls = { settled, flip ->
                            when {
                                last != null -> BottomAction("Жалғастыру", !ui.busy) { next(q.id) }
                                !revealed -> BottomAction("Жауабын көру", settled && !ui.busy, flip)
                                else -> Ratings(ui.previousInterval, settled && !ui.busy) { answer(q.id,0,it.name) }
                            }
                        }) { back ->
                        Panel(308, radius = 30) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (back) "Қазақша" else studyLanguage(s.session.language)?.localName().orEmpty(),
                                    style = LexiType.label, color = Adaptive.supporting)
                                Spacer(Modifier.height(46.dp))
                                Prompt(if (back) q.expected else q.prompt)
                                Text(if (back) q.prompt else " ", style = LexiType.section, color = Adaptive.supporting)
                                Spacer(Modifier.height(26.dp))
                                voiceButtons(s.session.language, q.prompt, q.id, {}, compact = true)
                            }
                        }
                    }
                    return@Column
                }
                val choices = remember(q.choices) { JSONArray(q.choices).let { a -> List(a.length()) { a.getString(it) } } }
                var input by rememberSaveable(attempts.size) { mutableStateOf(if (attempts.isEmpty()) q.draft else "") }
                val audio = mode == ExerciseType.Listening || mode == ExerciseType.Dictation
                Text(when (mode) {
                    ExerciseType.Quiz -> "Дұрыс аударманы таңда"
                    ExerciseType.Listening -> "Тыңда және дұрыс сөзді таңда"
                    ExerciseType.Dictation -> "Тыңда және естігеніңді жаз"
                    ExerciseType.Blank -> if (choices.isEmpty()) "Сөзді толық жаз" else "Сөйлемді толықтыр"
                    else -> when (s.session.language) {
                        "en" -> "Ағылшынша жаз"
                        "es" -> "Испанша жаз"
                        "de" -> "Немісше жаз"
                        "fr" -> "Французша жаз"
                        "tr" -> "Түрікше жаз"
                        else -> "Корейше жаз"
                    }
                }, style = LexiType.button, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                val available = if (audio) voiceButtons(s.session.language,
                    if (mode == ExerciseType.Listening) q.prompt else q.expected,q.id,played) else false
                if (available == null) return@Column
                if (!available) {
                    if (mode == ExerciseType.Blank) Text(if (choices.isEmpty()) q.mask+" · "+q.prompt else q.mask,
                        style = LexiType.section, textAlign = TextAlign.Center)
                    else Prompt(q.prompt)
                }
                Spacer(Modifier.height(22.dp))
                val enabled = feedback == null && !ui.busy
                if (choices.isEmpty()) {
                    OutlinedTextField(feedback?.input ?: input, {
                        input = it.take(500).dropLastWhile { c -> c.isHighSurrogate() }
                        if (last == null) draft(q.id,input)
                    }, placeholder = { Text("Жауап") }, readOnly = !enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min=64.dp).semantics { contentDescription = "Жауап" },
                        shape = RoundedCornerShape(18.dp), singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Adaptive.panel,
                            unfocusedContainerColor = Adaptive.panel, focusedBorderColor = libraryAccent,
                            unfocusedBorderColor = when(feedback?.correct) {
                                true -> rightColor
                                false -> wrongColor
                                else -> Adaptive.supporting.copy(alpha=.35f)
                            }))
                } else {
                    choices.forEach { value ->
                        Option(value, value == (feedback?.input ?: input), feedback?.let { value == q.expected }, enabled) {
                            input = value
                            if (last == null) draft(q.id,value)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (feedback != null) {
                    Text(if (feedback.correct) "Дұрыс!" else "Қате. Дұрыс жауап: "+q.expected,
                        Modifier.padding(top=8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (feedback.correct) rightColor else wrongColor, style = LexiType.button)
                    if (!feedback.correct) TextButton({ retry=true; input="" }, enabled = !ui.busy) { Text("Қайталап көр · 0 XP") }
                    BottomAction("Жалғастыру", !ui.busy) { next(q.id) }
                } else {
                    val focus = LocalFocusManager.current
                    var missing by remember { mutableStateOf(false) }
                    val valid = input.isNotBlank() && (choices.isEmpty() || input in choices)
                    if (missing && !valid) Text(if (choices.isEmpty()) "Жауапты жаз" else "Жауапты таңда",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color=wrongColor)
                    BottomAction("Тексеру", enabled) {
                        if (!valid) {
                            missing = true
                            return@BottomAction
                        }
                        focus.clearFocus()
                        answer(q.id,attempts.size,input)
                    }
                }
            }
        }
    }
}

private val rightColor = Color(0xFF159B58)
private val wrongColor = Color(0xFFD94B50)

@Composable
private fun ExerciseHeader(title: String, number: Int, total: Int, close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(close, Modifier.background(Adaptive.panel,CircleShape).semantics { contentDescription = "Шығу" }) {
            Text("×", style = LexiType.heading)
        }
        Text(title, Modifier.weight(1f), style = LexiType.button, textAlign = TextAlign.Center)
        Text("$number / $total", style = LexiType.label, color = Adaptive.supporting)
    }
    Spacer(Modifier.height(14.dp))
    LinearProgressIndicator({ number.toFloat()/total.coerceAtLeast(1) },
        Modifier.fillMaxWidth().height(8.dp).semantics { contentDescription = "Сабақ барысы" },
        color = libraryAccent, trackColor = Adaptive.text.copy(alpha=.1f), drawStopIndicator = {})
}

@Composable
private fun Prompt(value: String) {
    Text(value, textAlign = TextAlign.Center, style = LexiType.display.copy(
        fontSize = if (value.length > 12) 30.sp else 44.sp, lineHeight = 52.sp))
}

@Composable
private fun ColumnScope.BottomAction(label: String, enabled: Boolean, action: () -> Unit) {
    Spacer(Modifier.weight(1f))
    LexiPrimaryButton(label, action, Modifier.padding(top=16.dp,bottom=8.dp), enabled=enabled,
        fill=libraryAccent, foreground=Color.White)
}

@Composable
private fun Option(value: String, chosen: Boolean, correct: Boolean?, enabled: Boolean, choose: () -> Unit) {
    val fill = when {
        correct == true -> rightColor
        chosen && correct == false -> wrongColor
        chosen -> libraryAccent
        else -> Adaptive.panel
    }
    Panel(52, Modifier.semantics(mergeDescendants = true) {
        selected = chosen
        if (!enabled) disabled()
        if (correct == true) stateDescription = "Дұрыс жауап"
        else if (chosen && correct == false) stateDescription = "Қате жауап"
    }, radius=16, color=fill, click=choose.takeIf { enabled }) {
        Text(value, style=LexiType.button)
    }
}

@Composable
private fun Ratings(previous: java.time.Duration?, enabled: Boolean, rate: (ReviewRating) -> Unit) {
    Text("Қалай есте сақтадың?", Modifier.padding(vertical=20.dp), style=LexiType.button)
    val labels = listOf("Қайта","Қиын","Жақсы","Оңай")
    val colors = listOf(wrongColor,Color(0xFFD98B00),rightColor,libraryAccent)
    val columns = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) 2 else 4
    ReviewRating.entries.chunked(columns).forEach { group ->
        Row(Modifier.fillMaxWidth().padding(bottom=6.dp).height(IntrinsicSize.Min), horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            group.forEach { rating ->
                val duration = SpacedRepetition.nextInterval(previous,rating)
                Surface(onClick={rate(rating)},enabled=enabled,modifier=Modifier.weight(1f).fillMaxHeight(),
                    color=Adaptive.panel,shape=RoundedCornerShape(18.dp)) {
                    Column(Modifier.heightIn(min=90.dp), horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.Center) {
                        Text(labels[rating.ordinal],color=colors[rating.ordinal], style=LexiType.label)
                        Text(if(duration.toDays()==0L) "${duration.toMinutes()} мин" else "${duration.toDays()} күн",
                            color=Adaptive.supporting,fontSize=12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Completion(actor: MascotAnimationController, correct: Int, total: Int, xp: Long,
    study: () -> Unit, home: () -> Unit, practice: () -> Unit, mistakes: List<String>, seconds: Long) {
    Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment=Alignment.Center) {
        val fall = remember { androidx.compose.animation.core.Animatable(0f) }
        val colors = listOf(libraryAccent,rightColor,wrongColor,Color(0xFFFFBB33))
        LaunchedEffect(Unit) {
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) fall.animateTo(1f,androidx.compose.animation.core.tween(1600))
        }
        Canvas(Modifier.matchParentSize()) {
            repeat(22) { i ->
                val x = ((i*37)%101)/101f
                val y = (((i*17)%23)/23f + fall.value) % 1f
                drawCircle(colors[i%4], 3.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width*x,size.height*y))
            }
        }
        LexiMascot(LocalCompanion.current.type, Modifier.size(248.dp),actor)
        Box(Modifier.align(Alignment.TopEnd)) {
            var menu by remember { mutableStateOf(false) }
            IconButton({ menu = true }, Modifier.semantics { contentDescription = "Толығырақ" }) {
                Text("⋯",style=LexiType.section)
            }
            DropdownMenu(menu,{ menu=false }) {
                Text("Ұзақтығы: $seconds с",Modifier.padding(16.dp))
                mistakes.forEach { Text("Қайталау: $it",Modifier.padding(horizontal=16.dp)) }
                DropdownMenuItem(text={ Text("Басты бетке") },onClick={ menu=false; home() })
            }
        }
    }
    Text("Жарайсың!",style=LexiType.display)
    Text("Сабақ аяқталды",style=LexiType.button,color=Adaptive.supporting)
    Spacer(Modifier.height(26.dp))
    Metric("+$xp XP","Жиналған тәжірибе")
    Row(Modifier.padding(top=14.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { Metric("$correct / $total","Дұрыс жауап") }
        Box(Modifier.weight(1f)) { Metric("${100*correct/total.coerceAtLeast(1)}%","Дәлдік") }
    }
    if (mistakes.isNotEmpty()) TextButton(practice) { Text("Қателерді қайталау · 0 XP") }
    BottomAction("Жалғастыру",true,study)

}

@Composable
private fun Metric(value: String,label: String) {
    Panel(104,radius=22) {
        Text(value,Modifier.align(Alignment.CenterHorizontally),style=LexiType.heading,color=libraryAccent)
        Text(label,Modifier.align(Alignment.CenterHorizontally),style=LexiType.label,color=Adaptive.supporting)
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
    fun play(rate: Float) {
        engine?.setSpeechRate(rate)
        if (engine?.speak(word, TextToSpeech.QUEUE_FLUSH, null, question.toString()) != TextToSpeech.SUCCESS) {
            ready = false
            played(null)
        }
    }
    if (ready == true || compact) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (!compact) Spacer(Modifier.width(72.dp))
            IconButton({ play(1f) }, enabled = ready == true, modifier = Modifier
                .size(if (compact) 48.dp else 80.dp).background(libraryAccent, CircleShape)) {
                Icon(painterResource(R.drawable.library_sound), "Тыңдау", Modifier.size(if (compact) 24.dp else 38.dp), tint=Color.White)
            }
            if (!compact) TextButton({ play(.65f) },Modifier.width(72.dp)) { Text("Баяу") }
        }
        if (ready == false) Text("Жергілікті дауыс қолжетімсіз")
    } else Text(if (ready==false) "Жергілікті дауыс қолжетімсіз. Мәтіндік тапсырма." else "Дауыс тексерілуде…")
    return ready
}
