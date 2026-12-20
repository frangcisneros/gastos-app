package com.gastosapp.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gastosapp.domain.SavingsDisplayMode
import com.gastosapp.parser.CuitNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gastos_prefs")

data class UserSettings(
    val ownCuit: String = "",
    val usdExchangeRateCents: Long = 120_000L, // $1.200 ARS per 1 USD default
    val savingsDisplayMode: SavingsDisplayMode = SavingsDisplayMode.SEPARATE,
)

class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.dataStore)

    private object Keys {
        val OWN_CUIT = stringPreferencesKey("own_cuit")
        val USD_RATE_CENTS = longPreferencesKey("usd_rate_cents")
        val SAVINGS_DISPLAY_MODE = stringPreferencesKey("savings_display_mode")
    }

    val settings: Flow<UserSettings> = dataStore.data.map { prefs ->
        val mode = prefs[Keys.SAVINGS_DISPLAY_MODE]?.let { raw ->
            runCatching { SavingsDisplayMode.valueOf(raw) }.getOrNull()
        } ?: SavingsDisplayMode.SEPARATE

        UserSettings(
            ownCuit = prefs[Keys.OWN_CUIT].orEmpty(),
            usdExchangeRateCents = prefs[Keys.USD_RATE_CENTS] ?: 120_000L,
            savingsDisplayMode = mode,
        )
    }

    suspend fun setOwnCuit(rawCuit: String) {
        val normalized = CuitNormalizer.normalize(rawCuit) ?: rawCuit.filter { it.isDigit() }
        dataStore.edit { prefs ->
            prefs[Keys.OWN_CUIT] = normalized
        }
    }

    suspend fun setUsdExchangeRateCents(rateCents: Long) {
        val safeRate = rateCents.coerceAtLeast(100L)
        dataStore.edit { prefs ->
            prefs[Keys.USD_RATE_CENTS] = safeRate
        }
    }

    suspend fun setSavingsDisplayMode(mode: SavingsDisplayMode) {
        dataStore.edit { prefs ->
            prefs[Keys.SAVINGS_DISPLAY_MODE] = mode.name
        }
    }
}
