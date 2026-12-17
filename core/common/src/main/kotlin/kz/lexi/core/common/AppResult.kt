package kz.lexi.core.common

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>

    fun <R> map(transform: (T) -> R): AppResult<R> = when (this) {
        is Success -> Success(transform(value))
        is Failure -> this
    }
}

sealed interface AppError
data object NoResult : AppError
data object UnknownError : AppError

sealed interface NetworkError : AppError {
    data object Offline : NetworkError
    data object Timeout : NetworkError
    data object NotFound : NetworkError
    data object RateLimited : NetworkError
    data class Server(val status: Int) : NetworkError {
        init { require(status in 500..599) }
    }
    data class OtherHttp(val status: Int) : NetworkError {
        init { require(status in 400..499 && status !in setOf(401, 403, 404, 408, 429)) }
    }
}

enum class AuthenticationError : AppError { UNAUTHORIZED, FORBIDDEN }
data class ValidationError(val field: String, val reason: Reason) : AppError {
    enum class Reason { REQUIRED, INVALID_FORMAT, OUT_OF_RANGE }
    init { require(field.isNotBlank()) }
}
enum class StorageError : AppError { READ, WRITE, FULL, CORRUPTED }
enum class SyncError : AppError { CONFLICT, REJECTED }

/** Only for failed HTTP responses. Interpret provider-specific conflicts in the adapter. */
fun classifyHttpError(status: Int): AppError = when (status) {
    401 -> AuthenticationError.UNAUTHORIZED
    403 -> AuthenticationError.FORBIDDEN
    404 -> NetworkError.NotFound
    408 -> NetworkError.Timeout
    429 -> NetworkError.RateLimited
    in 500..599 -> NetworkError.Server(status)
    in 400..499 -> NetworkError.OtherHttp(status)
    else -> UnknownError
}
