package kz.lexi.app.di

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kz.lexi.core.common.ClockProvider
import kz.lexi.core.common.IdGenerator

/** Request all infrastructure bindings during debug graph validation. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DebugGraph {
    fun database(): kz.lexi.data.database.LexiDatabase
    fun transactions(): kz.lexi.data.database.transaction.DatabaseTransactions
    fun storage(): kz.lexi.data.database.local.LocalStorage
    fun writes(): kz.lexi.data.repository.LocalWrites
    fun clock(): ClockProvider
    fun ids(): IdGenerator
    @IoDispatcher fun io(): CoroutineDispatcher
    @DefaultDispatcher fun defaultDispatcher(): CoroutineDispatcher
    @MainDispatcher fun main(): CoroutineDispatcher
}
