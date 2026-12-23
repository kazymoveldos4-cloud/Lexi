package kz.lexi.data.network.error

import java.io.IOException
import java.io.InterruptedIOException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kz.lexi.core.common.*
import kz.lexi.data.network.interceptor.BlockedRequest
import kz.lexi.data.network.interceptor.InvalidResponse
import retrofit2.Response

/** For JSON endpoints with a required response body. Empty search results are a valid payload. */
class NetworkExecutor {
    suspend fun <T : Any> execute(
        onError: (Response<*>) -> AppError = { classifyHttpError(it.code()) },
        request: suspend () -> Response<T>,
    ): AppResult<T> {
        val invalid = ValidationError("response", ValidationError.Reason.INVALID_FORMAT)
        return try {
            currentCoroutineContext().ensureActive()
            val response = request()
            currentCoroutineContext().ensureActive()
            if (!response.isSuccessful) {
                try { AppResult.Failure(onError(response)) } finally { response.errorBody()?.close() }
            } else response.body()?.let { AppResult.Success(it) } ?: AppResult.Failure(invalid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SerializationException) {
            currentCoroutineContext().ensureActive()
            AppResult.Failure(invalid)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            AppResult.Failure(when (e) {
                is InterruptedIOException -> NetworkError.Timeout
                is SSLException, is BlockedRequest -> UnknownError
                is InvalidResponse -> invalid
                else -> NetworkError.Offline
            })
        }
    }
}
