package com.gastosapp.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.gastosapp.data.local.AppDatabase
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.local.SavingsAccountEntity
import com.gastosapp.data.local.TransactionEntity
import com.gastosapp.data.preferences.UserPreferencesRepository
import com.gastosapp.domain.SavingsDisplayMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtEpochMillis: Long,
    val ownCuit: String = "",
    val usdExchangeRateCents: Long = 120_000L,
    val savingsDisplayMode: String = SavingsDisplayMode.SEPARATE.name,
    val categories: List<BackupCategory> = emptyList(),
    val transactions: List<BackupTransaction> = emptyList(),
    val savingsAccounts: List<BackupSavingsAccount> = emptyList(),
)

@Serializable
data class BackupCategory(
    val name: String,
    val flowKind: String,
    val isDefaultFixed: Boolean,
    val sortOrder: Int,
)

@Serializable
data class BackupTransaction(
    val amountCents: Long,
    val currency: String,
    val type: String,
    val timestampEpochMillis: Long,
    val sourcePlatform: String,
    val categoryName: String,
    val categoryFlowKind: String,
    val concept: String? = null,
    val notes: String? = null,
    val isFixed: Boolean = false,
    val counterpartyName: String? = null,
    val counterpartyCuit: String? = null,
    val counterpartyAccount: String? = null,
    val externalId: String? = null,
    val createdAtEpochMillis: Long,
)

@Serializable
data class BackupSavingsAccount(
    val name: String,
    val platform: String,
    val currency: String,
    val balanceCents: Long,
    val updatedAtEpochMillis: Long,
    val notes: String? = null,
)

data class ImportResult(
    val importedTransactions: Int,
    val skippedDuplicates: Int,
    val importedSavings: Int,
)

