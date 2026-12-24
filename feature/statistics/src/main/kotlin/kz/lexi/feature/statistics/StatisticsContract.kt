package kz.lexi.feature.statistics

import java.time.LocalDate
import kz.lexi.core.model.DailyStats
import kz.lexi.core.presentation.LoadState
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class StatisticsUiState(
    val vocabulary: kz.lexi.core.model.VocabularyStats? = null,
    val language: kz.lexi.core.model.Language? = null,
    val today: kz.lexi.core.model.DailyStats? = null,
    val goal: Int? = null,
    val sessions: List<kz.lexi.core.model.LearningSession> = emptyList(),
    val periodDays: Int = 7,
    val periods: List<Long> = emptyList(),
    val totalXp: Long? = null,
    val streak: Int? = null,
    val dateRange: ClosedRange<LocalDate>? = null,
    val dailyStats: LoadState<List<DailyStats>> = LoadState.Idle,
) : UiState

sealed interface StatisticsUiAction : UiAction {
    data class Period(val days: Int) : StatisticsUiAction
    data class SelectRange(val range: ClosedRange<LocalDate>) : StatisticsUiAction {
        init { require(!range.isEmpty()) }
    }
    data class Filter(val language: kz.lexi.core.model.Language?) : StatisticsUiAction
    data object Refresh : StatisticsUiAction
}
