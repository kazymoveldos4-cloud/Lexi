package kz.lexi.data.repository.auth

import java.io.IOException
import java.time.Instant
import java.util.UUID
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.*
import kotlinx.serialization.SerializationException
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.network.auth.*
import kz.lexi.data.network.configuration.networkJson
import kz.lexi.data.network.error.NetworkExecutor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

/** Session rules on top of the real error mapping. Only the HTTP endpoints are replaced. */
class SessionNetworkTest : SessionVault, LocalAccounts {
    private var time = 1000L
    private var elapsed = 100L
    private val clock = ClockProvider { Instant.ofEpochSecond(time) }
    private val owner = UUID.randomUUID()
    private var saved: SavedSession? = null
    private var rotations = 0
    private var gate = CompletableDeferred(Unit)
    private var onRefresh: () -> Response<Grant> = ::grant
    private var onUser: () -> Response<Identity> = { Response.success(identity()) }

    private fun identity() = Identity(owner.toString(), "2026-12-21T13:00:00Z")
    private fun grant() = Response.success(Grant("access$rotations", "refresh$rotations", 300, null, identity()))
    private fun <T> refused(status: Int, code: String): Response<T> =
        Response.error(status, """{"error_code":"$code"}""".toResponseBody("application/json".toMediaType()))

    private val api = object : AuthApi {
        override suspend fun login(input: Credentials) = grant()
        override suspend fun refresh(input: Rotation): Response<Grant> {
            rotations++
            gate.await()
            return onRefresh()
        }
        override suspend fun user(bearer: String): Response<Identity> {
            return onUser()
        }
        override suspend fun signup(input: Credentials) = error("unexpected")
        override suspend fun verify(input: Code) = error("unexpected")
        override suspend fun logout(bearer: String) = Response.success(Unit)
        override suspend fun recover(input: Address) = error("unexpected")
        override suspend fun resend(input: Address) = error("unexpected")
        override suspend fun change(bearer: String, input: Password) = error("unexpected")
    }

    override suspend fun read() = saved
    override suspend fun write(value: SavedSession) { saved = value }
    override suspend fun clear() { saved = null }
    override suspend fun initialize(owner: UUID) = existing(owner)
    override suspend fun existing(owner: UUID): AppResult<User> =
        AppResult.Success(User(owner, RecordMeta(clock.now(), clock.now())))

    private val remote = SupabaseAuth(api, NetworkExecutor(), networkJson(), clock)
    private val manager = SessionManager(remote, this, this, clock) { BootTime(1, elapsed) }
    private suspend fun login() {
        assertTrue(SupabaseAuthRepository(remote, manager).signIn("test@example.invalid", "test-only") is AppResult.Success)
    }

    private val interruptions = listOf<() -> Nothing>(
        { throw SSLHandshakeException("captive portal") },
        { throw SerializationException("html instead of json") },
        { throw IOException("connection reset") },
    )

    @Test fun interruptedRefreshKeepsSession() = runBlocking {
        for (interruption in interruptions) {
            login()
            val epoch = manager.active.value?.epoch
            time += 300
            onRefresh = { interruption() }
            manager.maintain()
            assertNotNull("refresh token erased", saved)
            assertEquals(true, manager.active.value?.offline)
            onRefresh = ::grant
            assertTrue(manager.maintain() is AppResult.Success)
            assertEquals(false, manager.active.value?.offline)
            assertEquals(epoch, manager.active.value?.epoch)
        }
    }

    @Test fun interruptedVerificationKeepsSessionOnRestart() = runBlocking {
        for (interruption in interruptions) {
            onUser = { Response.success(identity()) }
            login()
            onUser = { interruption() }
            val restarted = SessionManager(remote, this@SessionNetworkTest, this@SessionNetworkTest, clock) { BootTime(1, elapsed) }
            restarted.restore()
            assertNotNull("refresh token erased", saved)
            assertEquals(true, restarted.active.value?.offline)
        }
    }

    @Test fun serverRefusalStillEndsSession() = runBlocking {
        for (code in listOf("refresh_token_not_found", "refresh_token_already_used", "session_not_found", "session_expired",
            "validation_failed")) {
            onRefresh = ::grant
            login()
            time += 300
            onRefresh = { refused(400, code) }
            assertEquals(code, AppResult.Failure(AuthenticationError.UNAUTHORIZED), manager.maintain())
            assertNull(saved)
            assertNull(manager.active.value)
        }
    }

    private val access = AccountRest.access(manager)
    private val rejected = AppResult.Failure(AuthenticationError.UNAUTHORIZED)

    @Test fun rejectedAccessTokenIsReplacedInSameSession() = runBlocking {
        login()
        val epoch = manager.active.value?.epoch
        assertEquals(AppResult.Success("access1"), access.renew(owner, "access0"))
        assertEquals("refresh1", saved?.tokens?.refresh)
        assertEquals(epoch, manager.active.value?.epoch)
        assertEquals(AppResult.Success("access1"), access.authorized(owner) { token, active ->
            assertTrue(active())
            AppResult.Success(token)
        })
    }

