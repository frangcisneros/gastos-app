package com.gastosapp.data.feedback

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryPendingFeedbackStore : PendingFeedbackStore {
    private val items = MutableStateFlow<List<PendingFeedback>>(emptyList())
    override val pendingItems: Flow<List<PendingFeedback>> = items.asStateFlow()

    override suspend fun getAll(): List<PendingFeedback> = items.value

    override suspend fun enqueue(item: PendingFeedback) {
        items.value = items.value.filterNot { it.id == item.id } + item
    }

    override suspend fun remove(id: String) {
        items.value = items.value.filterNot { it.id == id }
    }

    override suspend fun updateError(id: String, error: String?) {
        items.value = items.value.map { if (it.id == id) it.copy(lastError = error) else it }
    }
}

private class FakeFeedbackTransport(
    private val handler: (FeedbackRequestPayload) -> FeedbackTransportResult,
) : FeedbackTransport {
    val sentPayloads = mutableListOf<FeedbackRequestPayload>()

    override suspend fun send(payload: FeedbackRequestPayload): FeedbackTransportResult {
        sentPayloads.add(payload)
        return handler(payload)
    }
}

class FeedbackRepositoryTest {

    private val defaultDeviceInfo = DeviceInfo(
        appVersion = "0.1.0",
        versionCode = 100,
        deviceModel = "Pixel 8",
        androidVersion = "15",
        locale = "es_AR",
    )

    private fun createRepo(
        endpoint: String = "https://feedback.example.workers.dev/feedback",
        transport: FeedbackTransport,
        store: PendingFeedbackStore = InMemoryPendingFeedbackStore(),
        ids: Iterator<String> = listOf("id-1", "id-2", "id-3").iterator(),
    ): FeedbackRepository {
        return FeedbackRepository(
            endpoint = endpoint,
            transport = transport,
            store = store,
            deviceInfoProvider = { defaultDeviceInfo },
            idProvider = { ids.next() },
            clock = { 1_700_000_000_000L },
        )
    }

    @Test
    fun `successful send returns Sent and leaves queue empty`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        val transport = FakeFeedbackTransport {
            FeedbackTransportResult.Success(issueNumber = 18, issueUrl = "https://github.com/issues/18")
        }
        val repo = createRepo(transport = transport, store = store)

        val outcome = repo.submitFeedback(
            kind = FeedbackKind.BUG,
            title = "Error en OCR",
            message = "No detecta el monto en comprobantes largos.",
            contact = "@fran",
            includeDeviceInfo = true,
        )

