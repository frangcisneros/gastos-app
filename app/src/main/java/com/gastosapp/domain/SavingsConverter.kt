package com.gastosapp.domain

import com.gastosapp.parser.CurrencyCode
import kotlin.math.roundToLong

enum class SavingsDisplayMode {
    SEPARATE,
    ALL_ARS,
    ALL_USD,
}

data class SavingsItem(
    val currency: CurrencyCode,
    val balanceCents: Long,
)

data class SavingsTotals(
    val totalArsCents: Long,
    val totalUsdCents: Long,
    val consolidatedArsCents: Long,
    val consolidatedUsdCents: Long,
)

object SavingsConverter {

    fun calculateTotals(
        items: List<SavingsItem>,
        usdExchangeRateCents: Long,
    ): SavingsTotals {
        val rawArs = items.filter { it.currency == CurrencyCode.ARS }.sumOf { it.balanceCents }
        val rawUsd = items.filter { it.currency == CurrencyCode.USD }.sumOf { it.balanceCents }
        val rate = usdExchangeRateCents.coerceAtLeast(100L)

        val usdInArs = ((rawUsd.toDouble() * rate) / 100.0).roundToLong()
        val arsInUsd = ((rawArs.toDouble() * 100.0) / rate).roundToLong()

        return SavingsTotals(
            totalArsCents = rawArs,
            totalUsdCents = rawUsd,
            consolidatedArsCents = rawArs + usdInArs,
            consolidatedUsdCents = rawUsd + arsInUsd,
        )
    }
}
