package kz.lexi.data.repository.auth

import java.util.UUID
import kz.lexi.core.common.*
import kz.lexi.data.network.remote.*
import kz.lexi.data.network.client.SupabaseTransport
import kz.lexi.data.network.error.NetworkExecutor

// Keep the credential callback private to the adapter, never a Hilt binding.
object AccountRest {
    fun client(sessions: SessionManager, transport: SupabaseTransport, executor: NetworkExecutor) =
        RemoteClient(transport, executor, access(sessions))

    internal fun access(sessions: SessionManager): OwnerAccess = object : OwnerAccess {
        override suspend fun <T> authorized(
            owner: UUID,
            block: suspend (String, () -> Boolean) -> AppResult<T>,
        ): AppResult<T> {
            val initial = sessions.active.value
            if (initial == null || initial.user.id != owner)
                return AppResult.Failure(AuthenticationError.UNAUTHORIZED)
            return sessions.authorized(owner) { token ->
                block(token) {
                    val current = sessions.active.value
                    current != null && !current.offline && current.epoch == initial.epoch &&
                        current.user.id == owner
                }
            }
        }

        override suspend fun renew(owner: UUID, rejected: String) = sessions.renew(owner, rejected)
    }
}
