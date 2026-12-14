package com.gastosapp.parser

import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Parses Spanish date-time strings from Mercado Pago and Brubank receipts into epoch millis
 * in America/Argentina/Buenos_Aires.
 */
object SpanishDateParser {

    val ARGENTINA_ZONE: ZoneId = ZoneId.of("America/Argentina/Buenos_Aires")

    private val months = mapOf(
        "enero" to 1,
        "ene" to 1,
        "febrero" to 2,
        "feb" to 2,
        "marzo" to 3,
        "mar" to 3,
        "abril" to 4,
        "abr" to 4,
        "mayo" to 5,
        "may" to 5,
        "junio" to 6,
        "jun" to 6,
        "julio" to 7,
        "jul" to 7,
        "agosto" to 8,
        "ago" to 8,
        "septiembre" to 9,
        "setiembre" to 9,
        "sep" to 9,
        "octubre" to 10,
        "oct" to 10,
        "noviembre" to 11,
        "nov" to 11,
        "diciembre" to 12,
        "dic" to 12,
    )

    // Mercado Pago: "14/diciembre/2026 a las 10:59."
    private val mpDateRegex = Regex(
        pattern = """(\d{1,2})\s*/\s*([a-záéíóúñ]+)\s*/\s*(\d{4})\s+a\s+las\s+(\d{1,2}):(\d{2})\.?""",
        option = RegexOption.IGNORE_CASE
    )

    // Brubank: "12 de diciembre de 2026 - 23:12" (or en-dash)
    private val brubankDateRegex = Regex(
        pattern = """(\d{1,2})\s+de\s+([a-záéíóúñ]+)\s+de\s+(\d{4})\s*[-–—]\s*(\d{1,2}):(\d{2})""",
        option = RegexOption.IGNORE_CASE
    )

    fun parseMercadoPago(text: String, zoneId: ZoneId = ARGENTINA_ZONE): Long? {
        val match = mpDateRegex.find(text) ?: return null
        return buildEpochMillis(match, zoneId)
    }

    fun parseBrubank(text: String, zoneId: ZoneId = ARGENTINA_ZONE): Long? {
        val match = brubankDateRegex.find(text) ?: return null
        return buildEpochMillis(match, zoneId)
    }

    private fun buildEpochMillis(match: MatchResult, zoneId: ZoneId): Long? {
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val monthName = stripAccents(match.groupValues[2].lowercase(Locale.ROOT))
        val month = months[monthName] ?: return null
        val year = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null

        return runCatching {
            LocalDateTime.of(year, month, day, hour, minute)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    private fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("""\p{Mn}+"""), "")
    }
}
