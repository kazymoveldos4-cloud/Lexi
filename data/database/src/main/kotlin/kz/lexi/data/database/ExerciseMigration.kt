package kz.lexi.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE UNIQUE INDEX index_review_history_user_id_id ON review_history (user_id, id)")
        db.execSQL("CREATE TABLE exercise_sessions (id TEXT NOT NULL PRIMARY KEY, user_id TEXT NOT NULL, epoch TEXT NOT NULL, language TEXT NOT NULL, catalog_version INTEGER NOT NULL, lesson_id TEXT, learning_session_id TEXT, started_at INTEGER NOT NULL, ended_at INTEGER, status TEXT NOT NULL, FOREIGN KEY (user_id) REFERENCES users (id) ON UPDATE NO ACTION ON DELETE NO ACTION, FOREIGN KEY (user_id, learning_session_id) REFERENCES learning_sessions (user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
        db.execSQL("CREATE UNIQUE INDEX index_exercise_sessions_user_id_id ON exercise_sessions (user_id, id)")
        db.execSQL("CREATE INDEX index_exercise_sessions_user_id_learning_session_id ON exercise_sessions (user_id, learning_session_id)")
        db.execSQL("CREATE INDEX index_exercise_sessions_user_id_epoch_status ON exercise_sessions (user_id, epoch, status)")
        db.execSQL("CREATE TABLE exercise_questions (id TEXT NOT NULL PRIMARY KEY, user_id TEXT NOT NULL, session_id TEXT NOT NULL, position INTEGER NOT NULL, word_id TEXT NOT NULL, mode TEXT NOT NULL, prompt TEXT NOT NULL, expected TEXT NOT NULL, choices TEXT NOT NULL, mask TEXT NOT NULL, draft TEXT NOT NULL, status TEXT NOT NULL, FOREIGN KEY (user_id, session_id) REFERENCES exercise_sessions (user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION, FOREIGN KEY (user_id, word_id) REFERENCES words (user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
        db.execSQL("CREATE UNIQUE INDEX index_exercise_questions_user_id_id ON exercise_questions (user_id, id)")
        db.execSQL("CREATE UNIQUE INDEX index_exercise_questions_user_id_session_id_position ON exercise_questions (user_id, session_id, position)")
        db.execSQL("CREATE INDEX index_exercise_questions_user_id_word_id ON exercise_questions (user_id, word_id)")
        db.execSQL("CREATE TABLE exercise_attempts (id TEXT NOT NULL PRIMARY KEY, user_id TEXT NOT NULL, question_id TEXT NOT NULL, ordinal INTEGER NOT NULL, input TEXT NOT NULL, expected TEXT NOT NULL, correct INTEGER NOT NULL, attempted_at INTEGER NOT NULL, review_id TEXT, FOREIGN KEY (user_id, question_id) REFERENCES exercise_questions (user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION, FOREIGN KEY (user_id, review_id) REFERENCES review_history (user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
        db.execSQL("CREATE UNIQUE INDEX index_exercise_attempts_user_id_question_id_ordinal ON exercise_attempts (user_id, question_id, ordinal)")
        db.execSQL("CREATE INDEX index_exercise_attempts_user_id_review_id ON exercise_attempts (user_id, review_id)")
        db.execSQL("CREATE UNIQUE INDEX index_exercise_attempts_review_id ON exercise_attempts (review_id)")
        db.execSQL("CREATE INDEX index_exercise_attempts_user_id_attempted_at ON exercise_attempts (user_id, attempted_at)")
    }
}
