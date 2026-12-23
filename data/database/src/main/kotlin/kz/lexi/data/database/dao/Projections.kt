package kz.lexi.data.database.dao

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ReviewTotals(val reviewCount: Long, val earnedXp: Long)

data class ReviewActivity(val reviewedAt: Instant, val earnedXp: Int, val rating: kz.lexi.core.model.ReviewRating)

data class ReviewWindow(val startInclusive: Instant, val endExclusive: Instant) {
    init {
        require(startInclusive <= endExclusive)
    }

    companion object {
        fun period(from: LocalDate, through: LocalDate, zone: ZoneId): ReviewWindow {
            require(!through.isBefore(from))
            return ReviewWindow(
                from.atStartOfDay(zone).toInstant(),
                through.plusDays(1).atStartOfDay(zone).toInstant(),
            )
        }
    }
}
