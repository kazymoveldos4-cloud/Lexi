package kz.lexi.app.navigation

import java.io.File
import java.time.*
import java.util.UUID
import kz.lexi.core.model.*
import kz.lexi.feature.onboarding.*
import org.junit.Assert.*
import org.junit.Test

class LearningPlanTest {
    private val owner = UUID.randomUUID()
    private val time = Instant.parse("2026-12-26T23:15:00Z")
    private val source = File("src/main/assets/vocabulary_v1.psv").readLines()
    private val words = VocabularyCatalog.parse(source)
    private val prefs = LearningPreferences(Language.ENGLISH, ProficiencyLevel.A1,
        setOf(LearningGoal.Work), setOf(LearningInterest.Tech), DailyStudyDuration.Ten)
    private fun generate(p: LearningPreferences = prefs, rows: List<VocabularyRecord> = emptyList(),
                         zone: ZoneId = ZoneOffset.UTC, at: Instant = time, pool: List<VocabularyEntry> = words) =
        LearningPlanGenerator.generate(owner, p, pool, rows, at, zone, 0)

    private fun record(e: VocabularyEntry, count: Int = 1, removed: Boolean = false) =
        VocabularyRecord(e.wordId(owner), e.language, e.text.lowercase(), "Қолмен өзгертілген",
            removed, count, time.minusSeconds(60), if (count > 0) time.minusSeconds(90000) else null)

    @Test fun coverageAndIdentity() {
        assertEquals(648, words.size)
        assertEquals(words.size, words.distinctBy { it.id }.size)
        assertEquals(words.size, words.distinctBy { it.language to it.text.lowercase() }.size)
        for (lang in Language.studyLanguages) {
            val plan = generate(prefs.copy(language = lang))
            assertEquals(12, plan.path.units.size)
            assertEquals(36, plan.path.lessons.size)
            assertEquals(lang, plan.day.word?.language)
            assertEquals(108, words.count { it.language == lang })
            assertTrue(plan.path.lessons.all { it.words.size == 3 })
        }
        assertThrows(IllegalArgumentException::class.java) { VocabularyCatalog.parse(source + source.last()) }
        assertThrows(IllegalArgumentException::class.java) { VocabularyCatalog.parse(source + "bad") }
    }

    @Test fun preferencesReorderWithoutChangingIds() {
        val first = generate()
        assertEquals(VocabularyTopic.Technology, first.path.current?.topic)
        val travel = generate(prefs.copy(goals = setOf(LearningGoal.Travel), interests = emptySet(),
            level = ProficiencyLevel.C2))
        assertEquals(VocabularyTopic.Travel, travel.path.current?.topic)
        assertEquals(ProficiencyLevel.B1, travel.path.current?.level)
        assertEquals(ProficiencyLevel.A1, generate(prefs.copy(level = ProficiencyLevel.Unknown)).path.current?.level)
        assertEquals(first.path.lessons.map { it.id }.toSet(), travel.path.lessons.map { it.id }.toSet())
    }

    @Test fun openingAndAddingNeverCompletesLesson() {
        val first = generate().path.lessons.first()
        val added = first.words.map { record(it, 0) }
        assertEquals(LessonStatus.Available, generate(rows = added).path.current?.status)
        val partial = first.words.mapIndexed { i, e -> record(e, if (i == 0) 1 else 0) }
        val plan = generate(rows = partial)
        assertEquals(LessonStatus.InProgress, plan.path.current?.status)
        assertEquals(LessonStatus.Locked, plan.path.lessons[1].status)
        assertEquals(plan, generate(rows = partial))
        val complete = generate(rows = first.words.map { record(it) })
        assertEquals(LessonStatus.Completed, complete.path.lessons.first().status)
        assertEquals(complete.path.lessons[1], complete.path.current)
    }

    @Test fun excludedEmptyAndFinished() {
        val first = generate().path.lessons.first()
        val removed = generate(rows = first.words.map { record(it, 0, true) })
        assertEquals(LessonStatus.Excluded, removed.path.lessons.first().status)
        assertEquals(0, removed.path.completed)
        assertEquals(removed.path.lessons[1], removed.path.current)
        val done = generate(rows = words.map { record(it) })
        assertNull(done.path.current)
        assertEquals(36, done.path.completed)
        assertEquals(0, done.day.fresh)
        assertNull(generate(pool = emptyList()).day.word)
    }

    @Test fun dailyBudgetsAndDuePriority() {
        assertEquals(listOf(5, 8, 10, 15, 20), DailyStudyDuration.entries.map {
            generate(prefs.copy(time = it)).day.fresh
        })
        val reviews = words.filter { it.language == Language.ENGLISH }.take(9).map { record(it) }
        assertEquals(9, generate(rows = reviews).day.reviews)
        assertEquals(0, generate(rows = reviews).day.fresh)
        assertEquals(7, generate(rows = listOf(reviews.first().copy(firstReview = time, due = time.plusSeconds(1)))).day.fresh)
    }

    @Test fun calendarAndOwnerIsolation() {
        val a = generate()
        assertEquals(a, generate())
        assertEquals(a.day.word, generate(at = time.plusSeconds(100)).day.word)
        assertEquals(a.day.word, generate(rows = words.take(1).map { record(it) }).day.word)
        val b = generate(zone = ZoneId.of("Asia/Almaty"))
        assertEquals(a.day.date.plusDays(1), b.day.date)
        assertNotEquals(a.day.word, b.day.word)
        assertNotEquals(words.first().wordId(owner), words.first().wordId(UUID.randomUUID()))
    }
}
