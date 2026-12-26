package kz.lexi.data.network.remote

import java.time.DateTimeException
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*
import kz.lexi.core.common.*
import kz.lexi.data.network.client.SupabaseTransport
import kz.lexi.data.network.error.NetworkExecutor
import retrofit2.Response

interface OwnerAccess {
    suspend fun <T> authorized(
        owner: UUID,
        block: suspend (access: String, active: () -> Boolean) -> AppResult<T>,
    ): AppResult<T>

    /**
     * Replaces an access token that the server rejected before its local expiry.
     * Returns a token of the same session, or a failure when the token must not be replaced.
     */
    suspend fun renew(owner: UUID, rejected: String): AppResult<String> =
        AppResult.Failure(AuthenticationError.UNAUTHORIZED)
}

internal class Rejected(val reason: AppError) : RuntimeException()
internal fun fail(error: AppError): Nothing = throw Rejected(error)
internal fun invalid(): Nothing = fail(ValidationError("response", ValidationError.Reason.INVALID_FORMAT))
private fun error(response: Response<*>): AppError {
    val status = response.code()
    if (status in listOf(401, 403, 408, 429) || status >= 500) return classifyHttpError(status)
    val raw = response.errorBody()?.use { it.string() }.orEmpty()
    val code = try {
        (Json.parseToJsonElement(raw) as? JsonObject)?.get("code")?.let { (it as? JsonPrimitive)?.content }
    } catch (_: IllegalArgumentException) { null }
    return when (code) {
        "42501" -> AuthenticationError.FORBIDDEN
        "PGRST301", "PGRST303" -> AuthenticationError.UNAUTHORIZED
        "PGRST202", "PGRST205", "42883" -> NetworkError.NotFound
        "23505", "PT409", "40001", "40P01" -> SyncError.CONFLICT
        "23502", "23503", "23514", "22023", "22P02", "428C9" -> SyncError.REJECTED
        else -> if (status == 409) SyncError.CONFLICT else classifyHttpError(status)
    }
}

class RemoteClient internal constructor(
    private val api: PostgrestApi?,
    private val executor: NetworkExecutor,
    private val access: OwnerAccess,
) {
    constructor(transport: SupabaseTransport, executor: NetworkExecutor, access: OwnerAccess) :
        this(transport.authenticated, executor, access)

    internal suspend fun <T> run(owner: UUID, action: suspend Calls.() -> T): AppResult<T> {
        val service = api ?: return AppResult.Failure(NetworkError.NotFound)
        return access.authorized(owner) { token, active ->
            try {
                val output = Calls(owner, service, executor, access, token, active).action()
                currentCoroutineContext().ensureActive()
                if (!active()) fail(AuthenticationError.UNAUTHORIZED)
                AppResult.Success(output)
            } catch (e: Rejected) {
                AppResult.Failure(e.reason)
            } catch (_: IllegalArgumentException) {
                malformed()
            } catch (_: DateTimeException) {
                malformed()
            } catch (_: ArithmeticException) {
                malformed()
            }
        }
    }

    private fun malformed() = AppResult.Failure(ValidationError("response", ValidationError.Reason.INVALID_FORMAT))
}

internal class Calls(
    val owner: UUID,
    val api: PostgrestApi,
    private val executor: NetworkExecutor,
    private val access: OwnerAccess,
    private var token: String,
    private val active: () -> Boolean,
) {
    val bearer get() = "Bearer $token"
    private var renewed = false

    /** Writes are sent once. After 401 the token is renewed for the next call, the write is not replayed. */
    suspend fun <T : Any> request(block: suspend () -> Response<T>): T {
        ensureOwner()
        val result = executor.execute(::error, block)
        ensureOwner()
        if (unauthorized(result)) renew()
        return result.orFail()
    }

    /** GET only. Repeats a rejected read once with a new token. */
    suspend fun <T : Any> read(block: suspend () -> Response<T>): T {
        val first = attempt(block)
        if (!unauthorized(first) || !renew()) return first.orFail()
        return attempt(block).orFail()
    }

    private suspend fun <T : Any> attempt(block: suspend () -> Response<T>): AppResult<T> {
        val result = executor.read(::error) {
            ensureOwner()
            block()
        }
        ensureOwner()
        return result
    }

    private fun ensureOwner() {
        if (!active()) fail(AuthenticationError.UNAUTHORIZED)
    }

    private fun unauthorized(result: AppResult<*>) =
        result is AppResult.Failure && result.error == AuthenticationError.UNAUTHORIZED

    // At most one renewal per operation, even if it consists of several requests.
    private suspend fun renew(): Boolean {
        if (renewed) return false
        renewed = true
        return when (val result = access.renew(owner, token)) {
            is AppResult.Failure -> if (result.error == AuthenticationError.UNAUTHORIZED) false else fail(result.error)
            is AppResult.Success -> {
                token = result.value
                ensureOwner()
                true
            }
        }
    }

    private fun <T> AppResult<T>.orFail(): T = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> fail(error)
    }

    fun filter() = mapOf("user_id" to "eq.$owner")

    fun patch(revision: Long): Map<String, String> {
        if (revision < 1) fail(SyncError.REJECTED)
        return filter() + mapOf("server_revision" to "eq.$revision", "deleted_at" to "is.null")
    }

    suspend fun <D, T> page(
        after: Long, limit: Int,
        fetch: suspend (Map<String, String>) -> Response<List<D>>,
        map: (D) -> RemoteRow<T>,
    ): List<RemoteRow<T>> {
        if (after < 0 || limit !in 1..100) fail(SyncError.REJECTED)
        val query = filter() + mapOf("server_revision" to "gt.$after", "order" to "server_revision.asc",
            "limit" to limit.toString())
        val rows = read { fetch(query) }
        if (rows.size > limit) invalid()
        var cursor = after
        return rows.map {
            val row = map(it)
            if (row.revision <= cursor) invalid()
            cursor = row.revision
            row
        }
    }
}

internal fun <T> List<T>.oneOrNull(): T? = if (size > 1) invalid() else singleOrNull()
internal fun <T> List<T>.written(): T = oneOrNull() ?: fail(SyncError.CONFLICT)

internal suspend fun <T> initialize(read: suspend () -> T?, create: suspend () -> T): T {
    read()?.let { return it }
    return try {
        create()
    } catch (e: Rejected) {
        if (e.reason != SyncError.CONFLICT) throw e
        read() ?: throw e
    }
}
