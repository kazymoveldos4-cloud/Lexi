package kz.lexi.app.navigation

import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import kz.lexi.feature.learning.*

internal class LearningViewModel(
    session: ScreenSession, private val handle: SavedStateHandle, private val language: Language,
    private val learning: LearningRepository, private val words: WordRepository,
    private val stats: StatisticsRepository, private val clock: ClockProvider, ids: IdGenerator,
    private val pathModels: ScreenModels? = null, private val lessonId: String? = null,
) : AccountViewModel<LearningUiState>(session, LearningUiState()) {
    private val due = GetDueWordsUseCase(learning, clock)
    private val start = StartLearningSessionUseCase(learning, clock, ids)
    private val submit = SubmitReviewUseCase(words, learning, clock, ids)
    private val finish = FinishLearningSessionUseCase(learning, clock)
    private val queue = ArrayDeque<UUID>()
    private var retryFinish = false

    init { onAction(LearningUiAction.Start(language)) }

    private fun perform(action: suspend () -> Unit) {
        if (state.value.busy || state.value.completed != null || !session.valid()) return
        change { it.copy(busy = true, error = null) }
        task({ e -> change { it.copy(busy = false, error = e) } }) {
            action()
            change { it.copy(busy = false) }
        }
    }

    fun onAction(action: LearningUiAction) {
        val old = state.value
        if (old.busy || old.completed != null) return
        when (action) {
            is LearningUiAction.Start -> if (old.session == null) perform { restore(action.language) }
            LearningUiAction.Reveal -> if (old.pending == null) change { it.copy(revealed = !it.revealed) }
            is LearningUiAction.Rate -> {
                val word = old.currentWord ?: return
                val active = old.session ?: return
                if (!old.revealed || old.pending != null || old.error != null) return
                perform {
                    val pending = PendingAnswer(submit.newEventId(), active.id, word.id, owner, action.rating)
                    handle["attempt"] = listOf(owner, active.id, word.id, pending.eventId, action.rating.name, session.key.epoch).joinToString("|")
                    change { it.copy(pending = pending) }
                    answer(pending)
                }
            }
            LearningUiAction.RetryPending, LearningUiAction.Retry -> perform {
                val pending = old.pending
                when {
                    pending != null -> answer(pending)
                    retryFinish -> complete()
                    else -> restore(old.session?.language ?: language)
                }
            }
            LearningUiAction.Finish -> if (old.pending == null && old.session != null) perform { complete() }
        }
    }

    private suspend fun restore(selected: Language) {
        val active = learning.active(owner).get()
        val lang = active?.language ?: selected
        val history = active?.let { learning.history(owner, it.id).get() }.orEmpty()
        val seen = history.mapTo(hashSetOf()) { it.wordId }
        val fresh = learning.newWords(owner, lang).get().mapTo(hashSetOf()) { it.id }
        val selection = when {
            pathModels == null -> null
            active != null -> pathModels.paths.selection(session, active.id, null)
            lessonId == null -> null
            else -> {
                val preferences = pathModels.paths.preferences(owner).first()
                val plan = LearningPlanGenerator.generate(owner, preferences, pathModels.paths.catalog(),
                    pathModels.catalog.observe(owner).first().get(), clock.now(), java.time.ZoneOffset.UTC, 0)
                val current = plan.path.current
                if (current == null || current.id != lessonId || plan.language != lang) emptySet()
                else current.words.mapNotNull { plan.records[it.id]?.id }.toSet()
            }
        }
        val cards = due(owner, lang).get().filter { it.id !in seen &&
            (selection == null || it.id in selection || it.id !in fresh) }.sortedBy { it.id in fresh }
        if (cards.isEmpty() && active == null) {
            change { LearningUiState(empty = true) }
            return
        }
        val lesson = active ?: start(owner, lang).get()
        if (active == null && selection != null) pathModels?.paths?.selection(session, lesson.id, selection)
        queue.clear()
        queue.addAll(cards.map { it.id })
        val attempt = handle.get<String>("attempt")?.split('|')
        val pending = attempt?.takeIf {
            it.size == 6 && it[0] == owner.toString() && it[1] == lesson.id.toString() &&
                it[5] == session.key.epoch.toString()
        }
            ?.let { parts ->
                val word = validId(parts[2]) ?: return@let null
                val event = validId(parts[3]) ?: return@let null
                val rating = ReviewRating.entries.find { it.name == parts[4] } ?: return@let null
                if (history.any { it.id == event } || !queue.remove(word)) return@let null
                queue.addFirst(word)
                PendingAnswer(event, lesson.id, word, owner, rating)
            }
        if (pending == null) handle.remove<String>("attempt")
        change { LearningUiState(session = lesson, busy = true, pending = pending, total = history.size + cards.size,
            newCount = cards.count { it.id in fresh }, position = history.size) }
        next()
    }

    private suspend fun answer(attempt: PendingAnswer) {
        val result = submit(owner, attempt.sessionId, attempt.wordId, attempt.rating, attempt.eventId)
        if (result == AppResult.Failure(NoResult)) {
            // A deleted card cannot be submitted. Explicit retry rebuilds the queue from Room.
            handle.remove<String>("attempt")
            change { it.copy(pending = null, currentWord = null, revealed = false) }
        }
        val recorded = result.get()
        handle.remove<String>("attempt")
        if (queue.firstOrNull() == attempt.wordId) queue.removeFirst()
        change { it.copy(currentWord = null, progress = null, revealed = false, pending = null,
            lastEvent = recorded.id, lastRating = recorded.rating) }
        next()
    }

    private suspend fun next() {
        val lesson = checkNotNull(state.value.session)
        val xp = stats.sessionXp(owner, lesson.id).first()
        while (queue.isNotEmpty()) {
            val id = queue.first()
            val row = words.word(owner, id)
            if (row == AppResult.Failure(NoResult)) {
                queue.removeFirst()
                change { it.copy(total = it.total - 1) }
                continue
            }
            val word = row.get()
            if (word.userId != owner || word.id != id || word.meta.deletedAt != null) throw ActionFailure(NoResult)
            val progress = learning.progress(owner, id).get()
            val at = clock.now()
            val current = progress ?: WordProgress(owner, id, 0, 0, 0, null, RecordMeta(at, at))
            val intervals = if (current.acceptsReviewAt(at) && current.meta.deletedAt == null)
                ReviewRating.entries.associateWith { rating ->
                    checkNotNull(SpacedRepetition.calculate(current, rating, at).progress.interval)
                } else emptyMap()
            change { it.copy(currentWord = word, intervals = intervals, position = it.position + 1, progress = progress, earnedXp = xp) }
            return
        }
        change { it.copy(earnedXp = xp) }
        complete()
    }

    private suspend fun complete() {
        retryFinish = true
        val closed = finish(owner, checkNotNull(state.value.session).id).get()
        retryFinish = false
        change { it.copy(session = closed, completed = closed.id, currentWord = null, pending = null) }
    }
}

