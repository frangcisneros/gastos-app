package com.gastosapp.parser

import java.text.Normalizer
import java.util.Locale

object MercadoPagoParser {

    private val promoStopRegex = Regex(
        pattern = """(?i)^\s*(mago,\s*tu\s+asistente|hac[eé]\s+pagos\s+y\s+transferencias|transfer[ií]\s+\$)"""
    )
    private val codeLabelRegex = Regex(
        pattern = """(?i)^\s*c[oó]digo\s+de\s+identificaci[oó]n\s*:?\s*(.*)$"""
    )
    private val opLabelRegex = Regex(
        pattern = """(?i)^\s*n\.?\s*[°ºo]?\s*de\s+operaci[oó]n(?:\s+de\s+mercado\s+pago)?\s*:?\s*(.*)$"""
    )
    private val motifRegex = Regex(
        pattern = """(?i)^\s*motivo\s*:\s*(.+)$"""
    )
    private val accountRegex = Regex(
        pattern = """(?i)^\s*(?:cvu|cbu)\s*:\s*([0-9\s-]+)"""
    )
    private val cuitRegex = Regex(
        pattern = """(?i)^\s*cuit(?:\s*/\s*cuil)?\s*:\s*([0-9\s-]+)"""
    )

    fun canParse(rawText: String): Boolean {
        val norm = normalizeForDetection(rawText)
        return (norm.contains("mercado pago") && (norm.contains("comprobante de transferencia") || norm.contains("cvu:") || norm.contains("codigo de identificacion"))) ||
            norm.contains("n.° de operacion de mercado pago") ||
            norm.contains("operacion de mercado pago")
    }

    fun parse(rawText: String): ParsedReceipt {
        val truncatedLines = truncateBeforePromoBanner(rawText)
        val truncatedText = truncatedLines.joinToString("\n")

        val money = MoneyParser.parse(truncatedText)
        val timestamp = SpanishDateParser.parseMercadoPago(truncatedText)
        val motif = extractMotif(truncatedLines)
        val opNumber = extractLabeledAlnumValue(truncatedLines, opLabelRegex)
        val idCode = extractLabeledAlnumValue(truncatedLines, codeLabelRegex)
        val (origin, destination) = extractParties(truncatedLines)

        val externalId = when {
            !idCode.isNullOrBlank() -> "MP:$idCode"
            !opNumber.isNullOrBlank() -> "MP_OP:$opNumber"
            else -> null
        }

        return ParsedReceipt(
            source = ReceiptSource.MERCADO_PAGO,
            amountCents = money?.amountCents,
            currency = money?.currency ?: CurrencyCode.ARS,
            timestampEpochMillis = timestamp,
            directionHint = FlowDirectionHint.OUTGOING,
            origin = origin,
            destination = destination,
            motif = motif,
            operationNumber = opNumber,
            identificationCode = idCode,
            externalId = externalId,
            rawText = truncatedText,
        )
    }

    /**
     * Critical guard: cuts off right after the "Código de identificación" value
     * (or before the "Mago, tu asistente" promotional banner) so promo amounts
     * like "$ 3.00" are never parsed.
     */
    internal fun truncateBeforePromoBanner(rawText: String): List<String> {
        val lines = rawText.lines().map { it.trim() }
        val result = mutableListOf<String>()
        var waitingForCodeValue = false

        for (line in lines) {
            if (line.isEmpty()) continue
            if (promoStopRegex.containsMatchIn(line)) break

            result.add(line)

            if (waitingForCodeValue) {
                break
            }

            val codeMatch = codeLabelRegex.find(line)
            if (codeMatch != null) {
                val inlineValue = codeMatch.groupValues[1].trim()
                if (inlineValue.isNotEmpty()) {
                    break
                } else {
                    waitingForCodeValue = true
                }
            }
        }
        return result
    }

    private fun extractMotif(lines: List<String>): String? {
        for (line in lines) {
            val match = motifRegex.find(line) ?: continue
            val value = match.groupValues[1].trim()
            val normalized = value.lowercase(Locale.ROOT)
            if (normalized.isEmpty() || normalized == "varios" || normalized == "-") {
                return null
            }
            return value
        }
        return null
    }

    private fun extractLabeledAlnumValue(lines: List<String>, labelRegex: Regex): String? {
        for (i in lines.indices) {
            val match = labelRegex.find(lines[i]) ?: continue
            val inlineVal = match.groupValues[1].trim()
            if (inlineVal.isNotEmpty()) {
                return inlineVal.replace(" ", "")
            }
            val next = lines.getOrNull(i + 1)?.trim()
            if (!next.isNullOrEmpty() && !promoStopRegex.containsMatchIn(next)) {
                return next.replace(" ", "")
            }
        }
        return null
    }

    private fun extractParties(lines: List<String>): Pair<PartyInfo?, PartyInfo?> {
        val startIdx = lines.indexOfFirst { it.equals("Origen y destino", ignoreCase = true) }
        val sectionStart = if (startIdx >= 0) startIdx + 1 else 0
        val sectionEnd = lines.indexOfFirst { line ->
            opLabelRegex.containsMatchIn(line) || codeLabelRegex.containsMatchIn(line)
        }.let { if (it < 0) lines.size else it }

        if (sectionStart >= sectionEnd) return null to null

        val sectionLines = lines.subList(sectionStart, sectionEnd)
        val parties = mutableListOf<PartyInfo>()
        val headerLines = mutableListOf<String>()
        var accountNumber: String? = null
        var cuit: String? = null

        fun flushParty() {
            if (accountNumber != null || cuit != null || headerLines.isNotEmpty()) {
                val cleanHeaders = headerLines.filter { !isOcrAvatarNoise(it) }
                val name = cleanHeaders.firstOrNull()
                val bank = cleanHeaders.drop(1).firstOrNull()
                if (name != null || accountNumber != null || cuit != null) {
                    parties.add(
                        PartyInfo(
                            name = name,
                            bank = bank,
                            accountNumber = accountNumber,
                            cuitNormalized = cuit,
                        )
                    )
                }
            }
            headerLines.clear()
            accountNumber = null
            cuit = null
        }

        for (line in sectionLines) {
            val accMatch = accountRegex.find(line)
            if (accMatch != null) {
                if (accountNumber != null) {
                    // Previous party missed CUIT line; move trailing header lines to new party
                    val carried = if (headerLines.size >= 2) headerLines.takeLast(2) else emptyList()
                    repeat(carried.size) { headerLines.removeAt(headerLines.lastIndex) }
                    flushParty()
                    headerLines.addAll(carried)
                }
                accountNumber = accMatch.groupValues[1].filter { it.isDigit() }.takeIf { it.isNotEmpty() }
                continue
            }

            val cuitMatch = cuitRegex.find(line)
            if (cuitMatch != null) {
                cuit = CuitNormalizer.normalize(cuitMatch.groupValues[1])
                flushParty()
                continue
            }

            // Skip money/date/motif lines if section header wasn't found
            if (startIdx < 0 && (line.startsWith("$") || motifRegex.containsMatchIn(line))) {
                continue
            }
            headerLines.add(line)
        }
        if (accountNumber != null || cuit != null) {
            flushParty()
        }

        val origin = parties.getOrNull(0)
        val destination = parties.getOrNull(1)
        return origin to destination
    }

    private fun isOcrAvatarNoise(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length <= 2 && trimmed.all { it.isLetter() || !it.isLetterOrDigit() }) {
            return true
        }
        return false
    }

    private fun normalizeForDetection(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed.replace(Regex("""\p{Mn}+"""), "").lowercase(Locale.ROOT)
    }
}
