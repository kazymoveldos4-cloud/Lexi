package kz.lexi.data.network.client

import kotlinx.serialization.json.Json
import kz.lexi.data.network.auth.AuthApi
import kz.lexi.data.network.interceptor.BlockedRequest
import kz.lexi.data.network.remote.PostgrestApi
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Retrofit

class SupabaseTransport(url: String, key: String, json: Json) {
    internal var authenticated: PostgrestApi? = null
        private set
    var auth: AuthApi? = null
        private set

    val rest: Retrofit? = if (url.isEmpty() && key.isEmpty()) null else {
        require(url.matches(Regex("https://[a-z0-9]{20}[.]supabase[.]co/?"))) { "Invalid Supabase URL" }
        require(key.matches(Regex("sb_publishable_[A-Za-z0-9_-]{20,128}"))) { "Invalid publishable key" }
        val origin = url.toHttpUrl()
        fun scoped(path: String): Retrofit {
            val scoped = clientBuilder().addInterceptor { chain ->
                chain.proceed(chain.request().scoped(origin, key, path))
            }.build()
            return RetrofitFactory(scoped, json).create("$origin$path")
        }
        auth = scoped("auth/v1/").create(AuthApi::class.java)
        authenticated = scoped("rest/v1/").create(PostgrestApi::class.java)
        val client = clientBuilder().addInterceptor { chain ->
            chain.proceed(chain.request().forSupabase(origin, key))
        }.build()
        RetrofitFactory(client, json).create("${origin}rest/v1/")
    }
}

internal fun Request.scoped(origin: HttpUrl, key: String, path: String): Request {
    if (!url.isHttps || url.host != origin.host || url.port != origin.port ||
        url.username.isNotEmpty() || url.password.isNotEmpty() || !url.encodedPath.startsWith("/$path") ||
        headers.names().any { it.lowercase() in setOf("host", "cookie", "apikey", "proxy-authorization") }
    ) throw BlockedRequest()
    val route = url.encodedPath.removePrefix("/$path")
    val auth = path == "auth/v1/"
    val needsToken = !auth || route == "user" || route == "logout"
    val bearer = headers("Authorization")
    if (if (needsToken) bearer.size != 1 || !bearer.single().startsWith("Bearer ") else bearer.isNotEmpty())
        throw BlockedRequest()
    if (!auth) {
        val allowed = when (method) {
            "GET" -> route in setOf("user_profiles", "user_settings", "words", "word_progress",
                "learning_sessions", "review_history", "learning_preferences") &&
                url.queryParameter("user_id")?.startsWith("eq.") == true
            "POST" -> route in setOf("user_profiles", "user_settings", "words", "learning_sessions",
                "learning_preferences", "rpc/commit_review", "rpc/finish_session")
            "PATCH" -> route in setOf("user_profiles", "user_settings", "words", "learning_preferences") &&
                url.queryParameter("user_id")?.startsWith("eq.") == true &&
                url.queryParameter("server_revision")?.startsWith("eq.") == true &&
                (route != "words" || url.queryParameter("id")?.startsWith("eq.") == true)
            else -> false
        }
        if (path != "rest/v1/" || !allowed) throw BlockedRequest()
    }
    if (auth && when (route) {
            "user" -> method !in setOf("GET", "PUT")
            "signup", "verify", "token", "logout", "recover", "resend" -> method != "POST"
            else -> true
        }) throw BlockedRequest()
    val builder = newBuilder().header("apikey", key)
    val payload = body
    if (payload != null) builder.method(method, object : RequestBody() {
        override fun contentType() = payload.contentType()
        override fun contentLength() = payload.contentLength()
        override fun writeTo(sink: BufferedSink) = payload.writeTo(sink)
        override fun isOneShot() = true
    })
    return builder.build()
}

internal fun Request.forSupabase(origin: HttpUrl, key: String): Request {
    if (!url.isHttps || url.host != origin.host || url.port != origin.port ||
        url.username.isNotEmpty() || url.password.isNotEmpty() ||
        method != "GET" || !url.encodedPath.startsWith("/rest/v1/") ||
        headers.names().any { it.lowercase() in setOf("host", "authorization", "cookie", "apikey", "proxy-authorization") }
    ) throw BlockedRequest()
    return newBuilder().header("apikey", key).build()
}
