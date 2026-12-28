package kz.lexi.data.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kz.lexi.core.model.Language
import kz.lexi.data.database.entity.*

@RunWith(AndroidJUnit4::class)
class SchemaTest : MemoryFixture() {
    @Test fun schemaAndDaos() = checkRoom {
        val sql = db.openHelper.writableDatabase
        assertEquals(2, sql.version)
        val names = mutableSetOf<String>()
        sql.query("SELECT name FROM sqlite_master WHERE type='table'").use {
            while (it.moveToNext()) names.add(it.getString(0))
        }
        val expected = setOf("users", "user_profiles", "user_settings", "words",
            "word_progress", "learning_sessions", "review_history", "exercise_sessions", "exercise_questions", "exercise_attempts")
        assertEquals(expected, names.filterNot {
            it.startsWith("sqlite_") || it.startsWith("room_") || it == "android_metadata"
        }.toSet())
        assertEquals(8, setOf(db.userDao(), db.userProfileDao(), db.userSettingsDao(),
            db.wordDao(), db.wordProgressDao(), db.learningSessionDao(), db.reviewHistoryDao(),
            db.statisticsDao()).size)
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        assets.open("kz.lexi.data.database.LexiDatabase/1.json").use { assertTrue(it.read() >= 0) }
    }

    @Test fun constraintsAndIndices() = checkRoom {
        db.seed(word(1))
        val sql = db.openHelper.writableDatabase
        sql.query("PRAGMA foreign_keys").use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
        sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        for ((table, count) in mapOf("words" to 2, "learning_sessions" to 1)) {
            var found = 0
            sql.query("PRAGMA index_list($table)").use {
                while (it.moveToNext()) {
                    if (it.getInt(2) == 1 && it.getString(1).startsWith("index_")) found++
                }
            }
            assertEquals(count, found)
        }
    }

    @Test fun metadataAndNullableSettings() = checkRoom {
        db.seed()
        val profile = UserProfileEntity(a, "Test A", meta)
        db.userProfileDao().insert(a, profile)
        assertEquals(profile, db.userProfileDao().observeProfile(a).first())
        val settings = UserSettingsEntity(a, ZoneId.of("Europe/Berlin"), 8, LocalTime.MAX, meta = meta)
        val dao = db.userSettingsDao()
        dao.insert(a, settings)
        assertEquals(settings, dao.observeSettings(a).first())
        assertEquals(0, dao.updateGoal(a, 0, now))
        assertEquals(1, dao.updateReminder(a, null, now))
        assertEquals(settings.copy(reminderTime = null, meta = meta.copy(updatedAt = now)), dao.getSettings(a))
        assertEquals(1, dao.updateTranslationLanguage(a, Language.FRENCH, now.plusNanos(1)))
        assertEquals(Language.FRENCH, dao.getSettings(a)?.translationLanguage)
    }
}

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    @Test fun survivesReopeningOnlyTemporaryFile() = checkRoom {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "lexi-test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, LexiDatabase::class.java, name).build()
        val w = word(1)
        val p = progress(w)
        try {
            val first = open()
            try {
                first.seed(w)
                first.wordProgressDao().insert(a, p)
            } finally {
                first.close()
            }
            val second = open()
            try {
                assertEquals(w, second.wordDao().getWord(a, w.id))
                assertEquals(p, second.wordProgressDao().getProgress(a, w.id))
            } finally {
                second.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        assertFalse(context.getDatabasePath(name).exists())
    }
}