internal data class LessonSummary(
    val lesson: LearningSession, val count: Int, val correct: Int, val xp: Long, val duration: Duration,
    val progress: List<WordProgress>, val dailyPercent: Int,
)
internal data class ResultState(val result: LoadState<LessonSummary> = LoadState.Loading(null)) : UiState

internal class LearningResultViewModel(
    session: ScreenSession, private val id: UUID?, private val learning: LearningRepository,
    private val stats: StatisticsRepository, private val settings: SettingsRepository, private val clock: ClockProvider,
) : AccountViewModel<ResultState>(session, ResultState()) {
    constructor(session: ScreenSession, handle: SavedStateHandle, models: ScreenModels) :
        this(session, validId(handle.toRoute<LearningResult>().sessionId), models.learning, models.statistics, models.settings, models.clock)
    init { retry() }
    fun retry() {
        change { ResultState() }
        task({ e -> change { ResultState(if (e == NoResult) LoadState.Empty else LoadState.Error(e, null)) } }) {
            val key = id ?: throw ActionFailure(NoResult)
            val lesson = learning.session(owner, key).get()
            val end = lesson.endedAt ?: throw ActionFailure(NoResult)
            if (lesson.userId != owner || lesson.id != key) throw ActionFailure(NoResult)
            val history = learning.history(owner, key).get()
            val xp = stats.sessionXp(owner, key).first()
            val prefs = ObserveSettingsUseCase(settings)(owner).first()
            val day = clock.now().atZone(prefs.zoneId).toLocalDate()
            val daily = ObserveDailyStatsUseCase(stats)(owner, day, prefs.zoneId).first()
            val percent = (100L * daily.reviewCount / prefs.dailyReviewGoal.coerceAtLeast(1)).coerceIn(0L, 100L).toInt()
            val progress = history.map { it.wordId }.distinct().mapNotNull { learning.progress(owner, it).get() }
            change { ResultState(LoadState.Success(LessonSummary(lesson, history.size, history.count { it.rating.isCorrect },
                xp, Duration.between(lesson.startedAt, end), progress, percent))) }
        }
    }
}
