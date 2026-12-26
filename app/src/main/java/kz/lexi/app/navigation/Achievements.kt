package kz.lexi.app.navigation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.designsystem.Sticker
import kz.lexi.core.model.*
import kz.lexi.data.database.ExerciseStore
import kz.lexi.data.database.dao.*

internal enum class Award(val title: String, val rule: String, val goal: Long, val art: Sticker) {
    First("Алғашқы сөз","Алғашқы сөзіңді сақта.",1,Sticker.Speech),
    Words("Сөз шебері","Сөздігіңе 10 түрлі сөз жина.",10,Sticker.Book),
    Week("Тұрақтылық","7 күн қатарынан оқы.",7,Sticker.Clock),
    Hundred("Жаңа белес","100 XP жина.",100,Sticker.Star),
    Accurate("Мерген","Қатарынан 10 рет өз бетіңше дұрыс жауап бер.",10,Sticker.Pencil),
    Fixed("Қателер шебері","10 түрлі қатені өз бетіңше түзет.",10,Sticker.Drop),
    Lessons("Білімпаз","Оқу жолындағы 10 түрлі сабақты аяқта.",10,Sticker.Owl),
    Languages("Полиглот","Үш тілде сөз сақта.",3,Sticker.Globe),
    Champion("Чемпион","1000 XP жина.",1000,Sticker.Trophy)
}

internal data class Streak(val current: Int, val longest: Int, val days: Int, val week: List<Boolean>)

internal fun streak(dates: Set<LocalDate>, today: LocalDate): Streak {
    val days = dates.filter { it <= today }.sorted()
    var run = 0
    var best = 0
    var previous: LocalDate? = null
    for (day in days) {
        run = if (previous?.plusDays(1) == day) run+1 else 1
        best = maxOf(best,run)
        previous = day
    }
    val current = if (previous == today || previous == today.minusDays(1)) run else 0
    return Streak(current,best,days.size,(6L downTo 0L).map { today.minusDays(it) in dates })
}

internal data class AwardsState(val values: Map<Award,Long>, val activity: Streak,
    val detected: Map<Award,Long> = emptyMap(), val fresh: List<Award> = emptyList()) {
    val earned get() = values.filter { it.value >= it.key.goal }.keys
    fun ratio(item: Award) = (values.getValue(item).toFloat()/item.goal).coerceIn(0f,1f)
}

internal fun evaluateAwards(words: List<AwardWord>, reviews: List<AwardReview>, attempts: List<AttemptFact>,
    lessons: Int, zone: ZoneId, now: Instant): AwardsState {
    val active = words.filterNot { it.removed }.distinctBy { it.language to it.source }
    val dates = reviews.mapTo(mutableSetOf()) { it.reviewedAt.atZone(zone).toLocalDate() }
    val errors = mutableMapOf<Pair<UUID,String>,AttemptFact>()
    val resolved = mutableSetOf<Pair<UUID,String>>()
    var run = 0
    var best = 0
    for (row in attempts) {
        val mode = row.mode.substringBefore("/")
        if (mode == "Flashcards") continue
        val key = row.word to mode
        if (!row.correct) errors[key] = row
        if (row.ordinal != 0) continue
        dates.add(Instant.ofEpochMilli(row.time).atZone(zone).toLocalDate())
        run = if (row.correct) run+1 else 0
        best = maxOf(best,run)
        val error = errors[key] ?: continue
        if (row.correct && row.question != error.question && row.expected == error.expected &&
            (mode !in listOf("Listening","Dictation") || row.mode.endsWith("/audio"))) resolved.add(key)
    }
    val activity = streak(dates,now.atZone(zone).toLocalDate())
    val xp = reviews.sumOf { it.xp.toLong() }
    return AwardsState(mapOf(Award.First to if(words.isEmpty()) 0L else 1L,
        Award.Words to active.size.toLong(), Award.Week to activity.longest.toLong(),
        Award.Hundred to xp, Award.Accurate to best.toLong(), Award.Fixed to resolved.size.toLong(),
        Award.Lessons to lessons.toLong(), Award.Languages to active.distinctBy { it.language }.size.toLong(),
        Award.Champion to xp),activity)
}

internal suspend fun unlock(store: DataStore<Preferences>, owner: UUID, state: AwardsState, now: Instant,
    valid: () -> Boolean): AwardsState {
    fun key(item: Award) = longPreferencesKey("award_v1_"+owner+"_"+item.name)
    val fresh = mutableListOf<Award>()
    val result = store.edit { prefs ->
        if (valid()) for (item in state.earned) if (prefs[key(item)] == null) {
            prefs[key(item)] = now.toEpochMilli()
            fresh.add(item)
        }
    }
    val dates = Award.entries.mapNotNull { item -> result[key(item)]?.let { item to it } }.toMap()
    return state.copy(detected=dates,fresh=fresh)
}

internal fun awardsFlow(models: ScreenModels, account: ScreenSession, store: DataStore<Preferences>) = flow {
    val owner = account.key.owner
    val db = ExerciseStore(models.database)
    val catalog = models.paths.catalog()
    val lessons = combine(models.catalog.observe(owner),models.paths.preferences(owner)) { rows,prefs ->
        val records = rows.get()
        Language.studyLanguages.sumOf { language ->
            LearningPlanGenerator.generate(owner,prefs.copy(language=language),catalog,records,
                models.clock.now(),ZoneOffset.UTC,0).path.completed
        }
    }.distinctUntilChanged()
    val calendar = models.settings.observe(owner).map { it.zoneId }.distinctUntilChanged().flatMapLatest { zone ->
        flow {
            while (true) {
                val now = models.clock.now()
                val tomorrow = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
                emit(zone)
                delay(Duration.between(now,tomorrow).toMillis().coerceAtLeast(1))
            }
        }
    }
    combine(db.words(owner),db.reviews(owner),db.facts(owner),lessons,calendar) { words,reviews,facts,count,zone ->
        evaluateAwards(words,reviews,facts,count,zone,models.clock.now())
    }.distinctUntilChanged().collect { state ->
        if (account.valid()) emit(unlock(store,owner,state,models.clock.now(),account::valid))
    }
}.flowOn(Dispatchers.Default)
