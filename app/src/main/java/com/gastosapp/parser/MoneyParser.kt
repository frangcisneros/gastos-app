package com.gastosapp.parser

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedMoney(
    val amountCents: Long,
    val currency: CurrencyCode,
)

/**
 * Parses and formats Argentine currency strings using centavos [Long] to avoid floating-point drift.
 */
object MoneyParser {

    private val moneyRegex = Regex(
        pattern = "(?i)(US\\$|U\\\$S|USD|\\$)\\s*([0-9][0-9.\\s]*(?:,[0-9]{1,2})?)"
    )

    fun parse(text: String): ParsedMoney? {
        val match = moneyRegex.find(text) ?: return null
        val prefix = match.groupValues[1].uppercase(Locale.ROOT)
        val rawNumber = match.groupValues[2].replace(" ", "")
        val cents = parseArgentineNumberToCents(rawNumber) ?: return null
        val currency = if (prefix.contains("US")) CurrencyCode.USD else CurrencyCode.ARS
        return ParsedMoney(amountCents = cents, currency = currency)
    }

    /**
     * Parses either Argentine formatted numbers ("14.000", "34.500,00") or simple decimal inputs
     * typed by the user ("14000", "14000.50", "14000,50").
     */
    fun parseUserInputToCents(raw: String): Long? {
        val cleaned = raw.trim()
            .replace("US$", "", ignoreCase = true)
            .replace("USD", "", ignoreCase = true)
            .replace("$", "")
            .replace(" ", "")
        if (cleaned.isEmpty()) return null

        // If both '.' and ',' exist, assume Argentine format ('.' thousands, ',' decimal).
        if (cleaned.contains(',') && cleaned.contains('.')) {
            return parseArgentineNumberToCents(cleaned)
        }
        // Only comma: decimal separator (e.g. "1250,50" -> 125050).
        if (cleaned.contains(',')) {
            return parseArgentineNumberToCents(cleaned)
        }
        // Only dots: if every dot group after the first has exactly 3 digits, treat as thousands separator.
        if (cleaned.contains('.')) {
            val parts = cleaned.split('.')
            val looksLikeThousands = parts.size >= 2 && parts.drop(1).all { it.length == 3 }
            if (looksLikeThousands) {
                return parseArgentineNumberToCents(cleaned)
            }
            val parsedDouble = cleaned.toDoubleOrNull() ?: return null
            return (parsedDouble * 100.0).roundToLong()
        }
        val integer = cleaned.toLongOrNull() ?: return null
        return integer * 100L
    }

    fun parseArgentineNumberToCents(rawNumber: String): Long? {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return null

        val commaIdx = trimmed.lastIndexOf(',')
        return if (commaIdx >= 0) {
            val intPart = trimmed.substring(0, commaIdx).replace(".", "")
            val decPartRaw = trimmed.substring(commaIdx + 1).filter { it.isDigit() }
            if (intPart.isEmpty() || !intPart.all { it.isDigit() }) return null
            val whole = intPart.toLongOrNull() ?: return null
            val cents = when (decPartRaw.length) {
                0 -> 0L
                1 -> decPartRaw.toLong() * 10L
                else -> decPartRaw.take(2).toLong()
            }
            whole * 100L + cents
        } else {
            val intPart = trimmed.replace(".", "")
            if (intPart.isEmpty() || !intPart.all { it.isDigit() }) return null
            val whole = intPart.toLongOrNull() ?: return null
            whole * 100L
        }
    }

    fun format(amountCents: Long, currency: CurrencyCode, includeZeroCents: Boolean = false): String {
        val sign = if (amountCents < 0) "-" else ""
        val absCents = abs(amountCents)
        val whole = absCents / 100L
        val cents = absCents % 100L
        val arLocale = Locale.forLanguageTag("es-AR")
        val numberFormat = NumberFormat.getIntegerInstance(arLocale)
        val formattedWhole = numberFormat.format(whole)
        val prefix = if (currency == CurrencyCode.USD) "US$ " else "$ "
        return if (cents == 0L && !includeZeroCents) {
            "$sign$prefix$formattedWhole"
        } else {
            "$sign$prefix$formattedWhole,${cents.toString().padStart(2, '0')}"
        }
    }

    fun formatEditableInput(amountCents: Long): String {
        if (amountCents <= 0L) return ""
        val whole = amountCents / 100L
        val cents = amountCents % 100L
        return if (cents == 0L) {
            whole.toString()
        } else {
            "$whole,${cents.toString().padStart(2, '0')}"
        }
    }
}
