package kz.lexi.core.model

import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class Word(
    val id: UUID,
    val userId: UUID,
    val language: Language,
    val text: String,
    val translation: String,
    val meta: RecordMeta,
    val translationLanguage: Language = Language.KAZAKH,
    val definition: String? = null,
    val transcription: String? = null,
    val audioUrl: URI? = null,
) {
    init {
        require(language in Language.studyLanguages && language != translationLanguage)
        require(text.isNotBlank() && translation.isNotBlank())
        require(definition == null || definition.isNotBlank())
        require(transcription == null || transcription.isNotBlank())
        require(audioUrl == null || (audioUrl.scheme.equals("https", true) &&
            audioUrl.host != null && audioUrl.userInfo == null))
    }
}

data class WordProgress(
    val userId: UUID,
    val wordId: UUID,
    val correctCount: Int,
    val incorrectCount: Int,
    val masteryPercent: Int,
    val nextReviewAt: Instant?,
    val meta: RecordMeta,
    val interval: Duration? = null,
) {
    // The previous review happened at nextReviewAt - interval. Avoid Instant underflow.
    fun acceptsReviewAt(at: Instant): Boolean {
        if (at < meta.createdAt) return false
        if (interval == null || nextReviewAt == null) return at >= meta.updatedAt
        return Duration.between(at, nextReviewAt) <= interval
    }

    init {
        require(interval == null || (interval > Duration.ZERO && nextReviewAt != null))
        require(correctCount >= 0 && incorrectCount >= 0)
        require(masteryPercent in 0..100)
        require(correctCount > 0 || masteryPercent == 0)
        require(nextReviewAt == null || nextReviewAt >= meta.createdAt)
    }
}

enum class ReviewRating(val isCorrect: Boolean) {
    AGAIN(false), HARD(true), GOOD(true), EASY(true)
}

data class ReviewHistory(
    val id: UUID,
    val userId: UUID,
    val sessionId: UUID,
    val wordId: UUID,
    val rating: ReviewRating,
    val earnedXp: Int,
    val reviewedAt: Instant,
    val meta: RecordMeta,
) {
    init { require(earnedXp >= 0) }
}

data class LearningSession(
    val id: UUID,
    val userId: UUID,
    val language: Language,
    val startedAt: Instant,
    val endedAt: Instant?,
    val meta: RecordMeta,
) {
    init {
        require(language in Language.studyLanguages)
        require(endedAt == null || endedAt >= startedAt)
    }
}

data class DailyStats(
    val userId: UUID,
    val day: LocalDate,
    val zoneId: ZoneId,
    val reviewCount: Int,
    val earnedXp: Long,
    val streakDays: Int,
    val correctCount: Int = 0,
) {
    init {
        require(correctCount in 0..reviewCount)
        require(reviewCount >= 0 && earnedXp >= 0 && streakDays >= 0)
        require(if (reviewCount == 0) earnedXp == 0L && streakDays == 0 else streakDays > 0)
    }

    fun includes(moment: Instant): Boolean = moment.atZone(zoneId).toLocalDate() == day
}

data class GoalProgress(val reviews: Int, val goal: Int) {
    val reached: Boolean get() = reviews >= goal
}

data class VocabularyStats(
    val total: Long,
    val reviewed: Long,
    val mastered: Long,
    val due: Long,
    val averageMastery: Double,
)
