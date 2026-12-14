package com.gastosapp.ui.savings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gastosapp.data.GastosRepository
import com.gastosapp.data.local.SavingsAccountEntity
import com.gastosapp.data.preferences.UserPreferencesRepository
import com.gastosapp.domain.SavingsConverter
import com.gastosapp.domain.SavingsDisplayMode
import com.gastosapp.domain.SavingsItem
import com.gastosapp.domain.SavingsTotals
import com.gastosapp.parser.CurrencyCode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SavingsUiState(
    val accounts: List<SavingsAccountEntity> = emptyList(),
    val displayMode: SavingsDisplayMode = SavingsDisplayMode.SEPARATE,
    val usdExchangeRateCents: Long = 120_000L,
    val totals: SavingsTotals = SavingsTotals(0L, 0L, 0L, 0L),
)

class SavingsViewModel(
    private val repository: GastosRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    val uiState: StateFlow<SavingsUiState> = combine(
        repository.observeSavings(),
        preferences.settings,
    ) { accounts, settings ->
        val items = accounts.map {
            val curr = runCatching { CurrencyCode.valueOf(it.currency) }.getOrDefault(CurrencyCode.ARS)
            SavingsItem(currency = curr, balanceCents = it.balanceCents)
        }
        val totals = SavingsConverter.calculateTotals(items, settings.usdExchangeRateCents)

        SavingsUiState(
            accounts = accounts,
            displayMode = settings.savingsDisplayMode,
            usdExchangeRateCents = settings.usdExchangeRateCents,
            totals = totals,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SavingsUiState(),
    )

    fun setDisplayMode(mode: SavingsDisplayMode) {
        viewModelScope.launch { preferences.setSavingsDisplayMode(mode) }
    }

    fun setUsdExchangeRate(rateCents: Long) {
        viewModelScope.launch { preferences.setUsdExchangeRateCents(rateCents) }
    }

    fun saveAccount(account: SavingsAccountEntity) {
        viewModelScope.launch { repository.upsertSavings(account) }
    }

    fun updateBalance(account: SavingsAccountEntity, newBalanceCents: Long) {
        viewModelScope.launch { repository.updateSavingsBalance(account, newBalanceCents) }
    }

    fun deleteAccount(id: Long) {
        viewModelScope.launch { repository.deleteSavings(id) }
    }

    class Factory(
        private val repository: GastosRepository,
        private val preferences: UserPreferencesRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SavingsViewModel(repository, preferences) as T
        }
    }
}
