package kz.lexi.data.repository.auth

import java.util.UUID
import kz.lexi.data.network.client.SupabaseTransport
import kz.lexi.data.network.error.NetworkExecutor

class AccountRest(
    private val sessions: SessionManager,
    private val transport: SupabaseTransport,
    private val executor: NetworkExecutor,
) {
    suspend fun read(owner: UUID, table: String) = sessions.authorized(owner) { access ->
        transport.read(table, access, executor)
    }
}
