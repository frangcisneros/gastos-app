package com.gastosapp.ui.e2e

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * E2E verifying that the Feedback button is present and functional across all tabs,
 * inside modal sheets, and across online/offline-queue/retry flows.
 */
class FeedbackEverywhereE2eTest : RobolectricE2eBase() {

    @Test
    fun feedbackButtonVisibleAndUsableAcrossAllTabsAndEditorSheet() {
        assertTrue("Falta Feedback en Inicio", hasAny("^Feedback$", 3_000))

        navigateToTab("Análisis")
        assertTrue("Falta Feedback en Análisis", hasAny("^Feedback$", 3_000))

        navigateToTab("Ahorros")
        assertTrue("Falta Feedback en Ahorros", hasAny("^Feedback$", 3_000))

        navigateToTab("Ajustes")
        assertTrue("Falta Feedback en Ajustes", hasAny("^Feedback$", 3_000))

        navigateToTab("Inicio")
        tapAny("Cargar movimiento")
        assertTrue("No se abrió el sheet Nuevo movimiento", hasAny("^Nuevo movimiento$", 3_000))

        val feedbackNodesInModal = anyMatch("^Feedback$")
        assertTrue(
            "El sheet Nuevo movimiento debe mostrar su propio botón Feedback sobre el modal",
            feedbackNodesInModal.any { it.rootIdx > 0 },
        )

        tapAny("^Feedback$")
        assertTrue("No se abrió FeedbackDialog desde el modal", hasAny("Tipo de reporte", 3_000))

        enterTextByLabel("¿Qué pasó", "Botón feedback visible desde modal de movimiento")
        tapAny("^Enviar$")

        assertTrue(
            "El diálogo de feedback debió cerrarse tras enviar",
            !hasAny("Tipo de reporte", 1_000),
        )
        assertEquals(1, fakeFeedbackTransport.sentPayloads.size)
        assertEquals("Feedback enviado. ¡Gracias! (#1)", latestToastText())
        assertTrue("El sheet Nuevo movimiento debe seguir abierto debajo", hasAny("^Nuevo movimiento$", 2_000))
    }

    @Test
    fun feedbackOnlineSubmitFromNonSettingsTabShowsSnackbarAndSendsPayload() {
        navigateToTab("Análisis")
        tapAny("^Feedback$")
        assertTrue("No se abrió FeedbackDialog en Análisis", hasAny("Tipo de reporte", 3_000))

        tapAny("^Idea$")
        enterTextByLabel("Título", "Filtro semanal")
        enterTextByLabel("¿Qué pasó", "Estaría bueno ver gastos por semana.")
        tapAny("^Enviar$")

        assertTrue("Debió mostrarse el Snackbar de confirmación", hasAny("Feedback enviado\\. ¡Gracias! \\(#1\\)", 4_000))
        assertEquals(1, fakeFeedbackTransport.sentPayloads.size)
        val sent = fakeFeedbackTransport.sentPayloads.single()
        assertEquals("idea", sent.kind)
        assertEquals("Filtro semanal", sent.title)
        assertEquals("Estaría bueno ver gastos por semana.", sent.message)
    }

    @Test
    fun feedbackOfflineQueuesShowsGlobalBadgeAndRetriesFromSettings() {
        fakeFeedbackTransport.online = false

        navigateToTab("Ahorros")
        tapAny("^Feedback$")
        assertTrue("No se abrió FeedbackDialog en Ahorros", hasAny("Tipo de reporte", 3_000))

        enterTextByLabel("Título", "Sin red al guardar")
        enterTextByLabel("¿Qué pasó", "Se corta al editar ahorro sin internet.")
        tapAny("^Enviar$")

        assertTrue(
            "Debió mostrarse mensaje de guardado en pendientes",
            hasAny("guardado en pendientes", 4_000),
        )
        assertEquals(0, fakeFeedbackTransport.sentPayloads.size)
        assertTrue("Debe verse badge Feedback (1) en Ahorros", hasAny("^Feedback \\(1\\)$", 2_000))

        navigateToTab("Inicio")
        assertTrue("Debe verse badge Feedback (1) en Inicio", hasAny("^Feedback \\(1\\)$", 2_000))

        navigateToTab("Ajustes")
        assertTrue("Debe verse badge Feedback (1) en Ajustes", hasAny("^Feedback \\(1\\)$", 2_000))

        scrollToFind("Pendientes de envío \\(1\\)")
        assertTrue("Debe listarse el reporte pendiente", hasAny("Sin red al guardar", 2_000))

        fakeFeedbackTransport.online = true
        scrollAndTap("^Reintentar envío$")

        assertTrue(
            "El badge debe volver a Feedback sin contador (sent=${fakeFeedbackTransport.sentPayloads.size}, textos=${allTexts()})",
            hasAny("^Feedback$", 4_000),
        )
        assertEquals(1, fakeFeedbackTransport.sentPayloads.size)
        swipeDown()
        swipeDown()
        assertTrue("Debió confirmarse el reenvío pendiente", hasAny("Feedback pendiente enviado \\(#1\\)", 4_000))
    }
}