    @Test fun parallelRejectionsShareOneRefresh() = runBlocking {
        login()
        gate = CompletableDeferred()
        val calls = List(8) { async(start = CoroutineStart.UNDISPATCHED) { access.renew(owner, "access0") } }
        gate.complete(Unit)
        assertTrue(calls.awaitAll().all { it == AppResult.Success("access1") })
        assertEquals(1, rotations)
    }

    @Test fun rejectedRenewedTokenCannotStartLoop() = runBlocking {
        login()
        access.renew(owner, "access0")
        repeat(5) { assertEquals(rejected, access.renew(owner, "access1")) }
        assertEquals(1, rotations)
        assertNotNull(saved)
        time += 300
        assertTrue(manager.maintain() is AppResult.Success)
        assertEquals(AppResult.Success("access3"), access.renew(owner, "access2"))
    }

    @Test fun temporaryFailureDuringRenewalKeepsSession() = runBlocking {
        for (interruption in interruptions) {
            onRefresh = ::grant
            login()
            onRefresh = { interruption() }
            assertEquals(AppResult.Failure(NetworkError.Offline), access.renew(owner, checkNotNull(saved).tokens.access))
            assertNotNull(saved)
            assertEquals(true, manager.active.value?.offline)
        }
    }

    @Test fun refusedRenewalEndsSession() = runBlocking {
        login()
        onRefresh = { refused(400, "refresh_token_not_found") }
        assertEquals(rejected, access.renew(owner, "access0"))
        assertNull(saved)
        assertNull(manager.active.value)
    }

    @Test fun renewalChecksOwnerAndLogout() = runBlocking {
        login()
        assertEquals(rejected, access.renew(UUID.randomUUID(), "access0"))
        gate = CompletableDeferred()
        val call = async(start = CoroutineStart.UNDISPATCHED) { access.renew(owner, "access0") }
        manager.signOut(owner)
        gate.complete(Unit)
        assertTrue(call.await() is AppResult.Failure)
        assertNull(saved)
        assertNull(manager.active.value)
        assertEquals(rejected, access.renew(owner, "access0"))
    }

    @Test fun cancelledCallerDoesNotLoseRotatedPair() = runBlocking {
        login()
        time += 300
        gate = CompletableDeferred()
        val caller = launch(start = CoroutineStart.UNDISPATCHED) { manager.maintain() }
        caller.cancelAndJoin()
        gate.complete(Unit)
        assertTrue(manager.maintain() is AppResult.Success)
        assertEquals("refresh1", saved?.tokens?.refresh)
        assertEquals(1, rotations)
    }

    @Test fun sessionResumesWhenNetworkReturnsAfterGrace() = runBlocking {
        login()
        elapsed += 86_400_000
        time += 86_400
        onRefresh = { throw IOException() }
        val restarted = SessionManager(remote, this@SessionNetworkTest, this@SessionNetworkTest, clock) { BootTime(1, elapsed) }
        restarted.restore()
        assertNull(restarted.active.value)
        restarted.maintain()
        assertNull(restarted.active.value)
        onRefresh = ::grant
        assertTrue(restarted.maintain() is AppResult.Success)
        assertEquals(owner, restarted.active.value?.user?.id)
        assertEquals(false, restarted.active.value?.offline)
        restarted.signOut(owner)
        assertEquals(AppResult.Success(null), restarted.maintain())
        assertNull(restarted.active.value)
    }

    @Test fun forbiddenDataDoesNotEndSession() = runBlocking {
        login()
        val forbidden = AppResult.Failure(AuthenticationError.FORBIDDEN)
        assertEquals(forbidden, access.authorized(owner) { _, _ -> forbidden })
        assertNotNull(saved)
        assertEquals(owner, manager.active.value?.user?.id)
        assertEquals(0, rotations)
    }

    @Test fun replyForPreviousAccountIsDropped() = runBlocking {
        login()
        val answer = access.authorized(owner) { _, active ->
            assertTrue(active())
            manager.signOut(owner)
            assertFalse(active())
            AppResult.Success("private")
        }
        assertEquals(rejected, answer)
        assertNull(saved)
    }

    @Test fun diagnosticTextHasNoCredentials() = runBlocking {
        login()
        val tokens = checkNotNull(saved).tokens
        val request = Credentials("person@example.invalid", "secret-password")
        for (text in listOf("$saved", "$tokens", "${manager.active.value}", "$request", "${grant().body()}",
            "${SupabaseAuth(api, NetworkExecutor(), networkJson(), clock)}"))
            for (secret in listOf(tokens.access, tokens.refresh, "secret-password", "person@"))
                assertFalse(text, text.contains(secret))
    }
}
