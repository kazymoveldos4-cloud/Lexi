package kz.lexi.app.navigation

import kz.lexi.app.navigation.VocabularyTopic.*
import java.time.*
import java.util.UUID
import kotlin.math.abs
import kz.lexi.core.model.*
import kz.lexi.feature.onboarding.*

internal enum class VocabularyTopic {
    Daily, Greetings, Travel, Education, Technology, Business, Food, Culture, Sport, Science, Entertainment, Work
}

internal data class VocabularyEntry(
    val id: String, val text: String, val translation: String, val language: Language,
    val topic: VocabularyTopic, val level: ProficiencyLevel,
    val partOfSpeech: String? = null, val example: String? = null,
    val source: String = "Lexi original v1", val license: String? = null,
) {
    fun wordId(owner: UUID): UUID = UUID.nameUUIDFromBytes("lexi/catalog/$owner/$id".toByteArray())
    fun word(owner: UUID, now: Instant) = Word(wordId(owner), owner, language, text, translation, RecordMeta(now, now))
}

internal object VocabularyCatalog {
    const val VERSION = 1
    fun parse(lines: List<String>): List<VocabularyEntry> {
        val header = lines.first().split('|')
        require(header.drop(4) == Language.studyLanguages.map { it.code })
        val entries = lines.drop(1).flatMap { line ->
            val fields = line.split('|')
            require(fields.size == header.size && fields.all { it.isNotBlank() && it == it.trim() })
            val level = ProficiencyLevel.valueOf(fields[1])
            require(level in ProficiencyLevel.A1..ProficiencyLevel.B1)
            Language.studyLanguages.mapIndexed { index, lang ->
                VocabularyEntry("${lang.code}.${fields[2]}", fields[index + 4], fields[3], lang,
                    VocabularyTopic.valueOf(fields[0]), level,
                    partOfSpeech = if (fields[0] == "Greetings") null else "noun")
            }
        }
        require(entries.isNotEmpty() && entries.distinctBy { it.id }.size == entries.size)
        require(entries.distinctBy { it.language to it.text.lowercase() }.size == entries.size)
        return entries
    }
}

internal enum class LessonStatus { Available, InProgress, Completed, Locked, Excluded }

internal data class LessonProgress(val answered: Int, val total: Int)
internal data class LearningLesson(
    val id: String, val topic: VocabularyTopic, val level: ProficiencyLevel,
    val words: List<VocabularyEntry>, val progress: LessonProgress, val status: LessonStatus,
)
internal data class LearningUnit(val topic: VocabularyTopic, val lessons: List<LearningLesson>)
internal data class LearningPath(val units: List<LearningUnit>) {
    val lessons = units.flatMap { it.lessons }
    val current = lessons.firstOrNull { it.status == LessonStatus.Available || it.status == LessonStatus.InProgress }
    val completed = lessons.count { it.status == LessonStatus.Completed }
    val total = lessons.count { it.status != LessonStatus.Excluded }
}
internal data class DailyLearningPlan(
    val date: LocalDate, val minutes: Int, val reviews: Int, val fresh: Int, val answered: Int,
    val word: VocabularyEntry?,
)
internal data class LearningPlan(
    val path: LearningPath, val day: DailyLearningPlan, val records: Map<String, VocabularyRecord>,
    val language: Language, val level: ProficiencyLevel, val catalogVersion: Int = VocabularyCatalog.VERSION,
)

