package kz.lexi.data.database

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import kz.lexi.data.database.configuration.DatabaseConfig

object LexiDatabaseFactory {
    private val migrations = arrayOf<Migration>(MIGRATION_1_2)

    /** Call once from the application-scoped provider. The caller owns the database. */
    fun create(context: Context): LexiDatabase =
        Room.databaseBuilder(context.applicationContext, LexiDatabase::class.java, DatabaseConfig.NAME)
            .addMigrations(*migrations)
            .build()
}
