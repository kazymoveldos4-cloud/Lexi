package kz.lexi.data.network

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kz.lexi.core.common.*
import kz.lexi.data.network.client.*
import kz.lexi.data.network.configuration.*
import kz.lexi.data.network.error.NetworkExecutor
import kz.lexi.data.network.error.RetryPolicy
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.*
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.*
import retrofit2.Response
import retrofit2.http.*

@Serializable
data class Payload(val count: Int, val note: String? = null)

interface TestApi {
    @GET("sample") suspend fun get(): Response<Payload>
    @GET suspend fun dynamic(@Url url: String): Response<Payload>
    @GET("sample") suspend fun headers(@HeaderMap headers: Map<String, String>): Response<Payload>
    @POST("sample") suspend fun post(@Body payload: Payload): Response<Payload>
}

abstract class LocalHttpsTest {
    companion object {
        private val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1").build()
        private val tls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        private val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
    }

    protected val server = MockWebServer()
    // One attempt per call. Retries have their own tests in RetryTest.
    protected val executor = NetworkExecutor(RetryPolicy(retries = 0))
    protected val invalid = AppResult.Failure(ValidationError("response", ValidationError.Reason.INVALID_FORMAT))
    protected fun client(t: Timeouts = Timeouts()) = publicClient(t).newBuilder()
        .sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()
    protected val http = client()
    protected val factory = RetrofitFactory(http, networkJson())

    @Before fun start() {
        server.useHttps(tls.sslSocketFactory(), false)
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
    }
    @After fun stop() {
        http.connectionPool.evictAll()
        server.shutdown()
    }

    protected fun json(text: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(text)

    protected val origin get() = "https://127.0.0.1:${server.port}/"
}

class NetworkTest : LocalHttpsTest() {
    private val api by lazy { service(factory) }
    private fun service(f: RetrofitFactory) = f.create(origin).create(TestApi::class.java)

    @Test fun unknownFieldsAndNullableDefaults() = runBlocking {
        server.enqueue(json("""{"count":0,"extra":true}"""))
        assertEquals(AppResult.Success(Payload(0)), executor.execute { api.get() })
    }

    @Test fun postUsesJsonAndAcceptsVendorJson() = runBlocking {
        server.enqueue(json("""{"count":2,"note":null}""").setHeader("Content-Type", "application/vnd.lexi+json"))
        assertEquals(AppResult.Success(Payload(2)), executor.execute { api.post(Payload(1)) })
        val request = server.takeRequest()
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        assertEquals("""{"count":1}""", request.body.readUtf8())
    }

    @Test fun malformedMissingAndWrongTypeAreInvalid() = runBlocking {
        for (text in listOf("{", "{}", """{"count":false}""", """{"count":null}""")) {
            server.enqueue(json(text))
            assertEquals(invalid, executor.execute { api.get() })
        }
    }

    @Test fun emptyBodyIsNotEmptySearch() = runBlocking {
        for (response in listOf(json(""), MockResponse().setResponseCode(204))) {
            server.enqueue(response)
            assertEquals(invalid, executor.execute { api.get() })
        }
    }

    @Test fun rejectUnexpectedMediaType() = runBlocking {
        server.enqueue(json("""{"count":1}""").setHeader("Content-Type", "text/html"))
        assertEquals(invalid, executor.execute { api.get() })
    }

    @Test fun statusMappingDoesNotExposeBodyOrAssumeSync() = runBlocking {
        for ((status, expected) in mapOf(
            400 to NetworkError.OtherHttp(400), 401 to AuthenticationError.UNAUTHORIZED,
            403 to AuthenticationError.FORBIDDEN, 404 to NetworkError.NotFound,
            408 to NetworkError.Timeout, 409 to NetworkError.OtherHttp(409),
            429 to NetworkError.RateLimited, 500 to NetworkError.Server(500),
        )) {
            server.enqueue(MockResponse().setResponseCode(status).setBody("private detail"))
            assertEquals(AppResult.Failure(expected), executor.execute { api.get() })
        }
    }

