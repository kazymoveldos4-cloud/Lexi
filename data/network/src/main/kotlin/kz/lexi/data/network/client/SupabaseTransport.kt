package kz.lexi.data.network.client

import kotlinx.serialization.json.Json
import kz.lexi.data.network.interceptor.BlockedRequest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import retrofit2.Retrofit

/** No user session in Stage 3.3. Never share this client with dictionary providers. */
class SupabaseTransport(url: String, key: String, json: Json) {
    val rest: Retrofit? = if (url.isEmpty() && key.isEmpty()) null else {
        require(url.matches(Regex("https://[a-z0-9]{20}[.]supabase[.]co/?"))) { "Invalid Supabase URL" }
        require(key.matches(Regex("sb_publishable_[A-Za-z0-9_-]{20,128}"))) { "Invalid publishable key" }
        val origin = url.toHttpUrl()
        val client = clientBuilder().addInterceptor { chain ->
            chain.proceed(chain.request().forSupabase(origin, key))
        }.build()
        RetrofitFactory(client, json).create("${origin}rest/v1/")
    }
}

internal fun Request.forSupabase(origin: HttpUrl, key: String): Request {
    if (!url.isHttps || url.host != origin.host || url.port != origin.port ||
        url.username.isNotEmpty() || url.password.isNotEmpty() ||
        method != "GET" || !url.encodedPath.startsWith("/rest/v1/") ||
        headers.names().any { it.lowercase() in setOf("host", "authorization", "cookie", "apikey", "proxy-authorization") }
    ) throw BlockedRequest()
    return newBuilder().header("apikey", key).build()
}
