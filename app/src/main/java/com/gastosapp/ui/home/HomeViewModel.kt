package com.gastosapp.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gastosapp.data.GastosRepository
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.local.TransactionEntity
import com.gastosapp.data.preferences.UserPreferencesRepository
import com.gastosapp.domain.ConceptUsage
import com.gastosapp.domain.MonthlyProjectionCalculator
import com.gastosapp.domain.MonthlySummary
import com.gastosapp.domain.TransactionType
import com.gastosapp.parser.CurrencyCode
import com.gastosapp.parser.MoneyParser
import com.gastosapp.parser.SpanishDateParser
import com.gastosapp.ui.components.TransactionDraft
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

data class DayTransactionGroup(
    val date: LocalDate,
    val items: List<TransactionEntity>,
)

data class HomeUiState(
    val selectedMonth: YearMonth = YearMonth.now(SpanishDateParser.ARGENTINA_ZONE),
    val summary: MonthlySummary = MonthlySummary(0L, 0L, 0L),
    val dayGroups: List<DayTransactionGroup> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val conceptHistory: List<ConceptUsage> = emptyList(),
    val usdExchangeRateCents: Long = 120_000L,
)

class HomeViewModel(
    private val repository: GastosRepository,
    preferences: UserPreferencesRepository,
) : ViewModel() {

    private val selectedMonthFlow = MutableStateFlow(YearMonth.now(SpanishDateParser.ARGENTINA_ZONE))

    @OptIn(ExperimentalCoroutinesApi::class)
    private val monthTransactionsFlow = selectedMonthFlow.flatMapLatest { month ->
        repository.observeMonthTransactions(month)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        selectedMonthFlow,
        monthTransactionsFlow,
        repository.observeCategories(),
        repository.observeConceptHistory(),
        preferences.settings,
    ) { month, transactions, categories, concepts, settings ->
        val analyticsTxs = with(repository) { transactions.map { it.toAnalytics() } }
        val summary = MonthlyProjectionCalculator.summarizeMonth(
            transactions = analyticsTxs,
            targetCurrency = CurrencyCode.ARS,
            usdExchangeRateCents = settings.usdExchangeRateCents,
        )

        val groups = transactions
            .groupBy { tx ->
                Instant.ofEpochMilli(tx.timestampEpochMillis)
                    .atZone(SpanishDateParser.ARGENTINA_ZONE)
                    .toLocalDate()
            }
            .entries
            .sortedByDescending { it.key }
            .map { (date, items) -> DayTransactionGroup(date, items) }

        HomeUiState(
            selectedMonth = month,
            summary = summary,
            dayGroups = groups,
            categories = categories,
            conceptHistory = concepts,
            usdExchangeRateCents = settings.usdExchangeRateCents,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun previousMonth() {
        selectedMonthFlow.value = selectedMonthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonthFlow.value = selectedMonthFlow.value.plusMonths(1)
    }

    fun saveDraft(draft: TransactionDraft, allowDuplicateOverride: Boolean) {
        val cents = MoneyParser.parseUserInputToCents(draft.amountInput) ?: return
        viewModelScope.launch {
            if (draft.id > 0L) {
                repository.updateTransaction(
                    TransactionEntity(
                        id = draft.id,
                        amountCents = cents,
                        currency = draft.currency.name,
                        type = draft.type.name,
                        timestampEpochMillis = draft.timestampEpochMillis,
                        sourcePlatform = draft.sourcePlatform,
                        categoryId = draft.categoryId,
                        concept = draft.concept.ifBlank { null },
                        notes = draft.notes.ifBlank { null },
                        isFixed = draft.type == TransactionType.EXPENSE && draft.isFixed,
                        counterpartyName = draft.counterpartyName,
                        counterpartyCuit = draft.counterpartyCuit,
                        counterpartyAccount = draft.counterpartyAccount,
                        externalId = draft.externalId,
                    )
                )
            } else {
                repository.insertTransaction(
                    TransactionEntity(
                        amountCents = cents,
                        currency = draft.currency.name,
                        type = draft.type.name,
                        timestampEpochMillis = draft.timestampEpochMillis,
                        sourcePlatform = draft.sourcePlatform,
                        categoryId = draft.categoryId,
                        concept = draft.concept.ifBlank { null },
                        notes = draft.notes.ifBlank { null },
                        isFixed = draft.type == TransactionType.EXPENSE && draft.isFixed,
                        counterpartyName = draft.counterpartyName,
                        counterpartyCuit = draft.counterpartyCuit,
                        counterpartyAccount = draft.counterpartyAccount,
                        externalId = draft.externalId,
                    ),
                    allowDuplicateOverride = allowDuplicateOverride,
                )
            }
        }
    }

    fun deleteTransaction(id: Long) {
        viewModelScope.launch {
            repository.deleteTransaction(id)
        }
    }

    class Factory(
        private val repository: GastosRepository,
        private val preferences: UserPreferencesRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(repository, preferences) as T
        }
    }
}