    @Test fun transportExceptionsAreSanitized() = runBlocking {
        for (failure in listOf(UnknownHostException(), ConnectException(), IOException("private"))) {
            assertEquals(AppResult.Failure(NetworkError.Offline), executor.execute<Payload> { throw failure })
        }
        assertEquals(AppResult.Failure(NetworkError.Timeout), executor.execute<Payload> { throw SocketTimeoutException() })
        assertEquals(AppResult.Failure(UnknownError), executor.execute<Payload> { throw SSLHandshakeException("private") })
    }

    @Test fun untrustedLocalCertificateFails() = runBlocking {
        val untrusted = service(RetrofitFactory(publicClient(), networkJson()))
        assertEquals(AppResult.Failure(UnknownError), executor.execute { untrusted.get() })
    }

    @Test fun disconnectedSocketIsNotRetried() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(AppResult.Failure(NetworkError.Offline), executor.execute { api.get() })
        assertEquals(1, server.requestCount)
    }

    @Test fun responseTimeout() = runBlocking {
        val fast = service(RetrofitFactory(client(Timeouts(readMs = 500)), networkJson()))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppResult.Failure(NetworkError.Timeout), executor.execute { fast.get() })
    }

    @Test fun cancellationPropagates() = runBlocking {
        val cause = CancellationException("cancel")
        try {
            executor.execute<Payload> { throw cause }
            fail()
        } catch (e: CancellationException) {
            assertSame(cause, e)
        }
    }

    @Test fun cancellingInFlightCancelsOkHttp() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = async(start = CoroutineStart.UNDISPATCHED) { executor.execute { api.get() } }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        withTimeout(5000) {
            while (http.dispatcher.runningCallsCount() > 0) delay(10)
        }
        assertTrue(job.isCancelled)
    }

    @Test fun rejectsUnsafeBaseUrls() {
        for (url in listOf("http://localhost/", "https://user@localhost/", "https://localhost/path",
            "https://localhost/?key=x", "https://localhost/#fragment", "broken")) {
            assertThrows(IllegalArgumentException::class.java) { factory.create(url) }
        }
        assertThrows(IllegalArgumentException::class.java) { Timeouts(callMs = 0) }
    }

    @Test fun blocksCrossOriginAndCleartextOverrides() = runBlocking {
        for (url in listOf("https://localhost:1/", "http://localhost/")) {
            assertEquals(AppResult.Failure(UnknownError), executor.execute { api.dynamic(url) })
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun blocksCredentialsBeforeSending() = runBlocking {
        for (key in listOf("Authorization", "COOKIE", "apiKey", "X-API-Key", "Proxy-Authorization")) {
            assertEquals(AppResult.Failure(UnknownError), executor.execute { api.headers(mapOf(key to "test")) })
        }
        assertEquals(AppResult.Failure(UnknownError), executor.execute { api.dynamic("/?access_token=test") })
        assertEquals(0, server.requestCount)
    }

    @Test fun redirectsAndCookiesDoNotPropagate() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/next")
            .setHeader("Set-Cookie", "sample=1; Path=/"))
        server.enqueue(json("""{"count":1}"""))
        assertEquals(AppResult.Failure(UnknownError), executor.execute { api.get() })
        assertEquals(AppResult.Success(Payload(1)), executor.execute { api.get() })
        assertEquals(0, server.takeRequest().sequenceNumber)
        val second = server.takeRequest()
        assertNull(second.getHeader("Cookie"))
        assertEquals(1, second.sequenceNumber)
    }

    @Test fun postIsNotReplayedOnImmediateRetryAfter() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
        server.enqueue(json("""{"count":2}"""))
        assertEquals(AppResult.Failure(NetworkError.Server(503)), executor.execute { api.post(Payload(1)) })
        assertEquals(1, server.requestCount)
    }
}
