package kz.lexi.data.database

import androidx.room.Room
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kz.lexi.data.database.entity.*
import org.junit.Assert.*
import org.junit.Test

/** Run with exercisePhase=write and then read in separate instrumentation processes. */
class ExerciseProcessTest {
    @Test fun contextIsolationAndConcurrentOpen() = checkRoom {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context,LexiDatabase::class.java).build()
        val spanish = kz.lexi.core.model.Language.SPANISH
        val first = word(301)
        val second = word(302,b)
        val other = word(303,language=spanish)
        try {
            db.seed(first,second,other)
            val store = ExerciseStore(db)
            suspend fun open(w: WordEntity, lesson: String? = null): UUID {
                val id = UUID.randomUUID()
                val learning = kz.lexi.core.model.LearningSession(UUID.randomUUID(),w.userId,w.language,now,null,
                    kz.lexi.core.model.RecordMeta(now,now))
                val row = ExerciseSessionEntity(id,w.userId,"epoch",w.language.code,1,lesson,learning.id,0,null,"open")
                val q = ExerciseQuestionEntity(UUID.randomUUID(),w.userId,id,0,w.id,"Writing","x","y","[]","","","open")
                return store.open(row,listOf(q),learning) { true }
            }
            val concurrent = List(6) { async { open(first) } }.awaitAll().toSet()
            val single = concurrent.single()
            val sessions = listOf(single,open(first,"lesson1"),open(first,"lesson2"),open(second),open(other))
            assertEquals(5,sessions.toSet().size)
            assertEquals(single,open(first))
            assertEquals(sessions[1],open(first,"lesson1"))
            assertNull(store.read(b,single,"epoch"))
            assertNull(store.active(a,"other","en","Writing",null))
            assertEquals(sessions[4],store.active(a,"epoch","es","Writing",null)?.id)
            val q = store.read(a,single,"epoch")!!.current!!
            val note = store.practice(a,"epoch",listOf(q.id),UUID.randomUUID(),1)
            assertEquals(note,store.practice(a,"epoch",listOf(q.id),UUID.randomUUID(),2))
            assertFalse(note in sessions)
            assertEquals("notebook",store.read(a,note,"epoch")!!.session.lessonId)
            assertEquals(single,open(first))
            assertEquals(session().id,db.learningSessionDao().classic(a)?.id)
        } finally { db.close() }
    }

    // Run exercisePhase=write/read in separate processes to exercise real disk recovery.
    @Test fun legacyV2ModesAfterRestart() = checkRoom {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val phase = InstrumentationRegistry.getArguments().getString("exercisePhase","both")
        val name = if (phase == "both") "modes-"+UUID.randomUUID() else "exercise-modes-probe.db"
        val modes = listOf("Quiz","Writing","Listening","Dictation","Blank","Flashcards")
        fun open() = Room.databaseBuilder(context,LexiDatabase::class.java,name).build()
        if (phase != "read") {
            val db = open()
            try {
                val w = word(311)
                db.seed(w)
                val store = ExerciseStore(db)
                for ((index,mode) in modes.withIndex()) {
                    val learning = session().copy(id=UUID(21,index.toLong()))
                    db.learningSessionDao().insert(a,learning)
                    val id = UUID.nameUUIDFromBytes("exercise/$a/probe/${learning.id}".toByteArray())
                    val row = ExerciseSessionEntity(id,a,"probe","en",1,null,learning.id,0,null,"open")
                    val questions = List(3) { pos -> ExerciseQuestionEntity(UUID.randomUUID(),a,id,pos,w.id,
                        mode,"prompt","expected","[]","","","open") }
                    store.create(row,questions)
                    repeat(2) { pos ->
                        store.answer(a,id,"probe",questions[pos].id,0,"wrong",false,now,{true},true) { _,eventId ->
                            db.reviewHistoryDao().insert(a,event(4,w,xp=0).copy(id=eventId,sessionId=learning.id))
                            db.wordProgressDao().insert(a,progress(w,now.plusSeconds(600)))
                        }
                        store.advance(a,id,"probe",questions[pos].id,1,{true}) { error("unexpected finish") }
                    }
                    store.draft(a,"probe",questions.last().id,mode)
                }
            } finally { db.close() }
        }
        if (phase != "write") {
            val db = open()
            try {
                val store = ExerciseStore(db)
                for (mode in modes.reversed()) {
                    val row = checkNotNull(store.active(a,"probe","en",mode,null))
                    val snap = checkNotNull(store.read(a,row.id,"probe"))
                    assertEquals(2,snap.attempts.size)
                    assertEquals(mode,snap.current!!.draft)
                    assertEquals(2,snap.current!!.position)
                    assertEquals(mode,snap.questions.first().mode.substringBefore("/"))
                }
            } finally { db.close(); context.deleteDatabase(name) }
        }
    }

    @Test fun restoresQuestionAndAttemptAfterRestart() = checkRoom {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val phase = InstrumentationRegistry.getArguments().getString("exercisePhase","both")
        val name = if(phase=="both") "process-"+UUID.randomUUID() else "exercise-process-probe.db"
        val id = UUID(3,4)
        val question = UUID(4,5)
        val w = word(123)
        fun open() = Room.databaseBuilder(context,LexiDatabase::class.java,name).addMigrations(MIGRATION_1_2).build()
        if(phase!="read") {
            val db = open()
            try {
                db.seed(w)
                val store = ExerciseStore(db)
                store.create(ExerciseSessionEntity(id,a,"probe","en",1,null,null,0,null,"open"),
                    listOf(ExerciseQuestionEntity(question,a,id,0,w.id,"Quiz","river","өзен","[\"көл\",\"өзен\"]","","","open")))
                store.answer(a,id,"probe",question,0,"көл",false,now,{true}) { _,_ -> error("practice review") }
            } finally { db.close() }
        }
        if(phase!="write") {
            val db = open()
            try {
                val state = ExerciseStore(db).read(a,id,"probe")!!
                assertEquals(question,state.current?.id)
                assertEquals("[\"көл\",\"өзен\"]",state.current?.choices)
                assertEquals("көл",state.attempts.single().input)
                assertNull(state.attempts.single().reviewId)
            } finally { db.close(); context.deleteDatabase(name) }
        }
    }
}
