package kz.lexi.data.database.converter

import androidx.room.TypeConverter
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kz.lexi.core.model.Language
import kz.lexi.core.model.ReviewRating
import kz.lexi.core.model.SyncStatus

class StorageConverters {
    @TypeConverter fun encodeUuid(value: UUID?): String? = value?.toString()
    @TypeConverter fun decodeUuid(raw: String?): UUID? = raw?.let {
        UUID.fromString(it).also { id -> require(id.toString() == raw) }
    }

    // Fixed-width decimal offset preserves chronological order under SQLite BINARY.
    @TypeConverter fun encodeInstant(value: Instant?): String? = value?.let {
        (it.epochSecond - Instant.MIN.epochSecond).toString().padStart(17, '0') +
            it.nano.toString().padStart(9, '0')
    }

    @TypeConverter fun decodeInstant(raw: String?): Instant? = raw?.let {
        require(it.length == 26 && it.all { digit -> digit in '0'..'9' })
        Instant.ofEpochSecond(it.take(17).toLong() + Instant.MIN.epochSecond, it.takeLast(9).toLong())
    }

    @TypeConverter fun encodeDuration(value: Duration?): String? = value?.toString()
    @TypeConverter fun decodeDuration(raw: String?): Duration? = raw?.let { Duration.parse(it) }

    @TypeConverter fun encodeDate(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun decodeDate(raw: Long?): LocalDate? = raw?.let { LocalDate.ofEpochDay(it) }

    @TypeConverter fun encodeTime(value: LocalTime?): Long? = value?.toNanoOfDay()
    @TypeConverter fun decodeTime(raw: Long?): LocalTime? = raw?.let { LocalTime.ofNanoOfDay(it) }

    @TypeConverter fun encodeZone(value: ZoneId?): String? = value?.id
    @TypeConverter fun decodeZone(raw: String?): ZoneId? = raw?.let { ZoneId.of(it) }

    @TypeConverter fun encodeLanguage(value: Language?): String? = value?.code
    @TypeConverter fun decodeLanguage(raw: String?): Language? = raw?.let {
        requireNotNull(Language.entries.find { language -> language.code == it })
    }

    @TypeConverter fun encodeRating(value: ReviewRating?): String? = value?.name
    @TypeConverter fun decodeRating(raw: String?): ReviewRating? = raw?.let { ReviewRating.valueOf(it) }

    @TypeConverter fun encodeStatus(value: SyncStatus?): String? = value?.name
    @TypeConverter fun decodeStatus(raw: String?): SyncStatus? = raw?.let { SyncStatus.valueOf(it) }

    @TypeConverter fun encodeUri(value: URI?): String? = value?.toString()
    @TypeConverter fun decodeUri(raw: String?): URI? = raw?.let { URI.create(it) }
}
