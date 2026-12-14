package com.gastosapp.parser

/**
 * Normalizes Argentine CUIT/CUIL identifiers to 11 plain digits so counterparties
 * can be matched consistently across Mercado Pago, Brubank, and other platforms.
 */
object CuitNormalizer {

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 11) digits else null
    }

    fun format(normalized: String?): String {
        val digits = normalize(normalized) ?: return normalized.orEmpty()
        return "${digits.substring(0, 2)}-${digits.substring(2, 10)}-${digits.substring(10)}"
    }
}
