package kz.lexi.data.database.local

import java.time.Instant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kz.lexi.core.common.*
import kz.lexi.data.database.transaction.classifyStorageFailure

internal fun revision(previous: Instant, requested: Instant): Instant? = when {
    requested > previous -> requested
    previous == Instant.MAX -> null
    else -> previous.plusNanos(1)
}

internal suspend fun <T> guarded(
    reading: Boolean = true,
    action: suspend () -> AppResult<T>,
): AppResult<T> = try {
    action()
} catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    AppResult.Failure(classifyStorageFailure(error, reading))
}

internal fun <T> T?.required(): AppResult<T> =
    if (this == null) AppResult.Failure(NoResult) else AppResult.Success(this)

internal fun affected(rows: Int): AppResult<Unit> =
    if (rows == 1) AppResult.Success(Unit) else AppResult.Failure(SyncError.CONFLICT)

internal fun <T> Flow<T>.results(): Flow<AppResult<T>> =
    map<T, AppResult<T>> { AppResult.Success(it) }.catch {
        if (it !is Exception) throw it
        currentCoroutineContext().ensureActive()
        emit(AppResult.Failure(classifyStorageFailure(it, reading = true)))
    }
