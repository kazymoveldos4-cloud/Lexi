package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import java.util.UUID

@Entity(
    tableName = "users",
    primaryKeys = ["id"],
)
data class UserEntity(
    @ColumnInfo(name = "id") val id: UUID,
    @Embedded val meta: RecordMetaColumns,
)
