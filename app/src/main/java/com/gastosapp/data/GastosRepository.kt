package com.gastosapp.data

import com.gastosapp.data.local.AppDatabase
import com.gastosapp.data.local.CategoryEntity
import com.gastosapp.data.local.SavingsAccountEntity
import com.gastosapp.data.local.TransactionEntity
import com.gastosapp.domain.AnalyticsTransaction
import com.gastosapp.domain.ConceptNormalizer
import com.gastosapp.domain.ConceptSuggestion
import com.gastosapp.domain.ConceptUsage
import com.gastosapp.domain.TransactionType
import com.gastosapp.parser.CurrencyCode
import com.gastosapp.parser.SpanishDateParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.YearMonth

class GastosRepository(private val database: AppDatabase) {

    private val categoryDao = database.categoryDao()
    private val transactionDao = database.transactionDao()
    private val savingsDao = database.savingsDao()

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()

    suspend fun getCategories(): List<CategoryEntity> {
        val existing = categoryDao.getAll()
        if (existing.isEmpty()) {
            categoryDao.insertAll(AppDatabase.defaultCategories())
            return categoryDao.getAll()
        }
        return existing
    }

    suspend fun addCategory(name: String, flowKind: String, isDefaultFixed: Boolean): Long {
        val clean = ConceptNormalizer.cleanDisplay(name)
        if (clean.isEmpty()) return -1L
        return categoryDao.insert(
            CategoryEntity(
                name = clean,
                flowKind = flowKind,
                isDefaultFixed = isDefaultFixed,
                sortOrder = 50,
            )
        )
    }

    suspend fun updateCategory(category: CategoryEntity) = categoryDao.update(category)

    suspend fun deleteCategory(id: Long) = categoryDao.deleteById(id)

    fun observeMonthTransactions(yearMonth: YearMonth): Flow<List<TransactionEntity>> {
        val (start, end) = monthRangeMillis(yearMonth)
        return transactionDao.observeBetween(start, end)
    }

    suspend fun getMonthTransactions(yearMonth: YearMonth): List<TransactionEntity> {
        val (start, end) = monthRangeMillis(yearMonth)
        return transactionDao.getBetween(start, end)
    }

    suspend fun findDuplicateByExternalId(externalId: String?): TransactionEntity? {
        if (externalId.isNullOrBlank()) return null
        return transactionDao.findByExternalId(externalId)
    }

    suspend fun suggestCategoryIdForCounterparty(
        cuitNormalized: String?,
        accountNumber: String?,
        type: TransactionType,
    ): Long? {
        if (!cuitNormalized.isNullOrBlank()) {
            val fromCuit = transactionDao.findTopCategoryForCuit(cuitNormalized)
            if (fromCuit != null) return fromCuit
        }
        if (!accountNumber.isNullOrBlank()) {
            val fromAccount = transactionDao.findTopCategoryForAccount(accountNumber)
            if (fromAccount != null) return fromAccount
        }
        val categories = getCategories()
        return when (type) {
            TransactionType.INCOME ->
                categories.firstOrNull { it.flowKind == "INCOME" && it.name == "Otros ingresos" }?.id
                    ?: categories.firstOrNull { it.flowKind == "INCOME" }?.id
            TransactionType.INTERNAL_TRANSFER ->
                categories.firstOrNull { it.name == "Transferencias" }?.id
                    ?: categories.firstOrNull()?.id
            TransactionType.EXPENSE ->
                categories.firstOrNull { it.name == "Otros" }?.id
                    ?: categories.firstOrNull { it.flowKind == "EXPENSE" }?.id
        }
    }

    fun observeConceptHistory(): Flow<List<ConceptUsage>> {
        return transactionDao.observeConceptFrequencies().map { rows ->
            rows.map { ConceptUsage(it.concept, it.cnt) }
        }
    }

    suspend fun getConceptHistory(): List<ConceptUsage> {
        return transactionDao.getConceptFrequencies().map { ConceptUsage(it.concept, it.cnt) }
    }

    suspend fun suggestConcepts(query: String, limit: Int = 6): List<ConceptSuggestion> {
        val history = getConceptHistory()
        return ConceptNormalizer.suggestConcepts(query, history, limit)
    }

    suspend fun insertTransaction(tx: TransactionEntity, allowDuplicateOverride: Boolean = false): Long {
        val cleanedConcept = tx.concept?.let { ConceptNormalizer.cleanDisplay(it) }?.takeIf { it.isNotEmpty() }
        val sanitized = tx.copy(
            concept = cleanedConcept,
            externalId = if (allowDuplicateOverride) null else tx.externalId?.takeIf { it.isNotBlank() },
        )
        return transactionDao.insert(sanitized)
    }

    suspend fun updateTransaction(tx: TransactionEntity) {
        val cleanedConcept = tx.concept?.let { ConceptNormalizer.cleanDisplay(it) }?.takeIf { it.isNotEmpty() }
        transactionDao.update(tx.copy(concept = cleanedConcept))
    }

    suspend fun deleteTransaction(id: Long) = transactionDao.deleteById(id)

    fun observeSavings(): Flow<List<SavingsAccountEntity>> = savingsDao.observeAll()

    suspend fun upsertSavings(account: SavingsAccountEntity): Long {
        return savingsDao.insert(account.copy(updatedAtEpochMillis = System.currentTimeMillis()))
    }

    suspend fun updateSavingsBalance(account: SavingsAccountEntity, newBalanceCents: Long) {
        savingsDao.update(
            account.copy(
                balanceCents = newBalanceCents,
                updatedAtEpochMillis = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteSavings(id: Long) = savingsDao.deleteById(id)

    fun TransactionEntity.toAnalytics(): AnalyticsTransaction {
        val parsedCurrency = runCatching { CurrencyCode.valueOf(currency) }.getOrDefault(CurrencyCode.ARS)
        val parsedType = runCatching { TransactionType.valueOf(type) }.getOrDefault(TransactionType.EXPENSE)
        return AnalyticsTransaction(
            amountCents = amountCents,
            currency = parsedCurrency,
            type = parsedType,
            categoryId = categoryId,
            concept = concept,
            counterpartyCuit = counterpartyCuit,
            isFixed = isFixed,
            timestampEpochMillis = timestampEpochMillis,
        )
    }

    companion object {
        fun monthRangeMillis(yearMonth: YearMonth): Pair<Long, Long> {
            val zone = SpanishDateParser.ARGENTINA_ZONE
            val start = yearMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            return start to end
        }
    }
}
