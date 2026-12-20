package com.gastosapp.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.local.TransactionEntity
import com.gastosapp.domain.TransactionType
import com.gastosapp.parser.CurrencyCode
import com.gastosapp.parser.MoneyParser
import com.gastosapp.parser.SpanishDateParser
import com.gastosapp.ui.components.TransactionDraft
import com.gastosapp.ui.components.TransactionEditorContent
import com.gastosapp.ui.components.formatPlatformLabel
import com.gastosapp.ui.theme.ExpenseColorDark
import com.gastosapp.ui.theme.ExpenseColorLight
import com.gastosapp.ui.theme.IncomeColorDark
import com.gastosapp.ui.theme.IncomeColorLight
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenFeedback: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeDraft by remember { mutableStateOf<TransactionDraft?>(null) }
    var isNewManualEntry by remember { mutableStateOf(false) }

    val categoryById = remember(state.categories) {
        state.categories.associateBy { it.id }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    val defaultCat = state.categories.firstOrNull { it.name == "Otros" }
                        ?: state.categories.firstOrNull { it.flowKind == "EXPENSE" }
                        ?: state.categories.firstOrNull()
                    isNewManualEntry = true
                    activeDraft = TransactionDraft(
                        categoryId = defaultCat?.id ?: 0L,
                        isFixed = defaultCat?.isDefaultFixed == true,
                    )
                }
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Cargar movimiento")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                MonthSelectorHeader(
                    month = state.selectedMonth,
                    onPrevious = viewModel::previousMonth,
                    onNext = viewModel::nextMonth,
                )
            }

            item {
                MonthlySummaryCard(
                    incomeCents = state.summary.totalIncomeCents,
                    expenseCents = state.summary.totalExpenseCents,
                    netCents = state.summary.netBalanceCents,
                )
            }

            if (state.dayGroups.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Sin movimientos en este mes.\nTocá + para cargar o compartí un comprobante.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                state.dayGroups.forEach { group ->
                    item(key = "header_${group.date}") {
                        Text(
                            text = formatDayHeader(group.date),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(group.items, key = { it.id }) { tx ->
                        TransactionRowCard(
                            tx = tx,
                            category = categoryById[tx.categoryId],
                            onClick = {
                                val parsedCurrency = runCatching { CurrencyCode.valueOf(tx.currency) }
                                    .getOrDefault(CurrencyCode.ARS)
                                val parsedType = runCatching { TransactionType.valueOf(tx.type) }
                                    .getOrDefault(TransactionType.EXPENSE)
                                isNewManualEntry = false
                                activeDraft = TransactionDraft(
                                    id = tx.id,
                                    amountInput = MoneyParser.formatEditableInput(tx.amountCents),
                                    currency = parsedCurrency,
                                    type = parsedType,
                                    timestampEpochMillis = tx.timestampEpochMillis,
                                    sourcePlatform = tx.sourcePlatform,
                                    categoryId = tx.categoryId,
                                    concept = tx.concept.orEmpty(),
                                    notes = tx.notes.orEmpty(),
                                    isFixed = tx.isFixed,
                                    counterpartyName = tx.counterpartyName,
                                    counterpartyCuit = tx.counterpartyCuit,
                                    counterpartyAccount = tx.counterpartyAccount,
                                    externalId = tx.externalId,
                                )
                            },
                        )
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }

    val currentDraft = activeDraft
    if (currentDraft != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeDraft = null },
            sheetState = sheetState,
        ) {
            TransactionEditorContent(
                initialDraft = currentDraft,
                categories = state.categories,
                conceptHistory = state.conceptHistory,
                autoFocusAmount = isNewManualEntry,
                showDeleteButton = currentDraft.id > 0L,
                onOpenFeedback = onOpenFeedback,
                onDelete = {
                    viewModel.deleteTransaction(currentDraft.id)
                    activeDraft = null
                },
                onCancel = { activeDraft = null },
                onSave = { updatedDraft, allowDup ->
                    viewModel.saveDraft(updatedDraft, allowDup)
                    activeDraft = null
                },
            )
        }
    }
}

@Composable
fun MonthSelectorHeader(
    month: YearMonth,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val label = remember(month) {
        val formatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-AR"))
        month.atDay(1).format(formatter).replaceFirstChar { it.titlecase(Locale.forLanguageTag("es-AR")) }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mes anterior")
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = onNext) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Mes siguiente")
        }
    }
}

@Composable
private fun MonthlySummaryCard(
    incomeCents: Long,
    expenseCents: Long,
    netCents: Long,
) {
    val dark = isSystemInDarkTheme()
    val incomeColor = if (dark) IncomeColorDark else IncomeColorLight
    val expenseColor = if (dark) ExpenseColorDark else ExpenseColorLight

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Balance del mes",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = MoneyParser.format(netCents, CurrencyCode.ARS),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (netCents >= 0L) incomeColor else expenseColor,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Ingresos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = MoneyParser.format(incomeCents, CurrencyCode.ARS),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = incomeColor,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Gastos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = MoneyParser.format(expenseCents, CurrencyCode.ARS),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = expenseColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionRowCard(
    tx: TransactionEntity,
    category: CategoryEntity?,
    onClick: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val incomeColor = if (dark) IncomeColorDark else IncomeColorLight
    val expenseColor = if (dark) ExpenseColorDark else ExpenseColorLight

    val txType = runCatching { TransactionType.valueOf(tx.type) }.getOrDefault(TransactionType.EXPENSE)
    val currency = runCatching { CurrencyCode.valueOf(tx.currency) }.getOrDefault(CurrencyCode.ARS)

    val amountColor = when (txType) {
        TransactionType.INCOME -> incomeColor
        TransactionType.EXPENSE -> expenseColor
        TransactionType.INTERNAL_TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val amountPrefix = when (txType) {
        TransactionType.INCOME -> "+"
        TransactionType.EXPENSE -> "-"
        TransactionType.INTERNAL_TRANSFER -> ""
    }

    val title = tx.concept?.takeIf { it.isNotBlank() }
        ?: tx.counterpartyName?.takeIf { it.isNotBlank() }
        ?: category?.name
        ?: "Movimiento"

    val timeStr = remember(tx.timestampEpochMillis) {
        Instant.ofEpochMilli(tx.timestampEpochMillis)
            .atZone(SpanishDateParser.ARGENTINA_ZONE)
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    val subtitleParts = buildList {
        category?.name?.let { add(it) }
        if (!tx.concept.isNullOrBlank() && !tx.counterpartyName.isNullOrBlank()) {
            add(tx.counterpartyName)
        }
        add(formatPlatformLabel(tx.sourcePlatform))
        if (tx.isFixed) add("Fijo")
        if (txType == TransactionType.INTERNAL_TRANSFER) add("Transferencia interna")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.extraSmall,
                    ) {
                        Text(
                            text = timeStr,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = subtitleParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "$amountPrefix${MoneyParser.format(tx.amountCents, currency)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = amountColor,
            )
        }
    }
}

private fun formatDayHeader(date: LocalDate): String {
    val today = LocalDate.now(SpanishDateParser.ARGENTINA_ZONE)
    return when (date) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-AR")))
            .replaceFirstChar { it.titlecase(Locale.forLanguageTag("es-AR")) }
    }
}
