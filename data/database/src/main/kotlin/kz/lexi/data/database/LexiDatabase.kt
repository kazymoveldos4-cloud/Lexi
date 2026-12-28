package kz.lexi.data.database

import kz.lexi.data.database.entity.ExerciseSessionEntity
import kz.lexi.data.database.entity.ExerciseQuestionEntity
import kz.lexi.data.database.entity.ExerciseAttemptEntity
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import kz.lexi.data.database.configuration.DatabaseConfig
import kz.lexi.data.database.converter.StorageConverters
import kz.lexi.data.database.dao.LearningSessionDao
import kz.lexi.data.database.dao.ReviewHistoryDao
import kz.lexi.data.database.dao.StatisticsDao
import kz.lexi.data.database.dao.UserDao
import kz.lexi.data.database.dao.UserProfileDao
import kz.lexi.data.database.dao.UserSettingsDao
import kz.lexi.data.database.dao.WordDao
import kz.lexi.data.database.dao.WordProgressDao
import kz.lexi.data.database.entity.LearningSessionEntity
import kz.lexi.data.database.entity.ReviewHistoryEntity
import kz.lexi.data.database.entity.UserEntity
import kz.lexi.data.database.entity.UserProfileEntity
import kz.lexi.data.database.entity.UserSettingsEntity
import kz.lexi.data.database.entity.WordEntity
import kz.lexi.data.database.entity.WordProgressEntity

@Database(
    entities = [
        ExerciseSessionEntity::class,
        ExerciseQuestionEntity::class,
        ExerciseAttemptEntity::class,
        UserEntity::class,
        UserProfileEntity::class,
        UserSettingsEntity::class,
        WordEntity::class,
        WordProgressEntity::class,
        LearningSessionEntity::class,
        ReviewHistoryEntity::class,
    ],
    version = DatabaseConfig.VERSION,
    exportSchema = DatabaseConfig.EXPORT_SCHEMA,
)
@TypeConverters(StorageConverters::class)
abstract class LexiDatabase : RoomDatabase() {
    internal abstract fun exerciseDao(): kz.lexi.data.database.dao.ExerciseDao
    abstract fun userDao(): UserDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun userSettingsDao(): UserSettingsDao
    abstract fun wordDao(): WordDao
    abstract fun wordProgressDao(): WordProgressDao
    abstract fun learningSessionDao(): LearningSessionDao
    abstract fun reviewHistoryDao(): ReviewHistoryDao
    abstract fun statisticsDao(): StatisticsDao
}
