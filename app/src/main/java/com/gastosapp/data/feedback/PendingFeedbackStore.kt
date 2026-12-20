package com.gastosapp.data.feedback

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.feedbackQueueDataStore: DataStore<Preferences> by preferencesDataStore(name = "feedback_queue")

interface PendingFeedbackStore {
    val pendingItems: Flow<List<PendingFeedback>>
    suspend fun getAll(): List<PendingFeedback>
    suspend fun enqueue(item: PendingFeedback)
    suspend fun remove(id: String)
    suspend fun updateError(id: String, error: String?)
}

/**
 * Separate DataStore-backed queue for unsent feedback so offline reports persist across app restarts
 * without modifying the Room database schema.
 */
class DataStorePendingFeedbackStore(
    private val context: Context,
) : PendingFeedbackStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val PENDING_ITEMS_JSON = stringPreferencesKey("pending_items_json")
    }

    override val pendingItems: Flow<List<PendingFeedback>> =
        context.feedbackQueueDataStore.data.map { prefs ->
            decodeList(prefs[Keys.PENDING_ITEMS_JSON])
        }

    override suspend fun getAll(): List<PendingFeedback> {
        return pendingItems.first()
    }

    override suspend fun enqueue(item: PendingFeedback) {
        context.feedbackQueueDataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.PENDING_ITEMS_JSON])
                .filterNot { it.id == item.id }
            val updated = (current + item).takeLast(MAX_QUEUE_SIZE)
            prefs[Keys.PENDING_ITEMS_JSON] = json.encodeToString(updated)
        }
    }

    override suspend fun remove(id: String) {
        context.feedbackQueueDataStore.edit { prefs ->
            val updated = decodeList(prefs[Keys.PENDING_ITEMS_JSON])
                .filterNot { it.id == id }
            prefs[Keys.PENDING_ITEMS_JSON] = json.encodeToString(updated)
        }
    }

    override suspend fun updateError(id: String, error: String?) {
        context.feedbackQueueDataStore.edit { prefs ->
            val updated = decodeList(prefs[Keys.PENDING_ITEMS_JSON]).map { item ->
                if (item.id == id) item.copy(lastError = error) else item
            }
            prefs[Keys.PENDING_ITEMS_JSON] = json.encodeToString(updated)
        }
    }

    private fun decodeList(raw: String?): List<PendingFeedback> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<PendingFeedback>>(raw) }
            .getOrDefault(emptyList())
    }

    private companion object {
        const val MAX_QUEUE_SIZE = 50
    }
}
