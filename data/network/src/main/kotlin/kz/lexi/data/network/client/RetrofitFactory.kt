package kz.lexi.data.network.client

import kotlinx.serialization.json.Json
import kz.lexi.data.network.interceptor.BlockedRequest
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class RetrofitFactory(private val client: OkHttpClient, private val json: Json) {
    fun create(baseUrl: String): Retrofit {
        val base = requireNotNull(baseUrl.toHttpUrlOrNull()) { "Invalid API origin" }
        require(base.isHttps && base.username.isEmpty() && base.password.isEmpty() &&
            base.query == null && base.fragment == null && base.encodedPath.endsWith("/"))
        return Retrofit.Builder()
            .baseUrl(base)
            .callFactory { request ->
                val url = request.url
                if (!url.isHttps || url.host != base.host || url.port != base.port) throw BlockedRequest()
                client.newCall(request)
            }
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
