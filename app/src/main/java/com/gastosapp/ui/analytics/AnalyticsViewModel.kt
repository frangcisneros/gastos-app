package com.gastosapp.ui.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gastosapp.data.GastosRepository
import com.gastosapp.data.preferences.UserPreferencesRepository
import com.gastosapp.domain.ConceptNormalizer
import com.gastosapp.domain.MonthlyProjection
import com.gastosapp.domain.MonthlyProjectionCalculator
import com.gastosapp.domain.MonthlySummary
import com.gastosapp.domain.TransactionType
import com.gastosapp.parser.CurrencyCode
import com.gastosapp.parser.SpanishDateParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

data class CategoryBreakdown(
    val categoryName: String,
    val totalCents: Long,
    val percentage: Float,
    val count: Int,
)

data class ConceptBreakdown(
    val label: String,
    val totalCents: Long,
    val count: Int,
)

data class AnalyticsUiState(
    val selectedMonth: YearMonth = YearMonth.now(SpanishDateParser.ARGENTINA_ZONE),
    val isCurrentMonth: Boolean = true,
    val summary: MonthlySummary = MonthlySummary(0L, 0L, 0L),
    val projection: MonthlyProjection? = null,
    val byCategory: List<CategoryBreakdown> = emptyList(),
    val byConcept: List<ConceptBreakdown> = emptyList(),
)

class AnalyticsViewModel(
    private val repository: GastosRepository,
    preferences: UserPreferencesRepository,
) : ViewModel() {

    private val selectedMonthFlow = MutableStateFlow(YearMonth.now(SpanishDateParser.ARGENTINA_ZONE))

    @OptIn(ExperimentalCoroutinesApi::class)
    private val currentTxsFlow = selectedMonthFlow.flatMapLatest { month ->
        repository.observeMonthTransactions(month)
    }

    val uiState: StateFlow<AnalyticsUiState> = combine(
        selectedMonthFlow,
        currentTxsFlow,
        repository.observeCategories(),
        preferences.settings,
    ) { month, currentEntities, categories, settings ->
        val rate = settings.usdExchangeRateCents
        val currentAnalytics = with(repository) { currentEntities.map { it.toAnalytics() } }
        val summary = MonthlyProjectionCalculator.summarizeMonth(
            transactions = currentAnalytics,
            targetCurrency = CurrencyCode.ARS,
            usdExchangeRateCents = rate,
        )

        val zone = SpanishDateParser.ARGENTINA_ZONE
        val nowMonth = YearMonth.now(zone)
        val isCurrentMonth = month == nowMonth

        val projection = if (isCurrentMonth) {
            val prevEntities = repository.getMonthTransactions(month.minusMonths(1))
            val twoMonthsEntities = repository.getMonthTransactions(month.minusMonths(2))
            val prevAnalytics = with(repository) { prevEntities.map { it.toAnalytics() } }
            val twoMonthsAnalytics = with(repository) { twoMonthsEntities.map { it.toAnalytics() } }
            val todayDay = LocalDate.now(zone).dayOfMonth
            MonthlyProjectionCalculator.projectEndOfMonth(
                currentMonthTxs = currentAnalytics,
                previousMonthTxs = prevAnalytics,
                twoMonthsAgoTxs = twoMonthsAnalytics,
                yearMonth = month,
                dayOfMonth = todayDay,
                targetCurrency = CurrencyCode.ARS,
                usdExchangeRateCents = rate,
            )
        } else {
            null
        }

        val catNames = categories.associate { it.id to it.name }
        val expenses = currentAnalytics.filter { it.type == TransactionType.EXPENSE }
        val totalExpenses = summary.totalExpenseCents.coerceAtLeast(1L)

        val byCategory = expenses
            .groupBy { it.categoryId }
            .map { (catId, list) ->
                val sum = list.sumOf {
                    MonthlyProjectionCalculator.convertToCurrency(it.amountCents, it.currency, CurrencyCode.ARS, rate)
                }
                CategoryBreakdown(
                    categoryName = catNames[catId] ?: "Otros",
                    totalCents = sum,
                    percentage = (sum.toFloat() / totalExpenses.toFloat()).coerceIn(0f, 1f),
                    count = list.size,
                )
            }
            .sortedByDescending { it.totalCents }

        // Group normalized concepts so "Milanesas", "milanesa", "milanesita" unify cleanly
        val conceptGroups = mutableMapOf<String, MutableList<Pair<String, Long>>>()
        for (tx in expenses) {
            val rawConcept = tx.concept?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = ConceptNormalizer.canonicalGroupKey(rawConcept)
            val converted = MonthlyProjectionCalculator.convertToCurrency(tx.amountCents, tx.currency, CurrencyCode.ARS, rate)
            conceptGroups.getOrPut(key) { mutableListOf() }.add(rawConcept to converted)
        }

        val byConcept = conceptGroups.values
            .map { entries ->
                val mostCommonLabel = entries.groupingBy { it.first }.eachCount().maxByOrNull { it.value }?.key
                    ?: entries.first().first
                ConceptBreakdown(
                    label = mostCommonLabel,
                    totalCents = entries.sumOf { it.second },
                    count = entries.size,
                )
            }
            .sortedByDescending { it.totalCents }
            .take(15)

        AnalyticsUiState(
            selectedMonth = month,
            isCurrentMonth = isCurrentMonth,
            summary = summary,
            projection = projection,
            byCategory = byCategory,
            byConcept = byConcept,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState(),
    )

    fun previousMonth() {
        selectedMonthFlow.value = selectedMonthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonthFlow.value = selectedMonthFlow.value.plusMonths(1)
    }

    class Factory(
        private val repository: GastosRepository,
        private val preferences: UserPreferencesRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AnalyticsViewModel(repository, preferences) as T
        }
    }
}
