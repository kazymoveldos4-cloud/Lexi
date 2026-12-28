package kz.lexi.app.navigation

import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.*
import kz.lexi.core.presentation.UiState
import kz.lexi.data.database.ExerciseStore
import kz.lexi.data.database.dao.AttemptFact

internal enum class MistakeStatus(val label: String) {
    Active("Қайталау қажет"), Practiced("Көмекпен түзетілді"), Resolved("Түзетілген")
}

internal enum class Difficulty(val label: String) {
    Easy("Жеңіл"), Normal("Орташа"), Challenging("Күрделі")
}

internal data class MistakeEntry(val last: AttemptFact, val count: Int, val status: MistakeStatus,
    val due: Boolean, val difficulty: Difficulty) {
    val type get() = ExerciseType.valueOf(last.mode.substringBefore("/"))
    val pending get() = status != MistakeStatus.Resolved && !last.removed
}

internal data class NotebookState(
    val entries: List<MistakeEntry> = emptyList(), val checked: Int = 0, val correct: Int = 0,
    val corrections: Int = 0, val hardest: List<String> = emptyList(), val language: String = "",
    val limit: Int = 5, val launch: Learning? = null, val busy: Boolean = false,
    val error: kz.lexi.core.common.AppError? = null
) : UiState {
    val pending get() = entries.filter { it.pending }
    val resolved get() = entries.count { it.status == MistakeStatus.Resolved }
    val percent get() = if (checked == 0) "—" else (100L * correct / checked).toString()+"%"
}

internal fun analyze(rows: List<AttemptFact>, at: Instant, beginner: Boolean): NotebookState {
    val objective = rows.filterNot { it.mode == "Flashcards" }
    val independent = objective.filter { it.ordinal == 0 }
    val groups = objective.groupBy { it.word to it.mode.substringBefore("/") }
    val entries = groups.mapNotNull { (_, facts) ->
        val mistakes = facts.filterNot { it.correct }
        val last = mistakes.lastOrNull() ?: return@mapNotNull null
        val after = facts.drop(facts.indexOfLast { !it.correct } + 1)
        val resolved = after.any { answer ->
            answer.ordinal == 0 && answer.question != last.question && answer.expected == last.expected &&
                (answer.mode.substringBefore("/") !in listOf("Listening","Dictation") || answer.mode.endsWith("/audio"))
        }
        val status = when {
            resolved -> MistakeStatus.Resolved
            after.isNotEmpty() -> MistakeStatus.Practiced
            else -> MistakeStatus.Active
        }
        val recent = facts.filter { it.ordinal == 0 }.takeLast(3)
        val due = last.due?.isAfter(at) != true
        val difficulty = when {
            recent.count { !it.correct } >= 2 || (beginner && last.mastery < 30) -> Difficulty.Easy
            !beginner && !due && last.mastery >= 70 && recent.size == 3 && recent.all { it.correct } -> Difficulty.Challenging
            else -> Difficulty.Normal
        }
        MistakeEntry(last,mistakes.size,status,due,difficulty)
    }.sortedWith(compareByDescending<MistakeEntry> { it.due }.thenByDescending { it.count }
        .thenByDescending { it.last.time }.thenBy { it.last.question })
    val hardest = independent.filterNot { it.correct }.groupingBy { it.mode.substringBefore("/") }
        .eachCount().entries.sortedByDescending { it.value }.take(3).map { ExerciseType.valueOf(it.key).label+" · "+it.value }
    return NotebookState(entries,independent.size,independent.count { it.correct },
        objective.count { it.ordinal > 0 && it.correct },hardest)
}

internal class MistakeNotebookViewModel(session: ScreenSession, private val models: ScreenModels) :
    AccountViewModel<NotebookState>(session, NotebookState()) {
    private val store = ExerciseStore(models.database)
    init {
        task({ e -> change { it.copy(error=e) } }) {
            combine(store.facts(owner),models.paths.preferences(owner),ticks(models.clock)) { rows,prefs,now ->
                val minutes = prefs.time?.minutes ?: 5
                analyze(rows,now,prefs.level?.name in listOf("A1","Unknown")).copy(
                    language=prefs.language?.code.orEmpty(),limit=when(minutes) {5 -> 5;10 -> 8;15 -> 10;20 -> 15;else -> 20})
            }.flowOn(kotlinx.coroutines.Dispatchers.Default).collect { value ->
                change { value.copy(launch=it.launch,busy=it.busy) }
            }
        }
    }
    fun train(entries: List<MistakeEntry>) {
        val value = state.value
        if (value.busy || entries.isEmpty()) return
        val language = entries.first().last.language
        val questions = value.pending.filter { it in entries && it.last.language == language }
            .take(value.limit).map { it.last.question }
        if (questions.isEmpty()) return
        change { it.copy(busy=true) }
        task({ e -> change { it.copy(error=e,busy=false) } }) {
            val id = UUID.randomUUID()
            val easy = entries.filter { it.difficulty == Difficulty.Easy }.map { it.last.question }.toSet()
            val launchId = store.practice(owner,session.key.epoch.toString(),questions,id,models.clock.now().toEpochMilli(),easy)
            change { it.copy(launch=Learning(language,launchId.toString(),"Notebook"),busy=false) }
        }
    }
    fun consumed() = change { it.copy(launch=null) }
}
