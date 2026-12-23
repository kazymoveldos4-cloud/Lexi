package kz.lexi.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kz.lexi.data.network.client.RetrofitFactory
import kz.lexi.data.network.client.publicClient
import kz.lexi.data.network.configuration.networkJson
import kz.lexi.data.network.error.NetworkExecutor
import okhttp3.OkHttpClient
import kz.lexi.data.network.api.dictionary.DictionaryApi
import kz.lexi.data.network.api.translation.TranslationApi
import kz.lexi.data.network.datasource.EnglishSource
import kz.lexi.data.network.datasource.TranslationSource
import kz.lexi.data.repository.DictionaryRemoteSource
import retrofit2.Retrofit

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EnglishDictionary

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class KazakhTranslation

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicApi

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides @Singleton fun supabase(json: Json) = kz.lexi.data.network.client.SupabaseTransport(
        kz.lexi.app.BuildConfig.SUPABASE_URL, kz.lexi.app.BuildConfig.SUPABASE_PUBLISHABLE_KEY, json,
    )

    @Provides @Singleton @EnglishDictionary
    fun dictionary(factory: RetrofitFactory) = factory.create("https://api.dictionaryapi.dev/")

    @Provides @Singleton @KazakhTranslation
    fun translation(json: Json) = RetrofitFactory(publicClient(), json).create("https://api.mymemory.translated.net/")

    @Provides @Singleton fun dictionaryApi(@EnglishDictionary retrofit: Retrofit): DictionaryApi =
        retrofit.create(DictionaryApi::class.java)

    @Provides @Singleton fun translationApi(@KazakhTranslation retrofit: Retrofit): TranslationApi =
        retrofit.create(TranslationApi::class.java)

    @Provides @Singleton fun english(api: DictionaryApi, executor: NetworkExecutor) =
        EnglishSource(api, executor)

    @Provides @Singleton fun translator(api: TranslationApi, executor: NetworkExecutor) =
        TranslationSource(api, executor)

    @Provides @Singleton fun lookup(translator: TranslationSource, english: EnglishSource) =
        DictionaryRemoteSource(translator, english)

    @Provides @Singleton fun json(): Json = networkJson()
    @Provides @Singleton @PublicApi fun client(): OkHttpClient = publicClient()
    @Provides @Singleton fun retrofit(@PublicApi client: OkHttpClient, json: Json) =
        RetrofitFactory(client, json)
    @Provides @Singleton fun executor() = NetworkExecutor()
}
