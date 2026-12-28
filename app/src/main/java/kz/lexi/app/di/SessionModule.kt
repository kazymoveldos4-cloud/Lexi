package kz.lexi.app.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import kz.lexi.app.navigation.startupStore
import kz.lexi.app.navigation.studyLanguage
import kz.lexi.app.navigation.CloudPreferences
import kz.lexi.data.repository.sync.*
import kz.lexi.domain.repository.SyncRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kz.lexi.app.BuildConfig
import kz.lexi.core.common.ClockProvider
import kz.lexi.data.database.local.LocalStorage
import kz.lexi.data.network.auth.*
import kz.lexi.data.network.remote.*
import kz.lexi.data.network.client.SupabaseTransport
import kz.lexi.data.network.error.NetworkExecutor
import kz.lexi.data.repository.OfflineUserRepository
import kz.lexi.data.repository.OfflineSettingsRepository
import kz.lexi.domain.repository.UserRepository
import kz.lexi.domain.repository.SettingsRepository
import kz.lexi.data.repository.RepositoryScope
import kz.lexi.data.repository.OfflineLearningRepository
import kz.lexi.data.repository.OfflineStatisticsRepository
import kz.lexi.domain.repository.LearningRepository
import kz.lexi.domain.repository.StatisticsRepository
import kz.lexi.data.repository.DefaultDictionaryRepository
import kz.lexi.data.repository.DictionaryRemoteSource
import kz.lexi.data.repository.LocalWrites
import kz.lexi.data.repository.OfflineWordRepository
import kz.lexi.domain.repository.DictionaryRepository
import kz.lexi.domain.repository.WordRepository
import kz.lexi.data.repository.auth.*
import kz.lexi.domain.repository.AuthRepository

@Module
@InstallIn(SingletonComponent::class)
object SessionModule {
    @Provides fun catalog(scope: RepositoryScope, local: LocalStorage) =
        kz.lexi.data.repository.CatalogRepository(scope, local)

    @Provides @Singleton fun repositoryScope(manager: SessionManager) = RepositoryScope(manager)

    @Provides @Singleton
    fun users(scope: RepositoryScope, local: LocalStorage, remote: UserRemoteSource): UserRepository =
        OfflineUserRepository(scope, local, remote)

    @Provides @Singleton
    fun settings(scope: RepositoryScope, local: LocalStorage, remote: SettingsRemoteSource,
                 @ApplicationContext context: Context): SettingsRepository {
        fun key(owner: java.util.UUID) = stringPreferencesKey("study_$owner")
        return OfflineSettingsRepository(scope, local, remote,
            { owner -> context.startupStore.data.map { it[key(owner)]?.let(::studyLanguage) } },
            { owner, language -> context.startupStore.edit { it[key(owner)] = language.code } })
    }

    @Provides @Singleton
    fun dictionary(scope: RepositoryScope, source: DictionaryRemoteSource): DictionaryRepository =
        DefaultDictionaryRepository(scope, source)

    @Provides @Singleton
    fun words(scope: RepositoryScope, local: LocalStorage, writes: LocalWrites,
              remote: WordRemoteSource, clock: ClockProvider): WordRepository =
        OfflineWordRepository(scope, local, writes, remote, clock)

    @Provides @Singleton
    fun learning(
        scope: RepositoryScope, local: LocalStorage, writes: LocalWrites,
        progress: ProgressRemoteSource, sessions: SessionRemoteSource, reviews: ReviewRemoteSource,
    ): LearningRepository = OfflineLearningRepository(scope, local, writes, progress, sessions, reviews)

    @Provides @Singleton
    fun statistics(scope: RepositoryScope, local: LocalStorage): StatisticsRepository =
        OfflineStatisticsRepository(scope, local)

    @Provides @Singleton fun remote(transport: SupabaseTransport, executor: NetworkExecutor, json: Json, clock: ClockProvider): AuthRemote =
        SupabaseAuth(transport.auth, executor, json, clock)

    @Provides @Singleton fun manager(@ApplicationContext context: Context, remote: AuthRemote, local: LocalStorage, clock: ClockProvider) =
        SessionManager(remote, AndroidSessionVault(context, BuildConfig.SUPABASE_URL), RoomAccounts(local, clock), clock, AndroidBootClock(context))

    @Provides @Singleton fun rest(manager: SessionManager, transport: SupabaseTransport, executor: NetworkExecutor) =
        AccountRest.client(manager, transport, executor)

    @Provides @Singleton fun userRemoteSource(client: RemoteClient) = UserRemoteSource(client)
    @Provides @Singleton fun settingsRemoteSource(client: RemoteClient) = SettingsRemoteSource(client)
    @Provides @Singleton fun wordRemoteSource(client: RemoteClient) = WordRemoteSource(client)
    @Provides @Singleton fun progressRemoteSource(client: RemoteClient) = ProgressRemoteSource(client)
    @Provides @Singleton fun sessionRemoteSource(client: RemoteClient) = SessionRemoteSource(client)
    @Provides @Singleton fun reviewRemoteSource(client: RemoteClient) = ReviewRemoteSource(client)
    @Provides @Singleton fun remoteChanges(client: RemoteClient) = RemoteChanges(client)

    @Provides @Singleton fun preferenceSource(client: RemoteClient) = PreferenceRemoteSource(client)

    @Provides @Singleton
    fun cloud(users: UserRemoteSource, settings: SettingsRemoteSource, words: WordRemoteSource,
              sessions: SessionRemoteSource, progress: ProgressRemoteSource, reviews: ReviewRemoteSource,
              changes: RemoteChanges): CloudRecords =
        RestCloud(users, settings, words, sessions, progress, reviews, changes)

    @Provides @Singleton
    fun sync(scope: RepositoryScope, local: LocalStorage, writes: LocalWrites, cloud: CloudRecords,
             transaction: LocalTransaction, clock: ClockProvider): SyncRepository =
        OfflineSyncRepository(scope, local, writes, cloud, transaction, clock)

    @Provides @Singleton
    fun runner(@ApplicationContext context: Context, scope: RepositoryScope, manager: SessionManager,
               sync: SyncRepository, remote: PreferenceRemoteSource) =
        SyncRunner(manager, sync, PreferenceSync(scope, CloudPreferences(context.startupStore), remote))

    @Provides @Singleton fun auth(remote: AuthRemote, manager: SessionManager): AuthRepository =
        SupabaseAuthRepository(remote, manager)
}