        assertEquals(
            FeedbackSubmitOutcome.Sent(issueNumber = 18, issueUrl = "https://github.com/issues/18"),
            outcome,
        )
        assertTrue(store.getAll().isEmpty())
        assertEquals(1, transport.sentPayloads.size)
        assertEquals("Pixel 8", transport.sentPayloads[0].deviceModel)
    }

    @Test
    fun `retryable offline failure queues feedback locally and returns QueuedOffline`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        val transport = FakeFeedbackTransport {
            FeedbackTransportResult.RetryableFailure("Sin conexión a Internet")
        }
        val repo = createRepo(transport = transport, store = store)

        val outcome = repo.submitFeedback(
            kind = FeedbackKind.IDEA,
            title = "Modo oscuro",
            message = "Estaría bueno poder elegir tema oscuro fijo.",
            contact = "",
            includeDeviceInfo = true,
        )

        assertEquals(
            FeedbackSubmitOutcome.QueuedOffline(pendingId = "id-1", reason = "Sin conexión a Internet"),
            outcome,
        )
        val pending = store.getAll()
        assertEquals(1, pending.size)
        assertEquals("id-1", pending[0].id)
        assertEquals("Sin conexión a Internet", pending[0].lastError)
    }

    @Test
    fun `retryPending sends queued items FIFO and removes them when back online`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        var online = false
        var nextIssue = 10
        val transport = FakeFeedbackTransport {
            if (!online) {
                FeedbackTransportResult.RetryableFailure("Sin conexión a Internet")
            } else {
                nextIssue += 1
                FeedbackTransportResult.Success(issueNumber = nextIssue, issueUrl = "https://github.com/issues/$nextIssue")
            }
        }
        val repo = createRepo(transport = transport, store = store)

        repo.submitFeedback(FeedbackKind.BUG, "Uno", "Primer reporte offline.", "", true)
        repo.submitFeedback(FeedbackKind.IDEA, "Dos", "Segundo reporte offline.", "", true)
        assertEquals(2, store.getAll().size)

        online = true
        val summary = repo.retryPending()

        assertEquals(2, summary.sentCount)
        assertEquals(0, summary.remainingCount)
        assertEquals(12, summary.lastIssueNumber)
        assertTrue(store.getAll().isEmpty())
        assertEquals(listOf("id-1", "id-2"), transport.sentPayloads.takeLast(2).map { it.clientId })
    }

    @Test
    fun `retryPending stops early on RetryableFailure and preserves remaining items`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        var calls = 0
        val transport = FakeFeedbackTransport { payload ->
            calls += 1
            if (payload.clientId == "id-1") {
                FeedbackTransportResult.Success(issueNumber = 21, issueUrl = "https://github.com/issues/21")
            } else {
                FeedbackTransportResult.RetryableFailure("Tiempo de espera agotado")
            }
        }
        val repo = createRepo(transport = transport, store = store)

        store.enqueue(
            PendingFeedback(
                id = "id-1",
                kind = "bug",
                title = "Primero",
                message = "Mensaje uno suficiente.",
                contact = "",
                includeDeviceInfo = true,
                appVersion = "0.1.0",
                versionCode = 100,
                deviceModel = "Pixel 8",
                androidVersion = "15",
                locale = "es_AR",
                createdAtEpochMillis = 1L,
            )
        )
        store.enqueue(
            PendingFeedback(
                id = "id-2",
                kind = "idea",
                title = "Segundo",
                message = "Mensaje dos suficiente.",
                contact = "",
                includeDeviceInfo = true,
                appVersion = "0.1.0",
                versionCode = 100,
                deviceModel = "Pixel 8",
                androidVersion = "15",
                locale = "es_AR",
                createdAtEpochMillis = 2L,
            )
        )
        store.enqueue(
            PendingFeedback(
                id = "id-3",
                kind = "other",
                title = "Tercero",
                message = "Mensaje tres suficiente.",
                contact = "",
                includeDeviceInfo = true,
                appVersion = "0.1.0",
                versionCode = 100,
                deviceModel = "Pixel 8",
                androidVersion = "15",
                locale = "es_AR",
                createdAtEpochMillis = 3L,
            )
        )

        val summary = repo.retryPending()

        assertEquals(1, summary.sentCount)
        assertEquals(2, summary.remainingCount)
        assertEquals(21, summary.lastIssueNumber)
        assertEquals("Tiempo de espera agotado", summary.lastError)
        assertEquals(2, calls)
        val remaining = store.getAll()
        assertEquals(listOf("id-2", "id-3"), remaining.map { it.id })
        assertEquals("Tiempo de espera agotado", remaining[0].lastError)
    }

    @Test
    fun `deletePending removes item from store`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        val transport = FakeFeedbackTransport { FeedbackTransportResult.RetryableFailure("Offline") }
        val repo = createRepo(transport = transport, store = store)

        repo.submitFeedback(FeedbackKind.OTHER, "", "Reporte para borrar luego.", "", true)
        assertEquals(1, store.getAll().size)

        repo.deletePending("id-1")
        assertTrue(store.getAll().isEmpty())
    }

    @Test
    fun `validation rejects short message without invoking transport or queueing`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        val transport = FakeFeedbackTransport {
            FeedbackTransportResult.Success(issueNumber = 1, issueUrl = null)
        }
        val repo = createRepo(transport = transport, store = store)

        val outcome = repo.submitFeedback(
            kind = FeedbackKind.BUG,
            title = "",
            message = "  hola ",
            contact = "",
            includeDeviceInfo = true,
        )

        assertTrue(outcome is FeedbackSubmitOutcome.ValidationError)
        assertTrue(transport.sentPayloads.isEmpty())
        assertTrue(store.getAll().isEmpty())
    }

    @Test
    fun `includeDeviceInfo false blanks device metadata in payload`() = runTest {
        val store = InMemoryPendingFeedbackStore()
        val transport = FakeFeedbackTransport {
            FeedbackTransportResult.Success(issueNumber = 5, issueUrl = null)
        }
        val repo = createRepo(transport = transport, store = store)

        repo.submitFeedback(
            kind = FeedbackKind.OTHER,
            title = "Consulta",
            message = "Quiero saber cómo exportar.",
            contact = "",
            includeDeviceInfo = false,
        )

        val payload = transport.sentPayloads.single()
        assertEquals("", payload.deviceModel)
        assertEquals("", payload.androidVersion)
        assertEquals("", payload.locale)
        assertEquals("0.1.0", payload.appVersion)
        assertEquals(100, payload.versionCode)
    }

    @Test
    fun `kotlinx serialization round-trips PendingFeedback and FeedbackRequestPayload`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val pending = PendingFeedback(
            id = "abc",
            kind = "bug",
            title = "Título",
            message = "Cuerpo del mensaje",
            contact = "@fran",
            includeDeviceInfo = false,
            appVersion = "0.1.0",
            versionCode = 100,
            deviceModel = "",
            androidVersion = "",
            locale = "",
            createdAtEpochMillis = 123456L,
            lastError = "Offline",
        )

        val encodedPending = json.encodeToString(pending)
        val decodedPending = json.decodeFromString<PendingFeedback>(encodedPending)
        assertEquals(pending, decodedPending)

        val payload = pending.toRequestPayload()
        val encodedPayload = json.encodeToString(payload)
        val decodedPayload = json.decodeFromString<FeedbackRequestPayload>(encodedPayload)
        assertEquals(payload, decodedPayload)
    }
}
