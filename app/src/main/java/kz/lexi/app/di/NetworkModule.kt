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

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PublicApi

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides @Singleton fun json(): Json = networkJson()
    @Provides @Singleton @PublicApi fun client(): OkHttpClient = publicClient()
    @Provides @Singleton fun retrofit(@PublicApi client: OkHttpClient, json: Json) =
        RetrofitFactory(client, json)
    @Provides @Singleton fun executor() = NetworkExecutor()
}
