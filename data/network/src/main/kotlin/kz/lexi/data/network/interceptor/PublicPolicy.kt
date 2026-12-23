package kz.lexi.data.network.interceptor

import java.io.IOException
import okhttp3.*
import okio.BufferedSink

internal class InvalidResponse : IOException()
internal class BlockedRequest : IOException()

private val sensitiveNames = setOf(
    "authorization", "proxyauthorization", "cookie", "cookie2", "apikey", "xapikey",
    "accesstoken", "refreshtoken", "token", "key", "xauthtoken", "xclientinfo",
)

private fun sensitive(name: String) =
    name.lowercase().replace("-", "").replace("_", "") in sensitiveNames

internal object PublicPolicy : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            request.headers.names().any { sensitive(it) || it.equals("Host", true) } ||
            url.queryParameterNames.any(::sensitive)
        ) throw BlockedRequest()

        // Prevent follow-ups such as HTTP 503 with Retry-After: 0 from replaying a POST.
        val body = request.body
        val safe = if (body != null && request.method !in setOf("GET", "HEAD")) {
            request.newBuilder().method(request.method, object : RequestBody() {
                override fun contentType() = body.contentType()
                override fun contentLength() = body.contentLength()
                override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
                override fun isOneShot() = true
            }).build()
        } else request
        val response = chain.proceed(safe)
        if (response.isSuccessful && response.code !in setOf(204, 205)) {
            val type = response.body?.contentType()
            if (type == null || type.type != "application" ||
                (type.subtype != "json" && !type.subtype.endsWith("+json"))
            ) {
                response.close()
                throw InvalidResponse()
            }
        }
        return response
    }
}
