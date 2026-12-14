package com.gastosapp.parser

import java.text.Normalizer
import java.util.Locale

object BrubankParser {

    private val outgoingHeaderRegex = Regex(
        pattern = """(?i)^\s*(?:env[ií]o\s+de\s+dinero\s+a|transferencia\s+enviada)(?:\s+(.+))?$"""
    )
    private val incomingHeaderRegex = Regex(
        pattern = """(?i)^\s*(?:recibiste\s+dinero\s+de|ingreso\s+de\s+dinero\s+de|transferencia\s+recibida)(?:\s+(.+))?$"""
    )
    private val brubankDateLineRegex = Regex(
        pattern = """^\s*\d{1,2}\s+de\s+[a-záéíóúñ]+\s+de\s+\d{4}\s*[-–—]\s*\d{1,2}:\d{2}\s*$""",
        option = RegexOption.IGNORE_CASE
    )
    private val txNumberLabelRegex = Regex(
        pattern = """(?i)^\s*n[uú]mero\s+de\s+transacci[oó]n\s*:?\s*(.*)$"""
    )
    private val bankLabelRegex = Regex(
        pattern = """(?i)^\s*banco\s*:?\s*(.*)$"""
    )
    private val cbuLabelRegex = Regex(
        pattern = """(?i)^\s*(?:cbu|cvu)\s*:?\s*(.*)$"""
    )
    private val cuitLabelRegex = Regex(
        pattern = """(?i)^\s*cuit\s*(?:/\s*cuil)?\s*:?\s*(.*)$"""
    )
    private val originLabelRegex = Regex(
        pattern = """(?i)^\s*origen\s*:?\s*(.*)$"""
    )
    private val footerStopRegex = Regex(
        pattern = """(?i)^\s*(compartir|copiar\s+como\s+imagen|pdf)\s*$"""
    )

    fun canParse(rawText: String): Boolean {
        val norm = normalizeForDetection(rawText)
        return norm.contains("brubank") ||
            norm.contains("numero de transaccion") ||
            norm.contains("envio de dinero a") ||
            norm.contains("caja de ahorro en pesos") ||
            norm.contains("caja de ahorro en dolares")
    }

    fun parse(rawText: String): ParsedReceipt {
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .takeWhile { !footerStopRegex.matches(it) }

        val joined = lines.joinToString("\n")
        val money = MoneyParser.parse(joined)
        // Critical: only parse the full date-time line ("12 de diciembre de 2026 - 23:12"),
        // never top status-bar clocks like "11:44".
        val timestamp = SpanishDateParser.parseBrubank(joined)

        val (directionHint, counterpartyName) = extractDirectionAndName(lines)
        val txNumber = extractFieldValue(lines, txNumberLabelRegex)?.filter { it.isLetterOrDigit() }
            ?.takeIf { it.isNotEmpty() }
        val bankRaw = extractFieldValue(lines, bankLabelRegex)
        val bank = cleanBrubankBankName(bankRaw)
        val accountNumber = extractFieldValue(lines, cbuLabelRegex)?.filter { it.isDigit() }
            ?.takeIf { it.isNotEmpty() }
        val cuitRaw = extractFieldValue(lines, cuitLabelRegex)
        val cuit = CuitNormalizer.normalize(cuitRaw)
        val originAccountLabel = extractFieldValue(lines, originLabelRegex)

        val currency = resolveCurrency(money?.currency, originAccountLabel)
        val party = if (counterpartyName != null || bank != null || accountNumber != null || cuit != null) {
            PartyInfo(
                name = counterpartyName,
                bank = bank,
                accountNumber = accountNumber,
                cuitNormalized = cuit,
            )
        } else {
            null
        }

        val (origin, destination) = when (directionHint) {
            FlowDirectionHint.INCOMING -> party to null
            FlowDirectionHint.OUTGOING, FlowDirectionHint.UNKNOWN -> null to party
        }

        return ParsedReceipt(
            source = ReceiptSource.BRUBANK,
            amountCents = money?.amountCents,
            currency = currency,
            timestampEpochMillis = timestamp,
            directionHint = directionHint,
            origin = origin,
            destination = destination,
            motif = null,
            operationNumber = txNumber,
            identificationCode = null,
            externalId = txNumber?.let { "BRU:$it" },
            rawText = joined,
        )
    }

    private fun extractDirectionAndName(lines: List<String>): Pair<FlowDirectionHint, String?> {
        var direction = FlowDirectionHint.UNKNOWN
        var name: String? = null

        for (i in lines.indices) {
            val line = lines[i]
            val outMatch = outgoingHeaderRegex.find(line)
            if (outMatch != null) {
                direction = FlowDirectionHint.OUTGOING
                val inlineName = outMatch.groupValues[1].trim()
                if (inlineName.isNotEmpty()) {
                    name = inlineName
                } else if (name == null) {
                    val candidate = lines.getOrNull(i + 1)
                    if (candidate != null && !brubankDateLineRegex.matches(candidate) && !candidate.startsWith("$")) {
                        name = candidate
                    }
                }
                continue
            }

            val inMatch = incomingHeaderRegex.find(line)
            if (inMatch != null) {
                direction = FlowDirectionHint.INCOMING
                val inlineName = inMatch.groupValues[1].trim()
                if (inlineName.isNotEmpty()) {
                    name = inlineName
                } else if (name == null) {
                    val candidate = lines.getOrNull(i + 1)
                    if (candidate != null && !brubankDateLineRegex.matches(candidate) && !candidate.startsWith("$")) {
                        name = candidate
                    }
                }
            }
        }
        return direction to name
    }

    private fun extractFieldValue(lines: List<String>, labelRegex: Regex): String? {
        for (i in lines.indices) {
            val match = labelRegex.find(lines[i]) ?: continue
            val inlineVal = match.groupValues[1].trim()
            if (inlineVal.isNotEmpty()) {
                return inlineVal
            }
            val next = lines.getOrNull(i + 1)?.trim()
            if (!next.isNullOrEmpty() && !isKnownLabel(next)) {
                return next
            }
        }
        return null
    }

    private fun isKnownLabel(line: String): Boolean {
        return txNumberLabelRegex.containsMatchIn(line) ||
            bankLabelRegex.containsMatchIn(line) ||
            cbuLabelRegex.containsMatchIn(line) ||
            cuitLabelRegex.containsMatchIn(line) ||
            originLabelRegex.containsMatchIn(line) ||
            line.equals("Detalle", ignoreCase = true)
    }

    private fun cleanBrubankBankName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(Regex("""(?i)^bru\s+"""), "")
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun resolveCurrency(parsedCurrency: CurrencyCode?, originLabel: String?): CurrencyCode {
        val normOrigin = originLabel?.let { normalizeForDetection(it) }.orEmpty()
        return when {
            normOrigin.contains("dolar") || normOrigin.contains("usd") -> CurrencyCode.USD
            normOrigin.contains("peso") -> CurrencyCode.ARS
            parsedCurrency != null -> parsedCurrency
            else -> CurrencyCode.ARS
        }
    }

    private fun normalizeForDetection(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed.replace(Regex("""\p{Mn}+"""), "").lowercase(Locale.ROOT)
    }
}
