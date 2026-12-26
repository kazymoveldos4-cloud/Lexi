package kz.lexi.data.database

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kz.lexi.data.database.entity.*
import org.junit.Assert.*
import org.junit.Test

/** Run with exercisePhase=write and then read in separate instrumentation processes. */
class ExerciseProcessTest {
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
