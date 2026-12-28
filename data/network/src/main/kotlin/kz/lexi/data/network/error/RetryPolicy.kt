package kz.lexi.data.network.error

import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.random.Random
import kz.lexi.data.network.interceptor.BlockedRequest
import kz.lexi.data.network.interceptor.InvalidResponse
import retrofit2.Response

/**
 * Bounded retries for safe reads. No new attempt starts later than [budgetMs] after the first one.
 * Zero [retries] disables the policy.
 */
data class RetryPolicy(val retries: Int = 2, val baseMs: Long = 300, val budgetMs: Long = 10_000) {
    init { require(retries in 0..3 && baseMs > 0 && budgetMs > 0) }

    /** Pause before the next attempt, or null when the result is final. */
    internal fun pause(attempt: Int, elapsedMs: Long, response: Response<*>): Long? {
        // OkHttp has already replayed a 503 with Retry-After: 0.
        if (response.raw().priorResponse != null) return null
        val header = response.headers()["Retry-After"]
        val requested = header?.trim()?.toLongOrNull()?.takeIf { it in 0..3600 }?.times(1000)
        // An HTTP date or an excessive delay must not be shortened.
        if (header != null && requested == null) return null
        return when (response.code()) {
            // Without an explicit delay another request only consumes the remaining quota.
            429 -> requested?.let { within(attempt, elapsedMs, it) }
            502, 503, 504 -> within(attempt, elapsedMs, requested ?: 0)
            else -> null
        }
    }

    internal fun pause(attempt: Int, elapsedMs: Long, failure: IOException): Long? = when (failure) {
        // A timeout has already used the waiting time. A missing host means there is no network.
        is InterruptedIOException, is UnknownHostException -> null
        is SSLException, is BlockedRequest, is InvalidResponse -> null
        else -> within(attempt, elapsedMs, 0)
    }

    private fun within(attempt: Int, elapsedMs: Long, requestedMs: Long): Long? {
        if (attempt >= retries) return null
        val backoff = baseMs shl attempt
        val pause = maxOf(requestedMs, backoff / 2 + Random.nextLong(backoff / 2 + 1))
        return pause.takeIf { elapsedMs + it <= budgetMs }
    }
}
