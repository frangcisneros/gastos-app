package com.gastosapp.domain

import com.gastosapp.parser.FlowDirectionHint
import com.gastosapp.parser.ParsedReceipt
import com.gastosapp.parser.PartyInfo
import com.gastosapp.parser.ReceiptSource
import org.junit.Assert.assertEquals
import org.junit.Test

class FlowClassifierTest {

    private val ownCuit = "20-11111111-1"

    @Test
    fun `classifies outgoing Mercado Pago to third party as EXPENSE`() {
        val receipt = ParsedReceipt(
            source = ReceiptSource.MERCADO_PAGO,
            amountCents = 100_000L,
            directionHint = FlowDirectionHint.OUTGOING,
            origin = PartyInfo(cuitNormalized = "20111111111"),
            destination = PartyInfo(cuitNormalized = "20222222222"),
        )
        assertEquals(TransactionType.EXPENSE, FlowClassifier.classify(receipt, ownCuit))
    }

    @Test
    fun `classifies incoming Mercado Pago from third party to own CUIT as INCOME`() {
        val receipt = ParsedReceipt(
            source = ReceiptSource.MERCADO_PAGO,
            amountCents = 500_000L,
            directionHint = FlowDirectionHint.OUTGOING,
            origin = PartyInfo(cuitNormalized = "30999999999"),
            destination = PartyInfo(cuitNormalized = "20111111111"),
        )
        assertEquals(TransactionType.INCOME, FlowClassifier.classify(receipt, ownCuit))
    }

    @Test
    fun `classifies transfer between own accounts as INTERNAL_TRANSFER`() {
        val mpSelf = ParsedReceipt(
            source = ReceiptSource.MERCADO_PAGO,
            amountCents = 300_000L,
            directionHint = FlowDirectionHint.OUTGOING,
            origin = PartyInfo(cuitNormalized = "20111111111"),
            destination = PartyInfo(cuitNormalized = "20111111111"),
        )
        assertEquals(TransactionType.INTERNAL_TRANSFER, FlowClassifier.classify(mpSelf, ownCuit))

        val brubankSelf = ParsedReceipt(
            source = ReceiptSource.BRUBANK,
            amountCents = 300_000L,
            directionHint = FlowDirectionHint.OUTGOING,
            origin = null,
            destination = PartyInfo(cuitNormalized = "20111111111"),
        )
        assertEquals(TransactionType.INTERNAL_TRANSFER, FlowClassifier.classify(brubankSelf, ownCuit))
    }

    @Test
    fun `falls back cleanly when own CUIT is blank`() {
        val brubankIncoming = ParsedReceipt(
            source = ReceiptSource.BRUBANK,
            amountCents = 200_000L,
            directionHint = FlowDirectionHint.INCOMING,
            origin = PartyInfo(cuitNormalized = "30888888888"),
        )
        assertEquals(TransactionType.INCOME, FlowClassifier.classify(brubankIncoming, ""))
    }
}
