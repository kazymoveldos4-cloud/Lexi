package kz.lexi.app.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kz.lexi.core.common.ClockProvider
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.database.LexiDatabaseFactory
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.database.transaction.DatabaseTransactions
import kz.lexi.data.repository.LocalWrites
import kz.lexi.data.repository.sync.LocalTransaction
import androidx.room.withTransaction

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): LexiDatabase =
        LexiDatabaseFactory.create(context)

    @Provides @Singleton
    fun transactions(db: LexiDatabase): DatabaseTransactions = DatabaseTransactions(db)

    @Provides @Singleton
    fun storage(db: LexiDatabase, transactions: DatabaseTransactions, clock: ClockProvider) =
        LocalStorage(db, transactions, clock)

    @Provides @Singleton
    fun writes(transactions: DatabaseTransactions) = LocalWrites(transactions)

    @Provides @Singleton
    fun unit(db: LexiDatabase) = LocalTransaction { block -> db.withTransaction { block() } }
}
