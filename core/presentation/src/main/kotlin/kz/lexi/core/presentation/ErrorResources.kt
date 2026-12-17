package kz.lexi.core.presentation

import androidx.annotation.StringRes
import kz.lexi.core.common.*

@StringRes
fun AppError.messageRes(): Int = when (this) {
    NetworkError.Offline -> R.string.lexi_offline
    NetworkError.Timeout -> R.string.lexi_timeout
    NetworkError.NotFound -> R.string.lexi_missing
    NetworkError.RateLimited -> R.string.lexi_limit
    is NetworkError.Server -> R.string.lexi_server
    AuthenticationError.UNAUTHORIZED -> R.string.lexi_login
    AuthenticationError.FORBIDDEN -> R.string.lexi_denied
    is ValidationError -> R.string.lexi_invalid
    is StorageError -> R.string.lexi_storage
    SyncError.CONFLICT -> R.string.lexi_conflict
    SyncError.REJECTED -> R.string.lexi_sync
    NoResult -> R.string.lexi_empty
    is NetworkError.OtherHttp, UnknownError -> R.string.lexi_unknown
}
