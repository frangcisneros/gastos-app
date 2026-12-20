package com.gastosapp.data

import android.content.Context
import android.os.Build
import com.gastosapp.BuildConfig
import com.gastosapp.data.backup.BackupManager
import com.gastosapp.data.feedback.DataStorePendingFeedbackStore
import com.gastosapp.data.feedback.DeviceInfo
import com.gastosapp.data.feedback.FeedbackRepository
import com.gastosapp.data.feedback.HttpFeedbackTransport
import com.gastosapp.data.local.AppDatabase
import com.gastosapp.data.ocr.ReceiptTextExtractor
import com.gastosapp.data.preferences.UserPreferencesRepository
import java.util.Locale

class AppContainer(
    context: Context,
    databaseOverride: AppDatabase? = null,
    preferencesOverride: UserPreferencesRepository? = null,
    feedbackRepositoryOverride: FeedbackRepository? = null,
) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { databaseOverride ?: AppDatabase.build(appContext) }
    val preferences: UserPreferencesRepository by lazy { preferencesOverride ?: UserPreferencesRepository(appContext) }
    val repository: GastosRepository by lazy { GastosRepository(database) }
    val receiptTextExtractor: ReceiptTextExtractor by lazy { ReceiptTextExtractor(appContext) }
    val backupManager: BackupManager by lazy {
        BackupManager(appContext, database, preferences)
    }
    val feedbackRepository: FeedbackRepository by lazy {
        feedbackRepositoryOverride ?: FeedbackRepository(
            endpoint = BuildConfig.FEEDBACK_ENDPOINT,
            transport = HttpFeedbackTransport(
                endpoint = BuildConfig.FEEDBACK_ENDPOINT,
                token = BuildConfig.FEEDBACK_TOKEN,
                allowCleartextLocal = BuildConfig.DEBUG,
            ),
            store = DataStorePendingFeedbackStore(appContext),
            deviceInfoProvider = {
                DeviceInfo(
                    appVersion = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    deviceModel = Build.MODEL.orEmpty(),
                    androidVersion = Build.VERSION.RELEASE.orEmpty(),
                    locale = Locale.getDefault().toString(),
                )
            },
        )
    }
}
