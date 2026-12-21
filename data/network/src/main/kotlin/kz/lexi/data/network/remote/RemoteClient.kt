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
                val output = Calls(owner, service, executor, "Bearer $token", active).action()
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
    val bearer: String,
    private val active: () -> Boolean,
) {
    suspend fun <T : Any> request(block: suspend () -> Response<T>): T {
        if (!active()) fail(AuthenticationError.UNAUTHORIZED)
        val result = executor.execute(::error, block)
        if (!active()) fail(AuthenticationError.UNAUTHORIZED)
        return when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> fail(result.error)
        }
    }

    suspend fun requireRpc(name: String) {
        val paths = request { api.metadata(bearer) }["paths"] as? JsonObject
        val endpoint = paths?.get("/rpc/$name") as? JsonObject
        if (endpoint?.get("post") !is JsonObject) fail(NetworkError.NotFound)
    }

    fun filter() = mapOf("user_id" to "eq.$owner")

    fun patch(revision: Long): Map<String, String> {
        if (revision < 1) fail(SyncError.REJECTED)
        return filter() + mapOf("server_revision" to "eq.$revision", "deleted_at" to "is.null")
    }

    suspend fun <D, T> page(
        after: Long, limit: Int,
        read: suspend (Map<String, String>) -> Response<List<D>>,
        map: (D) -> RemoteRow<T>,
    ): List<RemoteRow<T>> {
        if (after < 0 || limit !in 1..100) fail(SyncError.REJECTED)
        val query = filter() + mapOf("server_revision" to "gt.$after", "order" to "server_revision.asc",
            "limit" to limit.toString())
        val rows = request { read(query) }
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
