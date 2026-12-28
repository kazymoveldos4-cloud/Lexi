package kz.lexi.data.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Context
import java.util.UUID
import kotlinx.coroutines.*
import kz.lexi.data.database.entity.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ExerciseMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
        LexiDatabase::class.java.canonicalName!!, FrameworkSQLiteOpenHelperFactory())

    @Test fun preservesAllSevenTablesAndValidatesAgainstExportedV2() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-"+UUID.randomUUID()
        val values = linkedMapOf(
            "users" to "'a','1','2',NULL,'PENDING'",
            "user_profiles" to "'a','Mint','1','2',NULL,'PENDING'",
            "user_settings" to "'a','UTC',10,NULL,'kk','1','2',NULL,'PENDING'",
            "words" to "'w','a','en','word','сөз','kk',NULL,NULL,NULL,'word','сөз','w','1','2',NULL,'PENDING'",
            "word_progress" to "'a','w',1,0,10,'3',NULL,'1','2',NULL,'PENDING'",
            "learning_sessions" to "'s','a','en','1',NULL,'1','2',NULL,'PENDING'",
            "review_history" to "'r','a','s','w','GOOD',10,'2','1','2',NULL,'PENDING'"
        )
        fun rows(sql: androidx.sqlite.db.SupportSQLiteDatabase) = values.keys.associateWith { table ->
            sql.query("SELECT * FROM "+table).use { cursor ->
                assertTrue(cursor.moveToFirst())
                (0 until cursor.columnCount).map { cursor.getString(it) }
            }
        }
        try {
            val before = helper.createDatabase(name,1).use { sql ->
                values.forEach { (table,data) -> sql.execSQL("INSERT INTO "+table+" VALUES ("+data+")") }
                rows(sql)
            }
            helper.runMigrationsAndValidate(name,2,true,MIGRATION_1_2).use { sql ->
                assertEquals(before,rows(sql))
                sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
                sql.query("SELECT SUM(earned_xp) FROM review_history").use { assertTrue(it.moveToFirst()); assertEquals(10,it.getInt(0)) }
            }
        } finally { context.deleteDatabase(name) }
    }
}

class ExerciseTransactionTest {
    @Test fun completeAllModesAndReadXpTwice() = checkRoom {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (mode in listOf("Flashcards","Writing","Listening","Dictation","Quiz","Blank")) {
            val db = Room.inMemoryDatabaseBuilder(context,LexiDatabase::class.java).build()
            try {
                val w = word(101)
                db.seed(w)
                val store = ExerciseStore(db)
                val id = UUID.randomUUID()
                val key = UUID.randomUUID()
                val row = ExerciseSessionEntity(id,a,"epoch","en",1,null,session().id,0,null,"open")
                val q = ExerciseQuestionEntity(key,a,id,0,w.id,mode,"сөз","word","[]","","","open")
                store.create(row,listOf(q))
                var writes = 0
                repeat(2) {
                    store.answer(a,id,"epoch",key,0,if(mode=="Flashcards") "GOOD" else "word",true,now,{true}) { _,eventId ->
                        writes++
                        db.reviewHistoryDao().insert(a,event(1,w,xp=10).copy(id=eventId))
                        db.wordProgressDao().insert(a,progress(w))
                    }
                }
                var finishes = 0
                repeat(2) {
                    store.advance(a,id,"epoch",key,now.toEpochMilli(),{true}) { finishes++ }
                    val result = checkNotNull(store.read(a,id,"epoch"))
                    assertNull(result.current)
                    assertNotNull(result.session.endedAt)
                    assertEquals(1,result.attempts.size)
                    assertEquals(10L,result.earnedXp)
                }
                assertEquals(1,writes)
                assertEquals(1,finishes)
            } finally { db.close() }
        }
    }

    @Test fun rollbackRaceReplayReopenAndIsolation() = checkRoom {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "attempt-"+UUID.randomUUID()
        fun open() = Room.databaseBuilder(context,LexiDatabase::class.java,name).addMigrations(MIGRATION_1_2).build()
        suspend fun withDatabase(block: suspend (LexiDatabase) -> Unit) {
            val db = open()
            try { block(db) } finally { db.close() }
        }
        val w = word(101)
        val question = UUID.randomUUID()
        val id = UUID.randomUUID()
        val row = ExerciseSessionEntity(id,a,"epoch","en",1,null,session().id,0,null,"open")
        val q = ExerciseQuestionEntity(question,a,id,0,w.id,"Writing","сөз","word","[]","","","open")
        try {
            withDatabase { db ->
                db.seed(w)
                val store = ExerciseStore(db)
                store.create(row,listOf(q))
                suspend fun send(crash: Boolean) = store.answer(a,id,"epoch",question,0,"wrong",false,now,{true}) { _, eventId ->
                    db.reviewHistoryDao().insert(a,event(1,w,xp=0).copy(id=eventId))
                    db.wordProgressDao().insert(a,progress(w))
                    if(crash) throw IllegalStateException("injected")
                }
                try { send(true); fail("expected rollback") } catch(e: IllegalStateException) { assertEquals("injected",e.message) }
                assertNull(db.wordProgressDao().getProgress(a,w.id))
                assertTrue(store.read(a,id,"epoch")!!.attempts.isEmpty())
                coroutineScope { List(4) { async { send(false) } }.awaitAll() }
                send(false)
                store.answer(a,id,"epoch",question,1,"word",true,now,{true}) { _,_ -> error("practice wrote XP") }
            }
            withDatabase { db ->
                val store = ExerciseStore(db)
                val s = store.read(a,id,"epoch")!!
                assertEquals(listOf("wrong","word"),s.attempts.map { it.input })
                assertEquals(1,s.attempts.count { it.reviewId != null })
                assertEquals("сөз",s.current?.prompt)
                assertNull(store.read(b,id,"epoch"))
                assertNull(store.read(a,id,"other"))
            }
        } finally { context.deleteDatabase(name) }
    }
}
