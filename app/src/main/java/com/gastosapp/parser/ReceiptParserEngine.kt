package com.gastosapp.parser

object ReceiptParserEngine {

    fun parse(rawText: String): ParsedReceipt {
        if (rawText.isBlank()) {
            return ParsedReceipt(
                source = ReceiptSource.UNKNOWN,
                amountCents = null,
                rawText = rawText,
            )
        }

        // Check Brubank first when "Brubank" / "Número de transacción" appears clearly,
        // because an MP receipt might mention Brubank as the destination bank.
        if (MercadoPagoParser.canParse(rawText)) {
            return MercadoPagoParser.parse(rawText)
        }
        if (BrubankParser.canParse(rawText)) {
            return BrubankParser.parse(rawText)
        }

        val fallbackMoney = MoneyParser.parse(rawText)
        return ParsedReceipt(
            source = ReceiptSource.UNKNOWN,
            amountCents = fallbackMoney?.amountCents,
            currency = fallbackMoney?.currency ?: CurrencyCode.ARS,
            rawText = rawText,
        )
    }
}
