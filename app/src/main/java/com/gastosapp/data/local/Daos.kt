package com.gastosapp.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class ConceptFrequencyRow(
    val concept: String,
    val cnt: Int,
)

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TransactionDao {
    @Query(
        "SELECT * FROM transactions WHERE timestampEpochMillis >= :startMillis AND timestampEpochMillis < :endMillis ORDER BY timestampEpochMillis DESC, id DESC"
    )
    fun observeBetween(startMillis: Long, endMillis: Long): Flow<List<TransactionEntity>>

    @Query(
        "SELECT * FROM transactions WHERE timestampEpochMillis >= :startMillis AND timestampEpochMillis < :endMillis ORDER BY timestampEpochMillis DESC, id DESC"
    )
    suspend fun getBetween(startMillis: Long, endMillis: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY timestampEpochMillis DESC, id DESC")
    suspend fun getAll(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE externalId = :externalId LIMIT 1")
    suspend fun findByExternalId(externalId: String): TransactionEntity?

    @Query(
        """
        SELECT categoryId FROM transactions
        WHERE counterpartyCuit = :cuit
        GROUP BY categoryId
        ORDER BY COUNT(*) DESC, MAX(timestampEpochMillis) DESC
        LIMIT 1
        """
    )
    suspend fun findTopCategoryForCuit(cuit: String): Long?

    @Query(
        """
        SELECT categoryId FROM transactions
        WHERE counterpartyAccount = :account
        GROUP BY categoryId
        ORDER BY COUNT(*) DESC, MAX(timestampEpochMillis) DESC
        LIMIT 1
        """
    )
    suspend fun findTopCategoryForAccount(account: String): Long?

    @Query(
        """
        SELECT concept, COUNT(*) AS cnt FROM transactions
        WHERE concept IS NOT NULL AND TRIM(concept) != ''
        GROUP BY concept
        ORDER BY cnt DESC
        LIMIT 250
        """
    )
    suspend fun getConceptFrequencies(): List<ConceptFrequencyRow>

    @Query(
        """
        SELECT concept, COUNT(*) AS cnt FROM transactions
        WHERE concept IS NOT NULL AND TRIM(concept) != ''
        GROUP BY concept
        ORDER BY cnt DESC
        LIMIT 250
        """
    )
    fun observeConceptFrequencies(): Flow<List<ConceptFrequencyRow>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tx: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(tx: TransactionEntity): Long

    @Update
    suspend fun update(tx: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SavingsDao {
    @Query("SELECT * FROM savings_accounts ORDER BY currency ASC, name ASC")
    fun observeAll(): Flow<List<SavingsAccountEntity>>

    @Query("SELECT * FROM savings_accounts ORDER BY currency ASC, name ASC")
    suspend fun getAll(): List<SavingsAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: SavingsAccountEntity): Long

    @Update
    suspend fun update(account: SavingsAccountEntity)

    @Query("DELETE FROM savings_accounts WHERE id = :id")
    suspend fun deleteById(id: Long)
}
