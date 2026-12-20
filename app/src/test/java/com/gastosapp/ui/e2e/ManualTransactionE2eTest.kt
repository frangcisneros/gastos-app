package com.gastosapp.ui.e2e

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E for manual transaction creation, Home list, Analytics breakdown, and Room persistence across relaunch.
 */
class ManualTransactionE2eTest : RobolectricE2eBase() {

    @Test
    fun createTransactionAppearsInHomeAndAnalyticsAndPersistsAcrossRelaunch() {
        tapAny("Cargar movimiento")
        assertTrue("No abrió Nuevo movimiento", hasAny("^Nuevo movimiento$", 3_000))

        enterTextByLabel("^Monto$", "15000")
        enterTextByLabel("Concepto", "Supermercado dia")
        scrollAndTap("^Guardar$")

        waitDb(5_000) { dbQueryInt("SELECT COUNT(*) FROM transactions") == 1 }
        assertTrue("El movimiento debe aparecer en Inicio", hasAny("Supermercado dia", 4_000))
        assertTrue("El monto debe mostrarse en Inicio", hasAny("15\\.000", 3_000))

        navigateToTab("Análisis")
        assertTrue("Análisis debe reflejar el concepto", hasAny("Supermercado", 4_000))

        relaunchApp()
        assertEquals(1, dbQueryInt("SELECT COUNT(*) FROM transactions"))
        assertTrue("Tras reiniciar, el movimiento sigue en Inicio", hasAny("Supermercado dia", 5_000))
    }
}
