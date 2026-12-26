package kz.lexi.app.navigation

import java.time.*
import java.util.UUID
import kz.lexi.data.database.dao.*
import org.junit.Assert.*
import org.junit.Test

class AwardsTest {
    private val now = Instant.parse("2026-12-26T23:59:00Z")
    private val day = LocalDate.ofInstant(now,ZoneOffset.UTC)
    private val words = List(10) { AwardWord(UUID.randomUUID(),listOf("en","de","tr")[it%3],"w"+it,false,"kk") }
    private val reviews = List(100) { AwardReview(now.minusSeconds((it%7)*86400L),10) }
    private val attempts = words.map { AttemptFact(it.id,it.source,"үй",it.language,"Writing","x",it.source,
        now.toEpochMilli(),false,0,null,0,UUID.randomUUID(),UUID.randomUUID(),false) }
    @Test fun thresholds() {
        val wins = attempts.map { it.copy(correct=true,question=UUID.randomUUID()) }
        val all = evaluateAwards(words,reviews,attempts+wins,10,ZoneOffset.UTC,now)
        assertEquals(Award.entries.toSet(),all.earned)
        val partial = evaluateAwards(words.take(9),reviews.take(9),attempts+wins.take(9),9,ZoneOffset.UTC,now)
        assertEquals(setOf(Award.First,Award.Week,Award.Languages),partial.earned)
        assertEquals(9L,partial.values[Award.Fixed])
        val empty = evaluateAwards(emptyList(),emptyList(),emptyList(),0,ZoneOffset.UTC,now)
        assertTrue(empty.earned.isEmpty())
    }
    @Test fun hintsAndCards() {
        val rows = attempts.map { it.copy(correct=true,ordinal=1) } + attempts.map { it.copy(correct=true,mode="Flashcards") }
        assertTrue(evaluateAwards(emptyList(),emptyList(),rows,0,ZoneOffset.UTC,now).earned.isEmpty())
    }
    @Test fun dates() {
        val dates = setOf(day.minusDays(5),day.minusDays(4),day.minusDays(2))
        assertEquals(0,streak(dates,day).current)
        assertEquals(2,streak(dates,day).longest)
        val events = listOf(AwardReview(now,0),AwardReview(now.plusSeconds(120),0))
        fun count(zone: ZoneId) = evaluateAwards(words,events,emptyList(),0,zone,now.plusSeconds(180)).activity
        assertEquals(2,count(ZoneOffset.UTC).current)
        assertEquals(1,count(ZoneId.of("Asia/Almaty")).days)
    }
}
