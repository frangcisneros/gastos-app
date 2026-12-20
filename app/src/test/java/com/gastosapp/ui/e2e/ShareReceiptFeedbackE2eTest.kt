package com.gastosapp.ui.e2e

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gastosapp.ui.share.ShareReceiptScreen
import com.gastosapp.ui.theme.GastosAppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E for ShareReceiptScreen (ACTION_SEND flow): verifies receipt parsing,
 * in-sheet Feedback submission, and saving to the in-memory Room database.
 */
class ShareReceiptFeedbackE2eTest : RobolectricE2eBase() {

    override fun autoLaunchMainApp(): Boolean = false

    @Test
    fun sharedReceiptSheetShowsParsedDataAllowsFeedbackAndSavesTransaction() {
        var finishedSaved: Boolean? = null
        val receiptText = """
            mercado
            pago
            Comprobante de transferencia
            14/diciembre/2026 a las 10:59.
            $ 14.000
            Motivo: Supermercado
            Origen y destino
            Carlos Alberto Mendoza
            Mercado Pago
            CVU: 0000003100000000000001
            CUIT/CUIL: 20-11111111-1
            Comercio Ejemplo, Luis
            Banco Patagonia
            CBU: 0340334900000000000002
            CUIT/CUIL: 20-22222222-2
            N.° de operación de Mercado Pago
            9988776655
            Código de identificación
            111222333444DEMO86B
        """.trimIndent()

        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }

        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                GastosAppTheme {
                    ShareReceiptScreen(
                        uri = Uri.parse("content://com.example/receipt.png"),
                        mimeType = "image/png",
                        container = container,
                        onFinished = { saved -> finishedSaved = saved },
                        extractText = { _, _ -> receiptText },
                    )
                }
            }
        }
        waitForIdle()

        assertTrue(
            "El sheet compartido debe mostrar Comprobante Mercado Pago",
            hasAny("Comprobante Mercado Pago", 5_000),
        )
        assertTrue("Debe verse el botón Feedback en el comprobante", hasAny("^Feedback$", 3_000))

        tapAny("^Feedback$")
        assertTrue("No se abrió FeedbackDialog desde ShareReceiptScreen", hasAny("Tipo de reporte", 3_000))

        enterTextByLabel("¿Qué pasó", "Reporte desde comprobante compartido")
        tapAny("^Enviar$")

        assertEquals(1, fakeFeedbackTransport.sentPayloads.size)
        assertEquals("Feedback enviado. ¡Gracias! (#1)", latestToastText())
        assertTrue("El comprobante debe seguir visible tras enviar feedback", hasAny("Comprobante Mercado Pago", 3_000))

        scrollAndTap("^Guardar$")

        waitDb(5_000) { dbQueryInt("SELECT COUNT(*) FROM transactions") == 1 }
        assertEquals(true, finishedSaved)
        owner.viewModelStore.clear()
    }
}
