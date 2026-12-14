package com.gastosapp.parser

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class BrubankParserTest {

    @Test
    fun `parses exact Brubank screenshot layout ignoring top status bar clock`() {
        val ocrText = """
            11:44 4G 44
            brubank
            Envío de dinero a
            Laura Perez Demo
            12 de diciembre de 2026 - 23:12
            $ 34.500,00
            Transferencia enviada
            Detalle
            Número de transacción
            2133000001
            Banco
            bru Brubank
            CBU
            1430001700000000000001
            CUIT / CUIL
            27 - 11223344 - 5
            Origen
            Caja de ahorro en Pesos
            Compartir
            Copiar como imagen
            PDF
        """.trimIndent()

        val result = ReceiptParserEngine.parse(ocrText)

        assertEquals(ReceiptSource.BRUBANK, result.source)
        assertEquals(3_450_000L, result.amountCents)
        assertEquals(CurrencyCode.ARS, result.currency)
        assertEquals(FlowDirectionHint.OUTGOING, result.directionHint)

        val expectedMillis = LocalDateTime.of(2026, 12, 12, 23, 12)
            .atZone(SpanishDateParser.ARGENTINA_ZONE)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, result.timestampEpochMillis)

        assertEquals("Laura Perez Demo", result.destination?.name)
        assertEquals("Brubank", result.destination?.bank)
        assertEquals("1430001700000000000001", result.destination?.accountNumber)
        assertEquals("27112233445", result.destination?.cuitNormalized)

        assertEquals("2133000001", result.operationNumber)
        assertEquals("BRU:2133000001", result.externalId)
    }

    @Test
    fun `parses Brubank PDF single-line layout and USD origin`() {
        val pdfText = """
            brubank
            Recibiste dinero de
            Estudio Norte SRL
            3 de enero de 2026 - 09:05
            US$ 250,00
            Transferencia recibida
            Detalle
            Número de transacción 9900112233
            Banco Banco Santander
            CBU 0720000000000000000009
            CUIT / CUIL 30 - 55667788 - 9
            Origen Caja de ahorro en Dólares
        """.trimIndent()

        val result = ReceiptParserEngine.parse(pdfText)

        assertEquals(ReceiptSource.BRUBANK, result.source)
        assertEquals(25_000L, result.amountCents)
        assertEquals(CurrencyCode.USD, result.currency)
        assertEquals(FlowDirectionHint.INCOMING, result.directionHint)
        assertEquals("Estudio Norte SRL", result.origin?.name)
        assertEquals("Banco Santander", result.origin?.bank)
        assertEquals("30556677889", result.origin?.cuitNormalized)
        assertEquals("BRU:9900112233", result.externalId)
    }
}
