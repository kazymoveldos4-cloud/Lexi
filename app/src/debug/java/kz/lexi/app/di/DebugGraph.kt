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
    fun learningRepository(): kz.lexi.domain.repository.LearningRepository
    fun statisticsRepository(): kz.lexi.domain.repository.StatisticsRepository
    fun wordRepository(): kz.lexi.domain.repository.WordRepository
    fun dictionaryRepository(): kz.lexi.domain.repository.DictionaryRepository
    fun userRepository(): kz.lexi.domain.repository.UserRepository
    fun settingsRepository(): kz.lexi.domain.repository.SettingsRepository
    fun userRemoteSource(): kz.lexi.data.network.remote.UserRemoteSource
    fun settingsRemoteSource(): kz.lexi.data.network.remote.SettingsRemoteSource
    fun wordRemoteSource(): kz.lexi.data.network.remote.WordRemoteSource
    fun progressRemoteSource(): kz.lexi.data.network.remote.ProgressRemoteSource
    fun sessionRemoteSource(): kz.lexi.data.network.remote.SessionRemoteSource
    fun reviewRemoteSource(): kz.lexi.data.network.remote.ReviewRemoteSource
    fun remoteChanges(): kz.lexi.data.network.remote.RemoteChanges
    fun syncRepository(): kz.lexi.domain.repository.SyncRepository
    fun syncRunner(): kz.lexi.data.repository.sync.SyncRunner
    fun supabase(): kz.lexi.data.network.client.SupabaseTransport
    @EnglishDictionary fun dictionaryRetrofit(): retrofit2.Retrofit
    @KazakhTranslation fun translationRetrofit(): retrofit2.Retrofit
    fun dictionaryRemote(): kz.lexi.data.repository.DictionaryRemoteSource
    fun json(): kotlinx.serialization.json.Json
    @PublicApi fun publicClient(): okhttp3.OkHttpClient
    fun retrofitFactory(): kz.lexi.data.network.client.RetrofitFactory
    fun networkExecutor(): kz.lexi.data.network.error.NetworkExecutor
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
