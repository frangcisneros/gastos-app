package com.gastosapp.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gastosapp.data.GastosRepository
import com.gastosapp.data.backup.BackupManager
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.preferences.UserPreferencesRepository
import com.gastosapp.data.preferences.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val categories: List<CategoryEntity> = emptyList(),
    val statusMessage: String? = null,
)

class SettingsViewModel(
    private val repository: GastosRepository,
    private val preferences: UserPreferencesRepository,
    private val backupManager: BackupManager,
) : ViewModel() {

    private val statusMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settings,
        repository.observeCategories(),
        statusMessageFlow,
    ) { settings, categories, message ->
        SettingsUiState(
            settings = settings,
            categories = categories,
            statusMessage = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun saveOwnCuit(rawCuit: String) {
        viewModelScope.launch {
            preferences.setOwnCuit(rawCuit)
            statusMessageFlow.value = "CUIT/CUIL guardado"
        }
    }

    fun saveUsdRate(rateCents: Long) {
        viewModelScope.launch {
            preferences.setUsdExchangeRateCents(rateCents)
            statusMessageFlow.value = "Cotización USD actualizada"
        }
    }

    fun addCategory(name: String, flowKind: String, isDefaultFixed: Boolean) {
        viewModelScope.launch {
            val inserted = repository.addCategory(name, flowKind, isDefaultFixed)
            statusMessageFlow.value = if (inserted > 0L) "Categoría agregada" else "Ya existe o es inválida"
        }
    }

    fun toggleCategoryFixed(category: CategoryEntity) {
        viewModelScope.launch {
            repository.updateCategory(category.copy(isDefaultFixed = !category.isDefaultFixed))
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { backupManager.exportToUri(uri) }
                .onSuccess { count ->
                    statusMessageFlow.value = "Backup exportado ($count movimientos)"
                }
                .onFailure { exc ->
                    statusMessageFlow.value = "Error al exportar: ${exc.message}"
                }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { backupManager.importFromUri(uri) }
                .onSuccess { result ->
                    statusMessageFlow.value =
                        "Importado: ${result.importedTransactions} movimientos (${result.skippedDuplicates} duplicados omitidos), ${result.importedSavings} cuentas"
                }
                .onFailure { exc ->
                    statusMessageFlow.value = "Error al importar: ${exc.message}"
                }
        }
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }

    class Factory(
        private val repository: GastosRepository,
        private val preferences: UserPreferencesRepository,
        private val backupManager: BackupManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(repository, preferences, backupManager) as T
        }
    }
}
