package com.gastosapp.data

import android.content.Context
import com.gastosapp.data.backup.BackupManager
import com.gastosapp.data.local.AppDatabase
import com.gastosapp.data.ocr.ReceiptTextExtractor
import com.gastosapp.data.preferences.UserPreferencesRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val preferences: UserPreferencesRepository by lazy { UserPreferencesRepository(appContext) }
    val repository: GastosRepository by lazy { GastosRepository(database) }
    val receiptTextExtractor: ReceiptTextExtractor by lazy { ReceiptTextExtractor(appContext) }
    val backupManager: BackupManager by lazy {
        BackupManager(appContext, database, preferences)
    }
}
