package kz.lexi.feature.learning

import java.util.UUID
import kz.lexi.core.common.AppError
import kz.lexi.core.model.Language
import kz.lexi.core.model.LearningSession
import kz.lexi.core.model.ReviewRating
import kz.lexi.core.model.Word
import kz.lexi.core.model.WordProgress
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class PendingAnswer(
    val eventId: UUID,
    val sessionId: UUID,
    val wordId: UUID,
    val userId: UUID,
    val rating: ReviewRating,
)

data class LearningUiState(
    val busy: Boolean = false,
    val revealed: Boolean = false,
    val total: Int = 0,
    val position: Int = 0,
    val newCount: Int = 0,
    val empty: Boolean = false,
    val completed: UUID? = null,
    val session: LearningSession? = null,
    val currentWord: Word? = null,
    val progress: WordProgress? = null,
    val intervals: Map<ReviewRating, java.time.Duration> = emptyMap(),
    val lastEvent: UUID? = null,
    val lastRating: ReviewRating? = null,
    val earnedXp: Long? = null,
    val pending: PendingAnswer? = null,
    val error: AppError? = null,
) : UiState

sealed interface LearningUiAction : UiAction {
    data class Start(val language: Language) : LearningUiAction
    data object Reveal : LearningUiAction
    data object Retry : LearningUiAction
    data class Rate(val rating: ReviewRating) : LearningUiAction
    data object RetryPending : LearningUiAction
    data object Finish : LearningUiAction
}
