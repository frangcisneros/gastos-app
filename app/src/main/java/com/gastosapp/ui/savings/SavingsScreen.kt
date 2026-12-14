package com.gastosapp.ui.savings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gastosapp.data.local.SavingsAccountEntity
import com.gastosapp.domain.SavingsDisplayMode
import com.gastosapp.parser.CurrencyCode
import com.gastosapp.parser.MoneyParser
import com.gastosapp.parser.SpanishDateParser
import java.time.Instant
import java.time.format.DateTimeFormatter

@Composable
fun SavingsScreen(
    viewModel: SavingsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingBalanceAccount by remember { mutableStateOf<SavingsAccountEntity?>(null) }
    var showRateDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Agregar ahorro")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "Ahorros unificados",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            item {
                val modes = listOf(
                    SavingsDisplayMode.SEPARATE to "Separado",
                    SavingsDisplayMode.ALL_ARS to "Todo en ARS",
                    SavingsDisplayMode.ALL_USD to "Todo en USD",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = state.displayMode == mode,
                            onClick = { viewModel.setDisplayMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (state.displayMode) {
                            SavingsDisplayMode.SEPARATE -> {
                                Text(
                                    text = "Totales por moneda",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = MoneyParser.format(state.totals.totalArsCents, CurrencyCode.ARS),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = MoneyParser.format(state.totals.totalUsdCents, CurrencyCode.USD, includeZeroCents = true),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            SavingsDisplayMode.ALL_ARS -> {
                                Text(
                                    text = "Total consolidado en ARS",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = MoneyParser.format(state.totals.consolidatedArsCents, CurrencyCode.ARS),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            SavingsDisplayMode.ALL_USD -> {
                                Text(
                                    text = "Total consolidado en USD",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = MoneyParser.format(state.totals.consolidatedUsdCents, CurrencyCode.USD, includeZeroCents = true),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showRateDialog = true },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Cotización manual: 1 USD = ${MoneyParser.format(state.usdExchangeRateCents, CurrencyCode.ARS)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Editar cotización",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            if (state.accounts.isEmpty()) {
                item {
                    Text(
                        text = "No tenés cuentas de ahorro cargadas.\nTocá + para agregar (ej. FCI Mercado Pago, Brubank USD, efectivo).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(state.accounts, key = { it.id }) { account ->
                    SavingsAccountCard(
                        account = account,
                        onEditBalance = { editingBalanceAccount = account },
                        onDelete = { viewModel.deleteAccount(account.id) },
                    )
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }

    if (showAddDialog) {
        AddSavingsAccountDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { newAccount ->
                viewModel.saveAccount(newAccount)
                showAddDialog = false
            },
        )
    }

    val editingAccount = editingBalanceAccount
    if (editingAccount != null) {
        EditBalanceDialog(
            account = editingAccount,
            onDismiss = { editingBalanceAccount = null },
            onConfirm = { newCents ->
                viewModel.updateBalance(editingAccount, newCents)
                editingBalanceAccount = null
            },
        )
    }

    if (showRateDialog) {
        EditUsdRateDialog(
            currentRateCents = state.usdExchangeRateCents,
            onDismiss = { showRateDialog = false },
            onConfirm = { newRate ->
                viewModel.setUsdExchangeRate(newRate)
                showRateDialog = false
            },
        )
    }
}

@Composable
private fun SavingsAccountCard(
    account: SavingsAccountEntity,
    onEditBalance: () -> Unit,
    onDelete: () -> Unit,
) {
    val currency = runCatching { CurrencyCode.valueOf(account.currency) }.getOrDefault(CurrencyCode.ARS)
    val updatedText = remember(account.updatedAtEpochMillis) {
        Instant.ofEpochMilli(account.updatedAtEpochMillis)
            .atZone(SpanishDateParser.ARGENTINA_ZONE)
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditBalance),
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
                    text = account.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${account.platform} · Act. $updatedText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = MoneyParser.format(account.balanceCents, currency, includeZeroCents = currency == CurrencyCode.USD),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Eliminar cuenta",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddSavingsAccountDialog(
    onDismiss: () -> Unit,
    onConfirm: (SavingsAccountEntity) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(CurrencyCode.ARS) }
    var balanceText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val presets = listOf(
        Triple("FCI Mercado Pago", "Mercado Pago", CurrencyCode.ARS),
        Triple("Caja ahorro ARS", "Brubank", CurrencyCode.ARS),
        Triple("Caja ahorro USD", "Brubank", CurrencyCode.USD),
        Triple("Efectivo USD", "Efectivo", CurrencyCode.USD),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva cuenta de ahorro") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { (presetName, presetPlatform, presetCurr) ->
                        SuggestionChip(
                            onClick = {
                                name = presetName
                                platform = presetPlatform
                                currency = presetCurr
                            },
                            label = { Text(presetName) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre (ej. FCI Mercado Pago)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = platform,
                    onValueChange = { platform = it },
                    label = { Text("Plataforma (ej. Mercado Pago, Brubank)") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = currency == CurrencyCode.ARS,
                        onClick = { currency = CurrencyCode.ARS },
                        label = { Text("ARS ($)") },
                    )
                    FilterChip(
                        selected = currency == CurrencyCode.USD,
                        onClick = { currency = CurrencyCode.USD },
                        label = { Text("USD (US$)") },
                    )
                }
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = {
                        balanceText = it
                        error = null
                    },
                    label = { Text("Saldo actual") },
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cents = MoneyParser.parseUserInputToCents(balanceText)
                    if (name.isBlank() || cents == null || cents < 0L) {
                        error = "Completá nombre y saldo válido"
                    } else {
                        onConfirm(
                            SavingsAccountEntity(
                                name = name.trim(),
                                platform = platform.trim().ifEmpty { "Otro" },
                                currency = currency.name,
                                balanceCents = cents,
                            )
                        )
                    }
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun EditBalanceDialog(
    account: SavingsAccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    var balanceText by remember(account) {
        mutableStateOf(MoneyParser.formatEditableInput(account.balanceCents))
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Actualizar saldo: ${account.name}") },
        text = {
            OutlinedTextField(
                value = balanceText,
                onValueChange = {
                    balanceText = it
                    error = null
                },
                label = { Text("Nuevo saldo (${account.currency})") },
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cents = MoneyParser.parseUserInputToCents(balanceText)
                    if (cents == null || cents < 0L) {
                        error = "Monto inválido"
                    } else {
                        onConfirm(cents)
                    }
                }
            ) {
                Text("Actualizar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun EditUsdRateDialog(
    currentRateCents: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    var rateText by remember(currentRateCents) {
        mutableStateOf(MoneyParser.formatEditableInput(currentRateCents))
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cotización manual USD -> ARS") },
        text = {
            OutlinedTextField(
                value = rateText,
                onValueChange = {
                    rateText = it
                    error = null
                },
                label = { Text("Pesos por 1 USD") },
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cents = MoneyParser.parseUserInputToCents(rateText)
                    if (cents == null || cents < 100L) {
                        error = "Ingresá una cotización válida"
                    } else {
                        onConfirm(cents)
                    }
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
