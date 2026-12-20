package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import java.time.Instant
import kz.lexi.core.model.SyncStatus

data class RecordMetaColumns(
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant? = null,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING,
) {
    init {
        require(updatedAt >= createdAt)
        require(deletedAt == null || deletedAt in createdAt..updatedAt)
    }
}
