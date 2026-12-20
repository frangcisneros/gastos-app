package com.gastosapp.ui.e2e

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Smoke E2E: boots the full app in-JVM and verifies all 4 main tabs render legibly.
 */
class SmokeTest : RobolectricE2eBase() {

    @Test
    fun appBootsToHomeAndNavigatesAllTabsLegibly() {
        assertTrue("Inicio no mostró Balance del mes", hasAny("Balance del mes", 5_000))
        assertTrue("Falta botón Feedback en Inicio", hasAny("^Feedback$"))
        assertTextsLegible("home", allowEllipsis = true)

        navigateToTab("Análisis")
        assertTrue("Análisis no mostró resumen", hasAny("Resumen mensual", 3_000))
        assertTrue("Falta botón Feedback en Análisis", hasAny("^Feedback$"))
        assertTextsLegible("analytics", allowEllipsis = true)

        navigateToTab("Ahorros")
        assertTrue("Ahorros no mostró totales", hasAny("Totales por moneda", 3_000))
        assertTrue("Falta botón Feedback en Ahorros", hasAny("^Feedback$"))
        assertTextsLegible("savings", allowEllipsis = true)

        navigateToTab("Ajustes")
        assertTrue("Ajustes no mostró sección CUIT", hasAny("Tu identidad", 3_000))
        assertTrue("Falta botón Feedback en Ajustes", hasAny("^Feedback$"))
        assertTextsLegible("settings", allowEllipsis = true)
    }
}
