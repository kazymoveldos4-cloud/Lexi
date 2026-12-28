package kz.lexi.app.navigation

import androidx.lifecycle.SavedStateHandle
import java.util.UUID
import kotlinx.coroutines.flow.first
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.UiState
import kz.lexi.data.database.*
import kz.lexi.data.database.entity.*
import kz.lexi.domain.*
import org.json.JSONArray
import kotlin.random.Random

internal data class ExerciseUiState(val snapshot: ExerciseSnapshot? = null, val busy: Boolean = true,
    val error: AppError? = null, val empty: Boolean = false, val xp: Long = 0, val previousInterval: java.time.Duration? = null) : UiState

internal class ExerciseSessionViewModel(session: ScreenSession, private val models: ScreenModels,
    private val route: Learning, private val saved: SavedStateHandle) :
    AccountViewModel<ExerciseUiState>(session, ExerciseUiState()) {
    private val store = ExerciseStore(models.database)
    private val epoch = session.key.epoch.toString()
    private val submit = SubmitReviewUseCase(models.words, models.learning, models.clock, models.ids)
    init { load() }

    fun load() = task(::failed) {
        val lang = studyLanguage(route.languageCode) ?: invalidField("language")
        if (route.mode == "Notebook") {
            val id = validId(route.lessonId.orEmpty()) ?: invalidField("session")
            val notebook = store.read(owner,id,epoch) ?: invalidField("session")
            if (notebook.session.lessonId != "notebook" || notebook.session.language != lang.code ||
                notebook.session.learningSessionId != null) invalidField("session")
            show(notebook)
            return@task
        }
        val mode = ExerciseType.valueOf(route.mode)
        val restored = saved.get<String>("exerciseId")?.let(::validId)?.let { store.read(owner,it,epoch) }
        if (restored != null && restored.session.language == lang.code &&
            restored.session.lessonId == route.lessonId &&
            restored.questions.firstOrNull()?.mode?.substringBefore("/") == mode.name &&
            restored.session.lessonId != "notebook") {
            show(restored)
            return@task
        }
        val unfinished = store.active(owner,epoch,lang.code,mode.name,route.lessonId)
        if (unfinished != null) {
            show(checkNotNull(store.read(owner,unfinished.id,epoch)))
            return@task
        }
        val prefs = models.paths.preferences(owner).first()
        val entries = models.paths.catalog()
        val plan = LearningPlanGenerator.generate(owner,prefs,entries,models.catalog.observe(owner).first().get(),
            models.clock.now(),java.time.ZoneOffset.UTC,0)
        val selected = route.lessonId?.let { lesson ->
            plan.path.lessons.find { it.id == lesson }?.words
                ?.mapNotNull { plan.records[it.id]?.id }?.toSet().orEmpty()
        }
        val limit = when (prefs.time?.minutes) { 5 -> 5; 10 -> 8; 15 -> 10; 20 -> 15; else -> 20 }
        val fresh = models.learning.newWords(owner,lang).get().map { it.id }.toSet()
        val due = GetDueWordsUseCase(models.learning,models.clock)(owner,lang).get()
            .filter { selected == null || it.id in selected }
            .sortedBy { it.id in fresh }.take(limit)
            .ifEmpty {
                // Other modes may have just reviewed every word. Early practice earns no new review.
                models.words.observeWords(owner,lang,"").first()
                    .filter { it.userId == owner && it.language == lang && it.meta.deletedAt == null &&
                        (selected == null || it.id in selected) }.take(limit)
            }
        if (due.isEmpty()) { change { ExerciseUiState(busy=false,empty=true) }; return@task }
        val now = models.clock.now()
        val learning = LearningSession(models.ids.nextId(),owner,lang,now,null,RecordMeta(now,now))
        val id = models.ids.nextId()
        val questions = List(limit) { index ->
            val word = due[index % due.size]
            val key = UUID.nameUUIDFromBytes("lexi/question/$id/$index".toByteArray())
            val pool = entries.filter { it.language == lang && !AnswerValidator.matches(it.text,word.text,lang.code) }
            val item = if (mode == ExerciseType.Blank) ExerciseGenerator.cloze(word.text, word.translation,
                lang.code, pool.filterNot { AnswerValidator.matches(it.translation,word.translation,"kk") }.map { it.text },
                Random(key.leastSignificantBits)) else ExerciseGenerator.generate(mode,word.text,word.translation,lang.code,pool.map { it.translation },
                Random(key.leastSignificantBits))
            ExerciseQuestionEntity(key,owner,id,index,word.id,mode.name,item.prompt,item.expected,
                JSONArray(item.options).toString(),item.mask,"","open")
        }
        val opened = store.open(ExerciseSessionEntity(id,owner,epoch,lang.code,VocabularyCatalog.VERSION,route.lessonId,
            learning.id,now.toEpochMilli(),null,"open"),questions,learning,session::valid)
        show(checkNotNull(store.read(owner,opened,epoch)))
    }

    private fun failed(error: AppError) = change { it.copy(busy=false,error=error) }
    private suspend fun show(snapshot: ExerciseSnapshot) {
        saved["exerciseId"] = snapshot.session.id.toString()
        val xp = snapshot.earnedXp
        val current = snapshot.current
        val interval = if (current?.mode == ExerciseType.Flashcards.name &&
            snapshot.attempts.none { it.questionId == current.id }) {
            models.learning.progress(owner,current.wordId).get()?.interval
        } else null
        change { ExerciseUiState(snapshot=snapshot,busy=false,xp=xp,previousInterval=interval) }
    }
    var played: UUID? = null
    fun answer(question: UUID, ordinal: Int, input: String) {
        val s = state.value.snapshot ?: return
        val q = s.current ?: return
        if (state.value.busy || q.id != question || input.isBlank()) return
        val rating = if (q.mode == ExerciseType.Flashcards.name) ReviewRating.entries.find { it.name == input } ?: return else null
        val correct = rating?.isCorrect ?: AnswerValidator.matches(input,q.expected,
            if (q.mode.substringBefore("/") in listOf("Quiz","Listening")) "kk" else s.session.language)
        change { it.copy(busy=true,error=null) }
        task(::failed) {
            store.answer(owner,s.session.id,epoch,question,ordinal,input,correct,models.clock.now(),session::valid,played == question) { word,event ->
                submit(owner,checkNotNull(s.session.learningSessionId),word,rating ?: (if(correct) ReviewRating.GOOD else ReviewRating.AGAIN),event).get()
            }
            show(checkNotNull(store.read(owner,s.session.id,epoch)))
        }
    }
    fun draft(question: UUID, value: String) {
        if (state.value.snapshot?.current?.id == question) task(::failed) { store.draft(owner,epoch,question,value) }
    }

    fun practiceMistakes() {
        val s = state.value.snapshot ?: return
        if (s.current != null || state.value.busy) return
        val wrong = s.attempts.filter { it.ordinal == 0 && !it.correct }.map { it.questionId }.toSet()
        val id = UUID.randomUUID()
        val rows = s.questions.filter { it.id in wrong }.mapIndexed { i, q ->
            q.copy(id = UUID.nameUUIDFromBytes("$id/$i".toByteArray()), sessionId=id,
                position=i, status="open", draft="")
        }
        if (rows.isEmpty()) return
        change { it.copy(busy=true) }
        task(::failed) {
            val opened = store.open(s.session.copy(id=id,learningSessionId=null,startedAt=models.clock.now().toEpochMilli(),
                endedAt=null,status="open"),rows,null,session::valid)
            show(checkNotNull(store.read(owner,opened,epoch)))
        }
    }

    fun next(question: UUID) {
        val s = state.value.snapshot ?: return
        if (state.value.busy || s.current?.id != question) return
        change { it.copy(busy=true,error=null) }
        task(::failed) {
            store.advance(owner,s.session.id,epoch,question,models.clock.now().toEpochMilli(),session::valid) {
                s.session.learningSessionId?.let { FinishLearningSessionUseCase(models.learning,models.clock)(owner,it).get() }
            }
            show(checkNotNull(store.read(owner,s.session.id,epoch)))
        }
    }
}
