package kz.lexi.core.presentation

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.AppResult
import kz.lexi.core.common.NoResult

/** One instance per ViewModel query. The key must include account and filters. */
class LatestRequest<K : Any, T : Any>(
    private val scope: CoroutineScope,
    private val isEmpty: (T) -> Boolean = { false },
    private val load: suspend (K) -> AppResult<T>,
) {
    private val mutable = MutableStateFlow<LoadState<T>>(LoadState.Idle)
    val state = mutable.asStateFlow()
    private var key: K? = null
    private var job: Job? = null
    private var generation = 0L
    private var data: T? = null

    @Synchronized
    fun request(input: K, refresh: Boolean = false) {
        if (!scope.isActive) return
        if (key == input && !refresh &&
            (job?.isActive == true || state.value is LoadState.Success || state.value == LoadState.Empty)) return
        val token = ++generation
        job?.cancel()
        if (key != input) data = null
        key = input
        mutable.value = LoadState.Loading(data)
        val next = scope.launch(start = CoroutineStart.LAZY) {
            val result = load(input)
            ensureActive()
            synchronized(this@LatestRequest) {
                if (generation != token || !isActive) return@synchronized
                mutable.value = when (result) {
                    is AppResult.Success -> {
                        data = result.value.takeUnless(isEmpty)
                        data?.let { LoadState.Success(it) } ?: LoadState.Empty
                    }
                    is AppResult.Failure -> if (result.error == NoResult) {
                        data = null
                        LoadState.Empty
                    } else LoadState.Error(result.error, data)
                }
            }
        }
        job = next
        next.start()
    }

    @Synchronized
    fun clear() {
        generation++
        job?.cancel()
        job = null
        key = null
        data = null
        mutable.value = LoadState.Idle
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
fun <A : Any, T : Any> Flow<A?>.accountData(
    observe: (A) -> Flow<T>,
): Flow<T?> = distinctUntilChanged().flatMapLatest { account ->
    flow {
        emit(null)
        if (account != null) emitAll(observe(account))
    }
}.buffer(0)
