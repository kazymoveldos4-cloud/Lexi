package kz.lexi.app.navigation

import java.time.Instant
import java.util.UUID
import kz.lexi.data.database.dao.AttemptFact
import org.junit.Assert.*
import org.junit.Test

class MistakesTest {
    private val row = AttemptFact(UUID.randomUUID(),"house","үй","en","Writing","hose","house",1,
        false,0,null,0,UUID.randomUUID(),UUID.randomUUID(),false)
    private val good = row.copy(correct=true,question=UUID.randomUUID(),time=2)
    private fun state(vararg facts: AttemptFact) = analyze(facts.toList(),Instant.EPOCH,false)
    @Test fun lifecycle() {
        val retry = good.copy(question=row.question,ordinal=1)
        assertEquals(MistakeStatus.Active,state(row).entries.single().status)
        assertEquals(MistakeStatus.Practiced,state(row,retry).entries.single().status)
        assertEquals(MistakeStatus.Resolved,state(row,retry,good).entries.single().status)
        val reopened = state(row,retry,good,row.copy(time=3))
        assertEquals(2,reopened.pending.single().count)
        assertEquals(3,reopened.checked)
        assertEquals(1,reopened.corrections)
        assertEquals("33%",reopened.percent)
        assertEquals(Difficulty.Easy,reopened.pending.single().difficulty)
    }
    @Test fun skillsAndFallback() {
        val audio = row.copy(mode="Listening")
        assertEquals(1,state(audio,good).pending.size)
        assertEquals(1,state(audio,good.copy(mode="Listening/text")).pending.size)
        assertTrue(state(audio,good.copy(mode="Listening/audio")).pending.isEmpty())
        assertEquals(0,state(row.copy(mode="Flashcards")).checked)
        assertTrue(state().entries.isEmpty())
        assertTrue(state(row.copy(removed=true)).pending.isEmpty())
    }
    @Test fun dueBeforeFrequent() {
        val other = row.copy(word=UUID.randomUUID(),due=Instant.MAX,language="de")
        assertEquals(row,state(other,other,row).pending.first().last)
        assertEquals(2,state(other,row).entries.size)
    }
}
