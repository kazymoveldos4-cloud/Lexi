package kz.lexi.core.presentation

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kz.lexi.core.common.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PresentationTest {
    @Test fun mapsTypedErrorsToSafeMessages() {
        val cases = mapOf(
            NetworkError.Offline to R.string.lexi_offline,
            NetworkError.Timeout to R.string.lexi_timeout,
            NetworkError.NotFound to R.string.lexi_missing,
            NoResult to R.string.lexi_empty,
            AuthenticationError.UNAUTHORIZED to R.string.lexi_login,
            AuthenticationError.FORBIDDEN to R.string.lexi_denied,
            NetworkError.RateLimited to R.string.lexi_limit,
            NetworkError.Server(503) to R.string.lexi_server,
            ValidationError("query", ValidationError.Reason.REQUIRED) to R.string.lexi_invalid,
            StorageError.READ to R.string.lexi_storage,
            SyncError.CONFLICT to R.string.lexi_conflict,
            SyncError.REJECTED to R.string.lexi_sync,
            UnknownError to R.string.lexi_unknown,
        )
        assertEquals(cases.size, cases.values.toSet().size)
        cases.forEach { (error, resource) -> assertEquals(resource, error.messageRes()) }
    }

    @Test fun lateNonCooperativeResultCannotReplaceNewAccountData() = runTest {
        val search = LatestRequest<String, String>(this) { key ->
            if (key == "first") withContext(NonCancellable) { delay(250) }
            AppResult.Success(key)
        }
        search.request("first")
        runCurrent()
        search.request("second")
        runCurrent()
        assertEquals(LoadState.Success("second"), search.state.value)
        advanceUntilIdle()
        assertEquals(LoadState.Success("second"), search.state.value)
    }

    @Test fun supersededSearchCannotOverwriteNewResult() = runTest {
        var cancelled = false
        val search = LatestRequest<String, String>(this) { query ->
            if (query == "old") {
                try { delay(500) } finally { cancelled = !currentCoroutineContext().isActive }
            }
            AppResult.Success(query)
        }
        search.request("old")
        runCurrent()
        search.request("new")
        advanceUntilIdle()
        assertTrue(cancelled)
        assertEquals(LoadState.Success("new"), search.state.value)
    }

    @Test fun refreshRetainsContentAndDeduplicates() = runTest {
        var calls = 0
        val search = LatestRequest<String, String>(this) {
            if (++calls == 1) AppResult.Success(it) else AppResult.Failure(NetworkError.Timeout)
        }
        search.request("word")
        search.request("word")
        runCurrent()
        search.request("word")
        runCurrent()
        assertEquals(1, calls)
        search.request("word", refresh = true)
        assertEquals(LoadState.Loading("word"), search.state.value)
        runCurrent()
        assertEquals(LoadState.Error(NetworkError.Timeout, "word"), search.state.value)
        search.request("different")
        assertEquals(LoadState.Loading<String>(null), search.state.value)
        search.clear()
        advanceUntilIdle()
        assertEquals(LoadState.Idle, search.state.value)
    }

    @Test fun emptyListAndNoResultAreEmpty() = runTest {
        val search = LatestRequest<String, List<String>>(this, { it.isEmpty() }) {
            if (it == "a") AppResult.Success(emptyList()) else AppResult.Failure(NoResult)
        }
        for (key in listOf("a", "b")) {
            search.request(key)
            runCurrent()
            assertEquals(LoadState.Empty, search.state.value)
        }
    }

    @Test fun accountSwitchCancelsOldSubscriptionAndClearsOnLogout() = runTest {
        val user = MutableStateFlow<String?>("first")
        val stopped = mutableListOf<String>()
        val seen = mutableListOf<String?>()
        user.accountData<String, String> { id ->
            flow {
                try { emit(id); awaitCancellation() } finally { stopped += id }
            }
        }.onEach { seen += it }.launchIn(backgroundScope)
        runCurrent()
        user.value = "second"
        runCurrent()
        user.value = null
        runCurrent()
        assertEquals(listOf("first", "second"), stopped)
        assertEquals(listOf(null, "first", null, "second", null), seen)
    }

    @Test fun scopeCancellationStopsActiveWork() = runTest {
        val parent = Job(coroutineContext.job)
        var stopped = false
        val request = LatestRequest<String, String>(CoroutineScope(coroutineContext + parent)) {
            try { awaitCancellation() } finally { stopped = true }
        }
        request.request("q")
        runCurrent()
        parent.cancelAndJoin()
        assertTrue(stopped)
    }
}
