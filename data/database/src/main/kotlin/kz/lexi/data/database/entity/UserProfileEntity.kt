package kz.lexi.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.util.UUID

@Entity(
    tableName = "user_profiles",
    primaryKeys = ["user_id"],
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
)
data class UserProfileEntity(
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "display_name") val displayName: String,
    @Embedded val meta: RecordMetaColumns,
) {
    init {
        require(displayName.isNotBlank())
    }
}
