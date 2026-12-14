package com.gastosapp.parser

enum class ReceiptSource {
    MERCADO_PAGO,
    BRUBANK,
    UNKNOWN,
}

enum class CurrencyCode(val symbol: String) {
    ARS("$"),
    USD("US$"),
}

enum class FlowDirectionHint {
    OUTGOING,
    INCOMING,
    UNKNOWN,
}

data class PartyInfo(
    val name: String? = null,
    val bank: String? = null,
    val accountNumber: String? = null,
    val cuitNormalized: String? = null,
)

data class ParsedReceipt(
    val source: ReceiptSource,
    val amountCents: Long?,
    val currency: CurrencyCode = CurrencyCode.ARS,
    val timestampEpochMillis: Long? = null,
    val directionHint: FlowDirectionHint = FlowDirectionHint.UNKNOWN,
    val origin: PartyInfo? = null,
    val destination: PartyInfo? = null,
    val motif: String? = null,
    val operationNumber: String? = null,
    val identificationCode: String? = null,
    val externalId: String? = null,
    val rawText: String = "",
)
