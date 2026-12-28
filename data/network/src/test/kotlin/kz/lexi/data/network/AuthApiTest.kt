package kz.lexi.data.network

import java.time.Instant
import kotlinx.coroutines.runBlocking
import kz.lexi.core.common.*
import kz.lexi.data.network.client.*
import kz.lexi.data.network.configuration.*
import kz.lexi.data.network.auth.*
import org.junit.Assert.*
import org.junit.Test

class AuthApiTest : LocalHttpsTest() {
    private val id = "11111111-1111-4111-8111-111111111111"
    private val email = "test@example.invalid"
    private val api by lazy {
        SupabaseAuth(factory.create(origin).create(AuthApi::class.java), executor, networkJson(),
            ClockProvider { Instant.ofEpochSecond(1000) })
    }

    @Test fun pendingThenConfirmed() = runBlocking {
        server.enqueue(json("""{"id":"$id"}"""))
        assertEquals(AppResult.Success(null), api.signup(email, "local-test"))
        assertEquals("/signup", server.takeRequest().path)
        server.enqueue(json("""{"user":{"id":"$id"},"access_token":"a","refresh_token":"r","expires_in":3600}"""))
        val verified = api.verify(email, "123456", false)
        assertEquals(id, (verified as AppResult.Success).value.owner.toString())
        assertTrue(server.takeRequest().body.readUtf8().contains("signup"))
    }

    @Test fun credentialsAreScoped() {
        val origin = okhttp3.Request.Builder().url("https://example.invalid/").build().url
        val request = okhttp3.Request.Builder().url("https://example.invalid/rest/v1/words?user_id=eq.$id")
            .header("Authorization", "Bearer access").build()
        val scoped = request.scoped(origin, "public", "rest/v1/")
        assertEquals("public", scoped.header("apikey"))
        assertEquals("Bearer access", scoped.header("Authorization"))
        for (bad in listOf("https://other.invalid/rest/v1/words", "https://example.invalid/auth/v1/user",
            "http://example.invalid/rest/v1/words?user_id=eq.$id",
            "https://example.invalid/rest/v1/words", "https://example.invalid/rest/v1/words?user_id=neq.$id",
            "https://example.invalid/rest/v1/owner_clock?user_id=eq.$id")) {
            assertTrue(runCatching {
                request.newBuilder().url(bad).build().scoped(origin, "public", "rest/v1/")
            }.isFailure)
        }
    }

    @Test fun failedGrants() = runBlocking {
        for ((code, error) in listOf("invalid_credentials" to AuthenticationError.UNAUTHORIZED,
            "email_not_confirmed" to AuthenticationError.FORBIDDEN,
            "over_email_send_rate_limit" to NetworkError.RateLimited)) {
            server.enqueue(json("""{"error_code":"$code"}""").setResponseCode(400))
            assertEquals(AppResult.Failure(error), api.login(email, "invalid"))
        }
        server.enqueue(json("{"))
        assertTrue(api.login(email, "invalid") is AppResult.Failure)
    }
}
