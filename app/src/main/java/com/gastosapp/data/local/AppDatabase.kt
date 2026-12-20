package com.gastosapp.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CategoryEntity::class,
        TransactionEntity::class,
        SavingsAccountEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun savingsDao(): SavingsDao

    companion object {
        private const val DB_NAME = "gastos_app.db"

        fun defaultCategories(): List<CategoryEntity> = listOf(
            CategoryEntity(name = "Supermercado", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 1),
            CategoryEntity(name = "Comida / Delivery", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 2),
            CategoryEntity(name = "Salidas", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 3),
            CategoryEntity(name = "Transporte", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 4),
            CategoryEntity(name = "Nafta", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 5),
            CategoryEntity(name = "Salud", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 6),
            CategoryEntity(name = "Gimnasio", flowKind = "EXPENSE", isDefaultFixed = true, sortOrder = 7),
            CategoryEntity(name = "Servicios", flowKind = "EXPENSE", isDefaultFixed = true, sortOrder = 8),
            CategoryEntity(name = "Alquiler", flowKind = "EXPENSE", isDefaultFixed = true, sortOrder = 9),
            CategoryEntity(name = "Suscripciones", flowKind = "EXPENSE", isDefaultFixed = true, sortOrder = 10),
            CategoryEntity(name = "Compras", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 11),
            CategoryEntity(name = "Transferencias", flowKind = "BOTH", isDefaultFixed = false, sortOrder = 12),
            CategoryEntity(name = "Otros", flowKind = "EXPENSE", isDefaultFixed = false, sortOrder = 13),
            CategoryEntity(name = "Sueldo", flowKind = "INCOME", isDefaultFixed = false, sortOrder = 20),
            CategoryEntity(name = "Freelance", flowKind = "INCOME", isDefaultFixed = false, sortOrder = 21),
            CategoryEntity(name = "Reintegro", flowKind = "INCOME", isDefaultFixed = false, sortOrder = 22),
            CategoryEntity(name = "Rendimientos", flowKind = "INCOME", isDefaultFixed = false, sortOrder = 23),
            CategoryEntity(name = "Otros ingresos", flowKind = "INCOME", isDefaultFixed = false, sortOrder = 24),
        )

        fun build(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addCallback(seedCategoriesCallback())
                // Never use fallbackToDestructiveMigration() so Obtainium updates never wipe user history.
                .build()
        }

        fun buildInMemory(context: Context): AppDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
            )
                .allowMainThreadQueries()
                .addCallback(seedCategoriesCallback())
                .build()
        }

        private fun seedCategoriesCallback(): Callback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                db.beginTransaction()
                try {
                    for (cat in defaultCategories()) {
                        val cv = ContentValues().apply {
                            put("name", cat.name)
                            put("flowKind", cat.flowKind)
                            put("isDefaultFixed", if (cat.isDefaultFixed) 1 else 0)
                            put("sortOrder", cat.sortOrder)
                        }
                        db.insert("categories", SQLiteDatabase.CONFLICT_IGNORE, cv)
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }
}