class BackupManager(
    private val context: Context,
    private val database: AppDatabase,
    private val preferences: UserPreferencesRepository,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportToUri(uri: Uri): Int = withContext(Dispatchers.IO) {
        val settings = preferences.settings.first()
        val categories = database.categoryDao().getAll()
        val categoryMap = categories.associateBy { it.id }
        val transactions = database.transactionDao().getAll()
        val savings = database.savingsDao().getAll()

        val payload = BackupPayload(
            schemaVersion = 1,
            exportedAtEpochMillis = System.currentTimeMillis(),
            ownCuit = settings.ownCuit,
            usdExchangeRateCents = settings.usdExchangeRateCents,
            savingsDisplayMode = settings.savingsDisplayMode.name,
            categories = categories.map {
                BackupCategory(
                    name = it.name,
                    flowKind = it.flowKind,
                    isDefaultFixed = it.isDefaultFixed,
                    sortOrder = it.sortOrder,
                )
            },
            transactions = transactions.map { tx ->
                val cat = categoryMap[tx.categoryId]
                BackupTransaction(
                    amountCents = tx.amountCents,
                    currency = tx.currency,
                    type = tx.type,
                    timestampEpochMillis = tx.timestampEpochMillis,
                    sourcePlatform = tx.sourcePlatform,
                    categoryName = cat?.name ?: "Otros",
                    categoryFlowKind = cat?.flowKind ?: "EXPENSE",
                    concept = tx.concept,
                    notes = tx.notes,
                    isFixed = tx.isFixed,
                    counterpartyName = tx.counterpartyName,
                    counterpartyCuit = tx.counterpartyCuit,
                    counterpartyAccount = tx.counterpartyAccount,
                    externalId = tx.externalId,
                    createdAtEpochMillis = tx.createdAtEpochMillis,
                )
            },
            savingsAccounts = savings.map {
                BackupSavingsAccount(
                    name = it.name,
                    platform = it.platform,
                    currency = it.currency,
                    balanceCents = it.balanceCents,
                    updatedAtEpochMillis = it.updatedAtEpochMillis,
                    notes = it.notes,
                )
            },
        )

        val serialized = json.encodeToString(payload)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(serialized.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("No se pudo escribir el archivo de backup")

        transactions.size
    }

    suspend fun importFromUri(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use {
            it.bufferedReader(Charsets.UTF_8).readText()
        } ?: throw IllegalStateException("No se pudo abrir el archivo de backup")

        val payload = json.decodeFromString<BackupPayload>(raw)
        var importedTx = 0
        var skippedDup = 0
        var importedSavings = 0

        database.withTransaction {
            val catDao = database.categoryDao()
            val txDao = database.transactionDao()
            val savingsDao = database.savingsDao()

            for (cat in payload.categories) {
                catDao.insert(
                    CategoryEntity(
                        name = cat.name,
                        flowKind = cat.flowKind,
                        isDefaultFixed = cat.isDefaultFixed,
                        sortOrder = cat.sortOrder,
                    )
                )
            }

            val allCats = catDao.getAll()
            val catLookup = allCats.associateBy { "${it.name}|${it.flowKind}" }.toMutableMap()
            val catByName = allCats.associateBy { it.name }.toMutableMap()
            val fallbackCatId = allCats.firstOrNull { it.name == "Otros" }?.id
                ?: allCats.firstOrNull()?.id
                ?: catDao.insert(CategoryEntity(name = "Otros", flowKind = "EXPENSE"))

            for (tx in payload.transactions) {
                if (!tx.externalId.isNullOrBlank()) {
                    val existing = txDao.findByExternalId(tx.externalId)
                    if (existing != null) {
                        skippedDup++
                        continue
                    }
                }
                val catKey = "${tx.categoryName}|${tx.categoryFlowKind}"
                val resolvedCatId = catLookup[catKey]?.id
                    ?: catByName[tx.categoryName]?.id
                    ?: run {
                        val newCat = CategoryEntity(
                            name = tx.categoryName,
                            flowKind = tx.categoryFlowKind,
                            sortOrder = 99,
                        )
                        val insertedId = catDao.insert(newCat)
                        if (insertedId > 0) {
                            val persisted = catDao.getById(insertedId)
                            if (persisted != null) {
                                catLookup[catKey] = persisted
                                catByName[persisted.name] = persisted
                            }
                            insertedId
                        } else {
                            fallbackCatId
                        }
                    }

                val rowId = txDao.insertIgnore(
                    TransactionEntity(
                        amountCents = tx.amountCents,
                        currency = tx.currency,
                        type = tx.type,
                        timestampEpochMillis = tx.timestampEpochMillis,
                        sourcePlatform = tx.sourcePlatform,
                        categoryId = resolvedCatId,
                        concept = tx.concept,
                        notes = tx.notes,
                        isFixed = tx.isFixed,
                        counterpartyName = tx.counterpartyName,
                        counterpartyCuit = tx.counterpartyCuit,
                        counterpartyAccount = tx.counterpartyAccount,
                        externalId = tx.externalId,
                        createdAtEpochMillis = tx.createdAtEpochMillis,
                    )
                )
                if (rowId > 0) importedTx++ else skippedDup++
            }

            val existingSavings = savingsDao.getAll().map { "${it.name}|${it.platform}|${it.currency}" }.toSet()
            for (acc in payload.savingsAccounts) {
                val key = "${acc.name}|${acc.platform}|${acc.currency}"
                if (key !in existingSavings) {
                    savingsDao.insert(
                        SavingsAccountEntity(
                            name = acc.name,
                            platform = acc.platform,
                            currency = acc.currency,
                            balanceCents = acc.balanceCents,
                            updatedAtEpochMillis = acc.updatedAtEpochMillis,
                            notes = acc.notes,
                        )
                    )
                    importedSavings++
                }
            }
        }

        if (payload.ownCuit.isNotBlank()) {
            preferences.setOwnCuit(payload.ownCuit)
        }
        if (payload.usdExchangeRateCents >= 100L) {
            preferences.setUsdExchangeRateCents(payload.usdExchangeRateCents)
        }
        runCatching { SavingsDisplayMode.valueOf(payload.savingsDisplayMode) }.getOrNull()?.let {
            preferences.setSavingsDisplayMode(it)
        }

        ImportResult(
            importedTransactions = importedTx,
            skippedDuplicates = skippedDup,
            importedSavings = importedSavings,
        )
    }
}
