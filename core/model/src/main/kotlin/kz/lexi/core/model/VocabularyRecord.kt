package kz.lexi.core.model

import java.time.Instant
import java.util.UUID

data class VocabularyRecord(
    val id: UUID,
    val language: Language,
    val source: String,
    val translation: String,
    val removed: Boolean,
    val answers: Int,
    val due: Instant?,
    val firstReview: Instant?,
)
