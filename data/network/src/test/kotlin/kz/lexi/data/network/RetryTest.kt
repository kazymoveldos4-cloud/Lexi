package kz.lexi.data.network

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.*
import kz.lexi.core.common.*
import kz.lexi.data.network.error.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test

class RetryTest : LocalHttpsTest() {
    private val api by lazy { factory.create(origin).create(TestApi::class.java) }
    private val retrying = NetworkExecutor(RetryPolicy(baseMs = 10, budgetMs = 1500))
    private suspend fun read() = retrying.read { api.get() }
    private fun status(code: Int, after: String? = null) = server.enqueue(
        MockResponse().setResponseCode(code).apply { after?.let { setHeader("Retry-After", it) } })
    private val ok = AppResult.Success(Payload(1))
    private fun success() = server.enqueue(json("""{"count":1}"""))

    @Test fun temporaryGatewayErrorsRecover() = runBlocking {
        for (code in listOf(502, 503, 504)) {
            status(code)
            success()
            assertEquals(ok, read())
        }
        assertEquals(6, server.requestCount)
    }

    @Test fun droppedConnectionRecovers() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        success()
        assertEquals(ok, read())
        assertEquals(2, server.requestCount)
    }

    @Test fun attemptsAreLimited() = runBlocking {
        repeat(5) { status(503) }
        assertEquals(AppResult.Failure(NetworkError.Server(503)), read())
        assertEquals(3, server.requestCount)
    }

    @Test fun finalStatusesAreNotRepeated() = runBlocking {
        for (code in listOf(400, 401, 403, 404, 409, 429, 500)) {
            status(code)
            assertEquals(AppResult.Failure(classifyHttpError(code)), read())
        }
        assertEquals(7, server.requestCount)
    }

    @Test fun retryAfterIsRespected() = runBlocking {
        status(429, "1")
        success()
        val started = System.nanoTime()
        assertEquals(ok, read())
        assertTrue(System.nanoTime() - started >= TimeUnit.SECONDS.toNanos(1))
    }

    @Test fun longOrUnreadableRetryAfterStopsAttempts() = runBlocking {
        for (value in listOf("60", "999999", "-1", "Wed, 30 Dec 2026 07:28:00 GMT")) {
            status(503, value)
            assertEquals(AppResult.Failure(NetworkError.Server(503)), read())
        }
        assertEquals(4, server.requestCount)
    }

    @Test fun immediateRetryAfterStaysBounded() = runBlocking {
        repeat(9) { status(503, "0") }
        assertEquals(AppResult.Failure(NetworkError.Server(503)), read())
        assertTrue(server.requestCount <= 3)
    }

    @Test fun permanentTransportFailuresAreNotRepeated() = runBlocking {
        for ((failure, error) in listOf(
            UnknownHostException() to NetworkError.Offline, SocketTimeoutException() to NetworkError.Timeout,
            SSLHandshakeException("private") to UnknownError)) {
            var calls = 0
            assertEquals(AppResult.Failure(error), retrying.read<Payload> { calls++; throw failure })
            assertEquals(1, calls)
        }
        for (failure in listOf(ConnectException(), IOException())) {
            var calls = 0
            assertEquals(AppResult.Failure(NetworkError.Offline), retrying.read<Payload> { calls++; throw failure })
            assertEquals(3, calls)
        }
    }

    @Test fun budgetStopsSlowFailures() = runBlocking {
        var calls = 0
        NetworkExecutor(RetryPolicy(baseMs = 10, budgetMs = 100)).read<Payload> {
            calls++
            delay(150)
            throw IOException()
        }
        assertEquals(1, calls)
    }

    @Test fun cancellationInterruptsPause() = runBlocking {
        val patient = NetworkExecutor(RetryPolicy(baseMs = 60_000, budgetMs = 200_000))
        var calls = 0
        val job = launch(start = CoroutineStart.UNDISPATCHED) { patient.read<Payload> { calls++; throw IOException() } }
        withTimeout(2000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
        assertEquals(1, calls)
    }

    @Test fun writesStaySingle() = runBlocking {
        status(503)
        assertEquals(AppResult.Failure(NetworkError.Server(503)), retrying.execute { api.post(Payload(1)) })
        assertEquals(1, server.requestCount)
    }
}
