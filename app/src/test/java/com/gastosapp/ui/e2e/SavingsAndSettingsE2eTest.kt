package com.gastosapp.ui.e2e

import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * E2E for savings accounts, currency display modes, and live USD exchange rate updates from Settings.
 *
 * Uses @Config without width qualifier (`h891dp-xhdpi`) because in Robolectric 4.14.1 an
 * OutlinedTextField inside AlertDialog loops on Recomposer idle when `w*` is fixed (robolectric#8460).
 */
@Config(qualifiers = "h891dp-xhdpi")
class SavingsAndSettingsE2eTest : RobolectricE2eBase() {

    @Test
    fun addSavingsAccountsSwitchCurrencyModesAndUpdateSettingsRate() {
        navigateToTab("Ahorros")
        tapAny("Agregar ahorro")
        assertTrue("No abrió Nueva cuenta de ahorro", hasAny("Nueva cuenta de ahorro", 3_000))

        enterTextByLabel("Nombre", "Banco USD")
        enterTextByLabel("Plataforma", "Brubank")
        tapAny("USD \\(US\\$\\)")
        enterTextByLabel("Saldo actual", "100")
        tapAny("^Guardar$")

        waitDb(5_000) { dbQueryInt("SELECT COUNT(*) FROM savings_accounts") == 1 }
        assertTrue("La cuenta agregada debe listarse", hasAny("Banco USD", 4_000))

        tapAny("^Todo en ARS$")
        assertTrue("Total consolidado inicial con USD=$1200 debe ser $ 120.000", hasAny("120\\.000", 4_000))

        navigateToTab("Ajustes")
        enterTextByLabel("ARS por 1 USD", "1500")
        scrollAndTap("^Guardar cotización$")
        assertTrue("Debe confirmar actualización de cotización", hasAny("Cotización USD actualizada", 3_000))

        navigateToTab("Ahorros")
        assertTrue("Total consolidado debe actualizarse a $ 150.000", hasAny("150\\.000", 4_000))
    }
}
