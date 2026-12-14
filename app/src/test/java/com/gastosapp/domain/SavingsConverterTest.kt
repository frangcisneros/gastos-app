package com.gastosapp.domain

import com.gastosapp.parser.CurrencyCode
import org.junit.Assert.assertEquals
import org.junit.Test

class SavingsConverterTest {

    @Test
    fun `calculates separate and consolidated ARS and USD totals`() {
        val items = listOf(
            SavingsItem(CurrencyCode.ARS, 240_000_00L), // $240.000
            SavingsItem(CurrencyCode.USD, 500_00L),     // US$500
        )

        val totals = SavingsConverter.calculateTotals(
            items = items,
            usdExchangeRateCents = 120_000L, // $1.200 ARS per USD
        )

        assertEquals(240_000_00L, totals.totalArsCents)
        assertEquals(500_00L, totals.totalUsdCents)
        // $240.000 + (500 * $1.200 = $600.000) = $840.000
        assertEquals(840_000_00L, totals.consolidatedArsCents)
        // US$500 + ($240.000 / 1.200 = US$200) = US$700
        assertEquals(700_00L, totals.consolidatedUsdCents)
    }
}
