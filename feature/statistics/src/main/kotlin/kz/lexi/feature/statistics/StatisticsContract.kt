package kz.lexi.feature.statistics

import java.time.LocalDate
import kz.lexi.core.model.DailyStats
import kz.lexi.core.presentation.LoadState
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

data class StatisticsUiState(
    val totalXp: Long? = null,
    val streak: Int? = null,
    val dateRange: ClosedRange<LocalDate>? = null,
    val dailyStats: LoadState<List<DailyStats>> = LoadState.Idle,
) : UiState

sealed interface StatisticsUiAction : UiAction {
    data class SelectRange(val range: ClosedRange<LocalDate>) : StatisticsUiAction {
        init { require(!range.isEmpty()) }
    }
    data object Refresh : StatisticsUiAction
}
