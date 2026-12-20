package com.gastosapp.ui.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.gastosapp.GastosApplication
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.local.TransactionEntity
import com.gastosapp.domain.ConceptUsage
import com.gastosapp.domain.FlowClassifier
import com.gastosapp.domain.TransactionType
import com.gastosapp.parser.MoneyParser
import com.gastosapp.parser.ReceiptParserEngine
import com.gastosapp.ui.components.TransactionDraft
import com.gastosapp.ui.components.TransactionEditorContent
import com.gastosapp.ui.settings.FeedbackDialog
import com.gastosapp.ui.settings.feedbackOutcomeMessage
import com.gastosapp.ui.theme.GastosAppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ShareReceiptActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as GastosApplication).container
        val sharedUri = extractSharedUri(intent)
        val mimeType = intent?.type

        if (sharedUri == null) {
            Toast.makeText(this, "No se recibió ningún comprobante", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            GastosAppTheme {
                ShareReceiptScreen(
                    uri = sharedUri,
                    mimeType = mimeType,
                    container = container,
                    onFinished = { saved ->
                        if (saved) {
                            Toast.makeText(this, "Movimiento guardado", Toast.LENGTH_SHORT).show()
                        }
                        finish()
                    },
                )
            }
        }
    }

    private fun extractSharedUri(intent: Intent?): Uri? {
        if (intent == null) return null
        if (intent.action != Intent.ACTION_SEND) return null
        val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (streamUri != null) return streamUri
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            return clip.getItemAt(0).uri
        }
        return null
    }
}

private sealed interface ShareLoadState {
    data object Loading : ShareLoadState
    data class Ready(
        val draft: TransactionDraft,
        val categories: List<CategoryEntity>,
        val conceptHistory: List<ConceptUsage>,
        val duplicateExisting: TransactionEntity?,
        val warningMessage: String? = null,
    ) : ShareLoadState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareReceiptScreen(
    uri: Uri,
    mimeType: String?,
    container: com.gastosapp.data.AppContainer,
    onFinished: (saved: Boolean) -> Unit,
    extractText: suspend (Uri, String?) -> String = { targetUri, hint ->
        container.receiptTextExtractor.extractText(targetUri, hint)
    },
) {
    var loadState by remember { mutableStateOf<ShareLoadState>(ShareLoadState.Loading) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var isSendingFeedback by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(uri) {
        val categories = container.repository.getCategories()
        val conceptHistory = container.repository.getConceptHistory()
        val settings = container.preferences.settings.first()

        val extractionResult = runCatching {
            extractText(uri, mimeType)
        }

        val rawText = extractionResult.getOrNull().orEmpty()
        val parsed = ReceiptParserEngine.parse(rawText)
        val flowType = FlowClassifier.classify(parsed, settings.ownCuit)
        val counterparty = when (flowType) {
            TransactionType.INCOME -> parsed.origin ?: parsed.destination
            TransactionType.EXPENSE, TransactionType.INTERNAL_TRANSFER -> parsed.destination ?: parsed.origin
        }

        val duplicate = container.repository.findDuplicateByExternalId(parsed.externalId)
        val suggestedCategoryId = container.repository.suggestCategoryIdForCounterparty(
            cuitNormalized = counterparty?.cuitNormalized,
            accountNumber = counterparty?.accountNumber,
            type = flowType,
        ) ?: categories.firstOrNull()?.id ?: 0L
        val suggestedCategory = categories.firstOrNull { it.id == suggestedCategoryId }

        val amountInput = parsed.amountCents?.let { MoneyParser.formatEditableInput(it) }.orEmpty()
        val warning = when {
            extractionResult.isFailure -> "No se pudo leer el archivo automáticamente. Podés cargar el monto manual."
            parsed.amountCents == null -> "No detectamos el monto automáticamente. Revisá o ingresalo manual."
            else -> null
        }

        loadState = ShareLoadState.Ready(
            draft = TransactionDraft(
                amountInput = amountInput,
                currency = parsed.currency,
                type = flowType,
                timestampEpochMillis = parsed.timestampEpochMillis ?: System.currentTimeMillis(),
                sourcePlatform = parsed.source.name,
                categoryId = suggestedCategoryId,
                concept = parsed.motif.orEmpty(),
                isFixed = flowType == TransactionType.EXPENSE && (suggestedCategory?.isDefaultFixed == true),
                counterpartyName = counterparty?.name,
                counterpartyCuit = counterparty?.cuitNormalized,
                counterpartyAccount = counterparty?.accountNumber,
                externalId = parsed.externalId,
            ),
            categories = categories,
            conceptHistory = conceptHistory,
            duplicateExisting = duplicate,
            warningMessage = warning,
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    Box(modifier = Modifier.fillMaxSize()) {
        ModalBottomSheet(
            onDismissRequest = { onFinished(false) },
            sheetState = sheetState,
        ) {
            when (val current = loadState) {
                ShareLoadState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Leyendo comprobante offline...",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                is ShareLoadState.Ready -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (!current.warningMessage.isNullOrBlank()) {
                            Text(
                                text = current.warningMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        }
                        TransactionEditorContent(
                            initialDraft = current.draft,
                            categories = current.categories,
                            conceptHistory = current.conceptHistory,
                            duplicateExisting = current.duplicateExisting,
                            autoFocusAmount = current.draft.amountInput.isEmpty(),
                            onOpenFeedback = { showFeedbackDialog = true },
                            onCancel = { onFinished(false) },
                            onSave = { updatedDraft, allowDup ->
                                val cents = MoneyParser.parseUserInputToCents(updatedDraft.amountInput) ?: return@TransactionEditorContent
                                scope.launch {
                                    container.repository.insertTransaction(
                                        TransactionEntity(
                                            amountCents = cents,
                                            currency = updatedDraft.currency.name,
                                            type = updatedDraft.type.name,
                                            timestampEpochMillis = updatedDraft.timestampEpochMillis,
                                            sourcePlatform = updatedDraft.sourcePlatform,
                                            categoryId = updatedDraft.categoryId,
                                            concept = updatedDraft.concept.ifBlank { null },
                                            notes = updatedDraft.notes.ifBlank { null },
                                            isFixed = updatedDraft.type == TransactionType.EXPENSE && updatedDraft.isFixed,
                                            counterpartyName = updatedDraft.counterpartyName,
                                            counterpartyCuit = updatedDraft.counterpartyCuit,
                                            counterpartyAccount = updatedDraft.counterpartyAccount,
                                            externalId = updatedDraft.externalId,
                                        ),
                                        allowDuplicateOverride = allowDup,
                                    )
                                    onFinished(true)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showFeedbackDialog) {
        FeedbackDialog(
            isConfigured = container.feedbackRepository.isConfigured,
            isSending = isSendingFeedback,
            onDismiss = { showFeedbackDialog = false },
            onSubmit = { kind, title, message, contact, includeDeviceInfo ->
                isSendingFeedback = true
                try {
                    val outcome = container.feedbackRepository.submitFeedback(
                        kind = kind,
                        title = title,
                        message = message,
                        contact = contact,
                        includeDeviceInfo = includeDeviceInfo,
                    )
                    feedbackOutcomeMessage(outcome)?.let { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                    outcome
                } finally {
                    isSendingFeedback = false
                }
            },
        )
    }
}