internal object LearningPlanGenerator {
    private fun priorities(p: LearningPreferences): Map<VocabularyTopic, Int> {
        val scores = mutableMapOf<VocabularyTopic, Int>()
        fun boost(vararg topics: VocabularyTopic) = topics.forEachIndexed { i, topic ->
            scores[topic] = scores.getOrDefault(topic, 0) + 5 - i
        }
        run {
            for (goal in p.goals) when (goal) {
                LearningGoal.Work -> boost(Work, Business, Technology)
                LearningGoal.Travel -> boost(Travel, Food, Greetings)
                LearningGoal.Move -> boost(Daily, Travel, Work)
                LearningGoal.Study -> boost(Education, Daily)
                LearningGoal.Exam -> boost(Education, Science)
                LearningGoal.Conversation -> boost(Greetings, Daily)
                LearningGoal.Growth -> boost(Culture, Science)
            }
            for (interest in p.interests) when (interest) {
                LearningInterest.Tech -> boost(Technology)
                LearningInterest.Music -> boost(Culture, Entertainment)
                LearningInterest.Movies, LearningInterest.Games -> boost(Entertainment)
                LearningInterest.Life -> boost(Daily)
                else -> boost(VocabularyTopic.valueOf(interest.name))
            }
        }
        return scores
    }

    fun generate(owner: UUID, p: LearningPreferences, entries: List<VocabularyEntry>,
                 records: List<VocabularyRecord>, now: Instant, zone: ZoneId, answered: Int): LearningPlan {
        require(p.valid)
        val language = requireNotNull(p.language)
        val level = requireNotNull(p.level)
        val minutes = requireNotNull(p.time).minutes
        val target = if (level == ProficiencyLevel.Unknown) 0 else level.ordinal.coerceAtMost(2)
        val day = now.atZone(zone).toLocalDate()
        val scores = priorities(p)
        val rows = records.filter { it.language == language }
        val byId = rows.associateBy { it.id }
        val byText = rows.groupBy { it.source }
        val pool = entries.filter { it.language == language }
        val matches = buildMap {
            for (entry in pool) {
                val candidates = byText[entry.text.lowercase()].orEmpty()
                val original = byId[entry.wordId(owner)]
                val match = candidates.firstOrNull { !it.removed } ?: original ?: candidates.firstOrNull()
                if (match != null) put(entry.id, match)
            }
        }
        val topics = pool.groupBy { it.topic }.entries.sortedWith(
            compareByDescending<Map.Entry<VocabularyTopic, List<VocabularyEntry>>> { scores[it.key] ?: 0 }
                .thenBy { it.key.ordinal })
        var unlocked = true
        val units = topics.map { (topic, words) ->
            val groups = words.groupBy { it.level }.entries.sortedBy { abs(it.key.ordinal - target) }
            LearningUnit(topic, groups.map { (difficulty, group) ->
                val available = group.filterNot { matches[it.id]?.removed == true }
                val count = available.count { (matches[it.id]?.answers ?: 0) > 0 }
                val status = when {
                    available.isEmpty() -> LessonStatus.Excluded
                    count == available.size -> LessonStatus.Completed
                    !unlocked -> LessonStatus.Locked
                    count > 0 -> LessonStatus.InProgress
                    else -> LessonStatus.Available
                }
                if (status == LessonStatus.InProgress || status == LessonStatus.Available) unlocked = false
                LearningLesson("${language.code}.$topic.$difficulty", topic, difficulty, group,
                    LessonProgress(count, available.size), status)
            })
        }
        val path = LearningPath(units)
        val reviews = rows.count { !it.removed && it.answers > 0 && it.due?.isAfter(now) != true }
        val firstToday = rows.count { it.firstReview?.atZone(zone)?.toLocalDate() == day }
        val limit = when (minutes) { 5 -> 5; 10 -> 8; 15 -> 10; 20 -> 15; else -> 20 }
        val remaining = pool.count { matches[it.id] == null || matches[it.id]?.let { r -> !r.removed && r.answers == 0 } == true }
        val daily = (limit - reviews - firstToday).coerceIn(0, remaining)
        // Rotate independently of additions and answers. A pin in DataStore survives preference edits.
        val focus = units.take(4).flatMap { it.lessons.first().words }
        val pick = if (focus.isEmpty()) null else focus[Math.floorMod(day.toEpochDay(), focus.size.toLong()).toInt()]
        return LearningPlan(path, DailyLearningPlan(day, minutes, reviews, daily, answered, pick),
            matches, language, level)
    }
}
