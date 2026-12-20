package com.gastosapp.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.local.TransactionEntity
import com.gastosapp.domain.ConceptNormalizer
import com.gastosapp.domain.ConceptUsage
import com.gastosapp.domain.TransactionType
import com.gastosapp.parser.CuitNormalizer
import com.gastosapp.parser.CurrencyCode
import com.gastosapp.parser.MoneyParser
import com.gastosapp.parser.SpanishDateParser
import com.gastosapp.ui.settings.FeedbackActionButton
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TransactionDraft(
    val id: Long = 0L,
    val amountInput: String = "",
    val currency: CurrencyCode = CurrencyCode.ARS,
    val type: TransactionType = TransactionType.EXPENSE,
    val timestampEpochMillis: Long = System.currentTimeMillis(),
    val sourcePlatform: String = "MANUAL",
    val categoryId: Long = 0L,
    val concept: String = "",
    val notes: String = "",
    val isFixed: Boolean = false,
    val counterpartyName: String? = null,
    val counterpartyCuit: String? = null,
    val counterpartyAccount: String? = null,
    val externalId: String? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorContent(
    initialDraft: TransactionDraft,
    categories: List<CategoryEntity>,
    conceptHistory: List<ConceptUsage>,
    duplicateExisting: TransactionEntity? = null,
    autoFocusAmount: Boolean = false,
    showDeleteButton: Boolean = false,
    onOpenFeedback: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onCancel: () -> Unit,
    onSave: (TransactionDraft, Boolean) -> Unit,
) {
    var draft by remember(initialDraft) { mutableStateOf(initialDraft) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var saveDuplicateAnyway by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(autoFocusAmount) {
        if (autoFocusAmount) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val filteredCategories = remember(categories, draft.type) {
        when (draft.type) {
            TransactionType.INCOME -> categories.filter { it.flowKind == "INCOME" || it.flowKind == "BOTH" }
            TransactionType.EXPENSE -> categories.filter { it.flowKind == "EXPENSE" || it.flowKind == "BOTH" }
            TransactionType.INTERNAL_TRANSFER -> categories
        }
    }

    LaunchedEffect(filteredCategories, draft.type) {
        if (filteredCategories.isNotEmpty() && filteredCategories.none { it.id == draft.categoryId }) {
            val defaultCat = when (draft.type) {
                TransactionType.INTERNAL_TRANSFER ->
                    filteredCategories.firstOrNull { it.name == "Transferencias" } ?: filteredCategories.first()
                TransactionType.INCOME ->
                    filteredCategories.firstOrNull { it.name == "Otros ingresos" } ?: filteredCategories.first()
                TransactionType.EXPENSE ->
                    filteredCategories.firstOrNull { it.name == "Otros" } ?: filteredCategories.first()
            }
            draft = draft.copy(
                categoryId = defaultCat.id,
                isFixed = if (draft.type == TransactionType.EXPENSE) defaultCat.isDefaultFixed else false,
            )
        }
    }

    val suggestions = remember(draft.concept, conceptHistory) {
        ConceptNormalizer.suggestConcepts(draft.concept, conceptHistory, limit = 6)
    }

    val dateFormatted = remember(draft.timestampEpochMillis) {
        val dt = Instant.ofEpochMilli(draft.timestampEpochMillis)
            .atZone(SpanishDateParser.ARGENTINA_ZONE)
            .toLocalDateTime()
        dt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-AR")))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            ) {
                Text(
                    text = when {
                        draft.id > 0L -> "Editar movimiento"
                        draft.sourcePlatform != "MANUAL" -> "Comprobante ${formatPlatformLabel(draft.sourcePlatform)}"
                        else -> "Nuevo movimiento"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = dateFormatted,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onOpenFeedback != null) {
                    FeedbackActionButton(
                        onClick = onOpenFeedback,
                        compact = true,
                    )
                }
                if (showDeleteButton && onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Eliminar",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (duplicateExisting != null) {
            val dupDate = Instant.ofEpochMilli(duplicateExisting.timestampEpochMillis)
                .atZone(SpanishDateParser.ARGENTINA_ZONE)
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
            val dupCurrency = runCatching { CurrencyCode.valueOf(duplicateExisting.currency) }
                .getOrDefault(CurrencyCode.ARS)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Comprobante ya registrado el $dupDate (${MoneyParser.format(duplicateExisting.amountCents, dupCurrency)})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Guardar igual como copia",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Switch(
                            checked = saveDuplicateAnyway,
                            onCheckedChange = { saveDuplicateAnyway = it },
                        )
                    }
                }
            }
        }

        if (!draft.counterpartyName.isNullOrBlank() || !draft.counterpartyCuit.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (!draft.counterpartyName.isNullOrBlank()) {
                        Text(
                            text = draft.counterpartyName!!,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    val meta = buildList {
                        draft.counterpartyCuit?.let { add("CUIT ${CuitNormalizer.format(it)}") }
                        draft.counterpartyAccount?.let { add("CBU/CVU ...${it.takeLast(6)}") }
                    }.joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val flowOptions = listOf(
            TransactionType.EXPENSE to "Gasto",
            TransactionType.INCOME to "Ingreso",
            TransactionType.INTERNAL_TRANSFER to "Interna",
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            flowOptions.forEachIndexed { index, (type, label) ->
                SegmentedButton(
                    selected = draft.type == type,
                    onClick = { draft = draft.copy(type = type) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = flowOptions.size),
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OutlinedTextField(
                value = draft.amountInput,
                onValueChange = {
                    draft = draft.copy(amountInput = it)
                    amountError = null
                },
                label = { Text("Monto") },
                prefix = { Text(draft.currency.symbol + " ") },
                isError = amountError != null,
                supportingText = amountError?.let { msg -> { Text(msg) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(
                    selected = draft.currency == CurrencyCode.ARS,
                    onClick = { draft = draft.copy(currency = CurrencyCode.ARS) },
                    label = { Text("ARS") },
                )
                FilterChip(
                    selected = draft.currency == CurrencyCode.USD,
                    onClick = { draft = draft.copy(currency = CurrencyCode.USD) },
                    label = { Text("USD") },
                )
            }
        }

        Text(
            text = "Categoría",
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            filteredCategories.forEach { category ->
                FilterChip(
                    selected = draft.categoryId == category.id,
                    onClick = {
                        draft = draft.copy(
                            categoryId = category.id,
                            isFixed = if (draft.type == TransactionType.EXPENSE) category.isDefaultFixed else false,
                        )
                    },
                    label = { Text(category.name) },
                )
            }
        }

        OutlinedTextField(
            value = draft.concept,
            onValueChange = { draft = draft.copy(concept = it) },
            label = { Text("Concepto / etiqueta (ej. Milanesas, Nafta)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (suggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { sug ->
                    SuggestionChip(
                        onClick = { draft = draft.copy(concept = sug.concept) },
                        label = {
                            val badge = if (sug.count > 1) " (${sug.count})" else ""
                            Text("${sug.concept}$badge")
                        },
                    )
                }
            }
        }

        if (draft.type == TransactionType.EXPENSE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gasto fijo mensual",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Se usa para proyectar el cierre del mes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = draft.isFixed,
                    onCheckedChange = { draft = draft.copy(isFixed = it) },
                )
            }
        }

        OutlinedTextField(
            value = draft.notes,
            onValueChange = { draft = draft.copy(notes = it) },
            label = { Text("Nota opcional") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            ) {
                Text("Cancelar")
            }
            val blockedByDuplicate = duplicateExisting != null && !saveDuplicateAnyway
            Button(
                onClick = {
                    val cents = MoneyParser.parseUserInputToCents(draft.amountInput)
                    if (cents == null || cents <= 0L) {
                        amountError = "Ingresá un monto válido mayor a 0"
                    } else {
                        onSave(draft, saveDuplicateAnyway)
                    }
                },
                enabled = !blockedByDuplicate,
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.weight(1f),
            ) {
                Text(if (draft.id > 0L) "Actualizar" else "Guardar")
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

fun formatPlatformLabel(sourcePlatform: String): String = when (sourcePlatform) {
    "MERCADO_PAGO" -> "Mercado Pago"
    "BRUBANK" -> "Brubank"
    "MANUAL" -> "Manual"
    else -> "Comprobante"
}
