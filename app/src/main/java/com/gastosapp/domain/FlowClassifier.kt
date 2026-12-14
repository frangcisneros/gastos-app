package com.gastosapp.domain

import com.gastosapp.parser.CuitNormalizer
import com.gastosapp.parser.FlowDirectionHint
import com.gastosapp.parser.ParsedReceipt

/**
 * Classifies a parsed receipt as EXPENSE, INCOME, or INTERNAL_TRANSFER
 * by comparing the user's own normalized CUIT against origin and destination CUITs.
 */
object FlowClassifier {

    fun classify(receipt: ParsedReceipt, ownCuitRaw: String?): TransactionType {
        val ownCuit = CuitNormalizer.normalize(ownCuitRaw)
        val originCuit = CuitNormalizer.normalize(receipt.origin?.cuitNormalized)
        val destCuit = CuitNormalizer.normalize(receipt.destination?.cuitNormalized)

        if (ownCuit != null) {
            if (originCuit != null && destCuit != null) {
                return when {
                    originCuit == ownCuit && destCuit == ownCuit -> TransactionType.INTERNAL_TRANSFER
                    originCuit == ownCuit && destCuit != ownCuit -> TransactionType.EXPENSE
                    originCuit != ownCuit && destCuit == ownCuit -> TransactionType.INCOME
                    else -> fallbackFromDirection(receipt.directionHint)
                }
            }

            if (destCuit != null && originCuit == null) {
                return when {
                    destCuit == ownCuit -> TransactionType.INTERNAL_TRANSFER
                    else -> fallbackFromDirection(receipt.directionHint)
                }
            }

            if (originCuit != null && destCuit == null) {
                return when {
                    originCuit == ownCuit -> TransactionType.INTERNAL_TRANSFER
                    else -> fallbackFromDirection(receipt.directionHint)
                }
            }
        }

        return fallbackFromDirection(receipt.directionHint)
    }

    private fun fallbackFromDirection(hint: FlowDirectionHint): TransactionType {
        return when (hint) {
            FlowDirectionHint.OUTGOING -> TransactionType.EXPENSE
            FlowDirectionHint.INCOMING -> TransactionType.INCOME
            FlowDirectionHint.UNKNOWN -> TransactionType.EXPENSE
        }
    }
}
