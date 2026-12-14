package com.gastosapp.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class MercadoPagoParserTest {

    @Test
    fun `parses exact Mercado Pago layout and truncates promo banner amount`() {
        val ocrText = """
            mercado
            pago
            Comprobante de transferencia
            14/diciembre/2026 a las 10:59.
            $ 14.000
            Motivo: Varios
            Origen y destino
            Carlos Alberto Mendoza
            Mercado Pago
            CVU: 0000003100000000000001
            CUIT/CUIL: 20-11111111-1
            BP
            Comercio Ejemplo, Luis
            Banco Patagonia
            CBU: 0340334900000000000002
            CUIT/CUIL: 20-22222222-2
            N.° de operación de Mercado Pago
            9988776655
            Código de identificación
            111222333444DEMO86B
            Mago, tu asistente
            Hacé pagos y transferencias por mensaje o audio
            Transferí $ 3.00 para Alejandra
            Enviado!
        """.trimIndent()

        val result = ReceiptParserEngine.parse(ocrText)

        assertEquals(ReceiptSource.MERCADO_PAGO, result.source)
        assertEquals(1_400_000L, result.amountCents)
        assertEquals(CurrencyCode.ARS, result.currency)
        assertNull(result.motif) // "Varios" must be ignored

        val expectedMillis = LocalDateTime.of(2026, 12, 14, 10, 59)
            .atZone(SpanishDateParser.ARGENTINA_ZONE)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMillis, result.timestampEpochMillis)

        assertEquals("Carlos Alberto Mendoza", result.origin?.name)
        assertEquals("Mercado Pago", result.origin?.bank)
        assertEquals("0000003100000000000001", result.origin?.accountNumber)
        assertEquals("20111111111", result.origin?.cuitNormalized)

        assertEquals("Comercio Ejemplo, Luis", result.destination?.name)
        assertEquals("Banco Patagonia", result.destination?.bank)
        assertEquals("0340334900000000000002", result.destination?.accountNumber)
        assertEquals("20222222222", result.destination?.cuitNormalized)

        assertEquals("9988776655", result.operationNumber)
        assertEquals("111222333444DEMO86B", result.identificationCode)
        assertEquals("MP:111222333444DEMO86B", result.externalId)
    }

    @Test
    fun `keeps specific motif and handles cents in Mercado Pago`() {
        val text = """
            Mercado Pago
            Comprobante de transferencia
            05/noviembre/2026 a las 18:05
            $ 25.430,50
            Motivo: Alquiler
            Origen y destino
            Ana Gomez
            Mercado Pago
            CVU: 0000003100000000000003
            CUIT/CUIL: 27-33333333-3
            Inmobiliaria Sur
            Banco Galicia
            CBU: 0070000000000000000004
            CUIT/CUIL: 30-44444444-4
            N° de operación de Mercado Pago
            5544332211
            Código de identificación
            XYZ987654321
        """.trimIndent()

        val result = ReceiptParserEngine.parse(text)

        assertEquals(ReceiptSource.MERCADO_PAGO, result.source)
        assertEquals(2_543_050L, result.amountCents)
        assertEquals("Alquiler", result.motif)
        assertEquals("MP:XYZ987654321", result.externalId)
    }

    @Test
    fun `truncates before promo banner even if identification code line is missing`() {
        val text = """
            Mercado Pago
            Comprobante de transferencia
            14/diciembre/2026 a las 10:59.
            Mago, tu asistente
            Transferí $ 3.00 para Demo
        """.trimIndent()

        val result = MercadoPagoParser.parse(text)
        assertNull(result.amountCents)
    }
}
