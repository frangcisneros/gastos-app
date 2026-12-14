package com.gastosapp.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name", "flowKind"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val flowKind: String, // "EXPENSE" | "INCOME" | "BOTH"
    val isDefaultFixed: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["externalId"], unique = true),
        Index(value = ["timestampEpochMillis"]),
        Index(value = ["counterpartyCuit"]),
        Index(value = ["categoryId"]),
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val amountCents: Long,
    val currency: String, // "ARS" | "USD"
    val type: String, // "EXPENSE" | "INCOME" | "INTERNAL_TRANSFER"
    val timestampEpochMillis: Long,
    val sourcePlatform: String, // "MERCADO_PAGO" | "BRUBANK" | "MANUAL" | "UNKNOWN"
    val categoryId: Long,
    val concept: String? = null,
    val notes: String? = null,
    val isFixed: Boolean = false,
    val counterpartyName: String? = null,
    val counterpartyCuit: String? = null,
    val counterpartyAccount: String? = null,
    val externalId: String? = null,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "savings_accounts")
data class SavingsAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val platform: String,
    val currency: String, // "ARS" | "USD"
    val balanceCents: Long,
    val updatedAtEpochMillis: Long = System.currentTimeMillis(),
    val notes: String? = null,
)
