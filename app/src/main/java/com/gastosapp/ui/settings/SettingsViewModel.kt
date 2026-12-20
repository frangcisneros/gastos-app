package com.gastosapp.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gastosapp.data.GastosRepository
import com.gastosapp.data.backup.BackupManager
import com.gastosapp.data.feedback.FeedbackKind
import com.gastosapp.data.feedback.FeedbackRepository
import com.gastosapp.data.feedback.FeedbackSubmitOutcome
import com.gastosapp.data.feedback.PendingFeedback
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
    val pendingFeedback: List<PendingFeedback> = emptyList(),
    val isFeedbackConfigured: Boolean = false,
    val isSendingFeedback: Boolean = false,
)

class SettingsViewModel(
    private val repository: GastosRepository,
    private val preferences: UserPreferencesRepository,
    private val backupManager: BackupManager,
    private val feedbackRepository: FeedbackRepository,
) : ViewModel() {

    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val isSendingFeedbackFlow = MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settings,
        repository.observeCategories(),
        statusMessageFlow,
        feedbackRepository.pendingFeedback,
        isSendingFeedbackFlow,
    ) { settings, categories, message, pendingFeedback, isSendingFeedback ->
        SettingsUiState(
            settings = settings,
            categories = categories,
            statusMessage = message,
            pendingFeedback = pendingFeedback,
            isFeedbackConfigured = feedbackRepository.isConfigured,
            isSendingFeedback = isSendingFeedback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(isFeedbackConfigured = feedbackRepository.isConfigured),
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

    suspend fun submitFeedback(
        kind: FeedbackKind,
        title: String,
        message: String,
        contact: String,
        includeDeviceInfo: Boolean,
    ): FeedbackSubmitOutcome {
        isSendingFeedbackFlow.value = true
        return try {
            feedbackRepository.submitFeedback(
                kind = kind,
                title = title,
                message = message,
                contact = contact,
                includeDeviceInfo = includeDeviceInfo,
            )
        } finally {
            isSendingFeedbackFlow.value = false
        }
    }

    fun retryPendingFeedback() {
        if (isSendingFeedbackFlow.value) return
        viewModelScope.launch {
            isSendingFeedbackFlow.value = true
            try {
                val summary = feedbackRepository.retryPending()
                statusMessageFlow.value = when {
                    summary.sentCount > 0 && summary.remainingCount == 0 -> {
                        if (summary.sentCount == 1) {
                            val suffix = summary.lastIssueNumber?.let { " (#$it)" }.orEmpty()
                            "Feedback pendiente enviado$suffix"
                        } else {
                            "Se enviaron ${summary.sentCount} reportes pendientes"
                        }
                    }
                    summary.sentCount > 0 -> {
                        "Se enviaron ${summary.sentCount}; quedan ${summary.remainingCount} pendientes"
                    }
                    summary.remainingCount > 0 -> {
                        "No se pudo enviar (${summary.lastError ?: "sin conexión"})"
                    }
                    else -> "No hay reportes pendientes"
                }
            } finally {
                isSendingFeedbackFlow.value = false
            }
        }
    }

    fun deletePendingFeedback(id: String) {
        viewModelScope.launch {
            feedbackRepository.deletePending(id)
        }
    }

    class Factory(
        private val repository: GastosRepository,
        private val preferences: UserPreferencesRepository,
        private val backupManager: BackupManager,
        private val feedbackRepository: FeedbackRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(repository, preferences, backupManager, feedbackRepository) as T
        }
    }
}
