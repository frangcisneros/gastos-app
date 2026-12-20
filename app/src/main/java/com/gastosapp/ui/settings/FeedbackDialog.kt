package com.gastosapp.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gastosapp.data.feedback.FeedbackKind
import com.gastosapp.data.feedback.FeedbackSubmitOutcome
import kotlinx.coroutines.launch

/**
 * Formats a user-facing status message for a feedback submission outcome, or null for inline errors.
 */
fun feedbackOutcomeMessage(outcome: FeedbackSubmitOutcome): String? = when (outcome) {
    is FeedbackSubmitOutcome.Sent -> {
        val issueSuffix = outcome.issueNumber?.let { " (#$it)" }.orEmpty()
        "Feedback enviado. ¡Gracias!$issueSuffix"
    }
    is FeedbackSubmitOutcome.QueuedOffline -> {
        "Sin conexión: guardado en pendientes para reenviar cuando tengas Internet."
    }
    is FeedbackSubmitOutcome.ValidationError -> null
}

/**
 * Persistent compact action button to open the feedback dialog from any screen or sheet.
 */
@Composable
fun FeedbackActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pendingCount: Int = 0,
    compact: Boolean = false,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        contentPadding = if (compact) {
            PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        } else {
            PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        },
    ) {
        Icon(
            imageVector = Icons.Outlined.Feedback,
            contentDescription = null,
            modifier = Modifier.size(if (compact) 16.dp else 18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (pendingCount > 0) "Feedback ($pendingCount)" else "Feedback",
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun FeedbackDialog(
    isConfigured: Boolean,
    isSending: Boolean,
    onDismiss: () -> Unit,
    onSubmit: suspend (
        kind: FeedbackKind,
        title: String,
        message: String,
        contact: String,
        includeDeviceInfo: Boolean,
    ) -> FeedbackSubmitOutcome,
) {
    var selectedKind by remember { mutableStateOf(FeedbackKind.BUG) }
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(true) }
    var inlineError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Enviar feedback",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = !isSending,
                        onClick = onDismiss,
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        enabled = isConfigured && !isSending,
                        onClick = {
                            if (message.trim().length < 5) {
                                inlineError = "Contanos un poco más (mínimo 5 caracteres)."
                                return@Button
                            }
                            inlineError = null
                            scope.launch {
                                val outcome = onSubmit(
                                    selectedKind,
                                    title,
                                    message,
                                    contact,
                                    includeDeviceInfo,
                                )
                                when (outcome) {
                                    is FeedbackSubmitOutcome.Sent,
                                    is FeedbackSubmitOutcome.QueuedOffline -> onDismiss()
                                    is FeedbackSubmitOutcome.ValidationError -> {
                                        inlineError = outcome.message
                                    }
                                }
                            }
                        },
                    ) {
                        Text(if (isSending) "Enviando…" else "Enviar")
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!isConfigured) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Text(
                                text = "Esta compilación no tiene configurado feedbackEndpoint en local.properties o GitHub Secrets.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    Text(
                        text = "Tipo de reporte",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeedbackKind.entries.forEach { kind ->
                            FilterChip(
                                selected = selectedKind == kind,
                                enabled = !isSending,
                                onClick = { selectedKind = kind },
                                label = { Text(kind.labelEs) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        enabled = !isSending,
                        label = { Text("Título (opcional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = message,
                        onValueChange = {
                            if (it.length <= 4000) message = it
                            if (inlineError != null) inlineError = null
                        },
                        enabled = !isSending,
                        label = { Text("¿Qué pasó o qué te gustaría mejorar?") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = contact,
                        onValueChange = { if (it.length <= 120) contact = it },
                        enabled = !isSending,
                        label = { Text("Contacto (opcional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Adjuntar info técnica (versión, modelo, Android)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Nunca se envían gastos, CUIT ni movimientos.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = includeDeviceInfo,
                            enabled = !isSending,
                            onCheckedChange = { includeDeviceInfo = it },
                        )
                    }

                    if (!inlineError.isNullOrBlank()) {
                        Text(
                            text = inlineError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
