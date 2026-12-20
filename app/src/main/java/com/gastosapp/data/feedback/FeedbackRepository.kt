package com.gastosapp.data.feedback

import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Coordinates feedback validation, direct submission, and offline queue persistence/retry.
 */
class FeedbackRepository(
    endpoint: String,
    private val transport: FeedbackTransport,
    private val store: PendingFeedbackStore,
    private val deviceInfoProvider: () -> DeviceInfo,
    private val idProvider: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    val isConfigured: Boolean = endpoint.isNotBlank()
    val pendingFeedback: Flow<List<PendingFeedback>> = store.pendingItems

    suspend fun submitFeedback(
        kind: FeedbackKind,
        title: String,
        message: String,
        contact: String,
        includeDeviceInfo: Boolean,
    ): FeedbackSubmitOutcome {
        val trimmedTitle = title.trim()
        val trimmedMessage = message.trim()
        val trimmedContact = contact.trim()

        if (trimmedMessage.length < MIN_MESSAGE_LENGTH) {
            return FeedbackSubmitOutcome.ValidationError(
                "Contanos un poco más (mínimo $MIN_MESSAGE_LENGTH caracteres)."
            )
        }
        if (trimmedMessage.length > MAX_MESSAGE_LENGTH) {
            return FeedbackSubmitOutcome.ValidationError(
                "El mensaje supera el máximo de $MAX_MESSAGE_LENGTH caracteres."
            )
        }
        if (trimmedTitle.length > MAX_TITLE_LENGTH) {
            return FeedbackSubmitOutcome.ValidationError(
                "El título supera el máximo de $MAX_TITLE_LENGTH caracteres."
            )
        }
        if (trimmedContact.length > MAX_CONTACT_LENGTH) {
            return FeedbackSubmitOutcome.ValidationError(
                "El contacto supera el máximo de $MAX_CONTACT_LENGTH caracteres."
            )
        }
        if (!isConfigured) {
            return FeedbackSubmitOutcome.ValidationError(
                "El envío de feedback no está configurado en esta compilación."
            )
        }

        val info = deviceInfoProvider()
        val item = PendingFeedback(
            id = idProvider(),
            kind = kind.apiValue,
            title = trimmedTitle,
            message = trimmedMessage,
            contact = trimmedContact,
            includeDeviceInfo = includeDeviceInfo,
            appVersion = info.appVersion,
            versionCode = info.versionCode,
            deviceModel = if (includeDeviceInfo) info.deviceModel else "",
            androidVersion = if (includeDeviceInfo) info.androidVersion else "",
            locale = if (includeDeviceInfo) info.locale else "",
            createdAtEpochMillis = clock(),
            lastError = null,
        )

        return when (val result = transport.send(item.toRequestPayload())) {
            is FeedbackTransportResult.Success -> {
                FeedbackSubmitOutcome.Sent(
                    issueNumber = result.issueNumber,
                    issueUrl = result.issueUrl,
                )
            }
            is FeedbackTransportResult.RetryableFailure -> {
                store.enqueue(item.copy(lastError = result.reason))
                FeedbackSubmitOutcome.QueuedOffline(
                    pendingId = item.id,
                    reason = result.reason,
                )
            }
            is FeedbackTransportResult.PermanentFailure -> {
                FeedbackSubmitOutcome.ValidationError(result.reason)
            }
        }
    }

    suspend fun retryPending(): RetrySummary {
        val items = store.getAll()
        if (items.isEmpty()) {
            return RetrySummary(sentCount = 0, remainingCount = 0)
        }
        if (!isConfigured) {
            return RetrySummary(
                sentCount = 0,
                remainingCount = items.size,
                lastError = "El envío de feedback no está configurado en esta compilación.",
            )
        }

        var sentCount = 0
        var lastIssueNumber: Int? = null
        var lastError: String? = null
        var remaining = items.size

        for (item in items) {
            when (val result = transport.send(item.toRequestPayload())) {
                is FeedbackTransportResult.Success -> {
                    store.remove(item.id)
                    sentCount += 1
                    remaining -= 1
                    lastIssueNumber = result.issueNumber ?: lastIssueNumber
                }
                is FeedbackTransportResult.RetryableFailure -> {
                    store.updateError(item.id, result.reason)
                    lastError = result.reason
                    break
                }
                is FeedbackTransportResult.PermanentFailure -> {
                    store.updateError(item.id, result.reason)
                    lastError = result.reason
                }
            }
        }

        return RetrySummary(
            sentCount = sentCount,
            remainingCount = remaining,
            lastIssueNumber = lastIssueNumber,
            lastError = lastError,
        )
    }

    suspend fun deletePending(id: String) {
        store.remove(id)
    }

    private companion object {
        const val MIN_MESSAGE_LENGTH = 5
        const val MAX_MESSAGE_LENGTH = 4000
        const val MAX_TITLE_LENGTH = 120
        const val MAX_CONTACT_LENGTH = 120
    }
}
