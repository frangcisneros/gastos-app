package com.gastosapp.data.feedback

import kotlinx.serialization.Serializable

enum class FeedbackKind(val apiValue: String, val labelEs: String) {
    BUG("bug", "Bug"),
    IDEA("idea", "Idea"),
    OTHER("other", "Otro"),
    ;

    companion object {
        fun fromApiValue(value: String): FeedbackKind {
            return entries.firstOrNull { it.apiValue == value } ?: OTHER
        }
    }
}

data class DeviceInfo(
    val appVersion: String,
    val versionCode: Int,
    val deviceModel: String,
    val androidVersion: String,
    val locale: String,
)

@Serializable
data class PendingFeedback(
    val id: String,
    val kind: String,
    val title: String,
    val message: String,
    val contact: String,
    val includeDeviceInfo: Boolean,
    val appVersion: String,
    val versionCode: Int,
    val deviceModel: String,
    val androidVersion: String,
    val locale: String,
    val createdAtEpochMillis: Long,
    val lastError: String? = null,
) {
    fun toRequestPayload(): FeedbackRequestPayload = FeedbackRequestPayload(
        clientId = id,
        kind = kind,
        title = title,
        message = message,
        contact = contact,
        includeDeviceInfo = includeDeviceInfo,
        appVersion = appVersion,
        versionCode = versionCode,
        deviceModel = if (includeDeviceInfo) deviceModel else "",
        androidVersion = if (includeDeviceInfo) androidVersion else "",
        locale = if (includeDeviceInfo) locale else "",
    )
}

@Serializable
data class FeedbackRequestPayload(
    val clientId: String,
    val kind: String,
    val title: String,
    val message: String,
    val contact: String,
    val includeDeviceInfo: Boolean,
    val appVersion: String,
    val versionCode: Int,
    val deviceModel: String,
    val androidVersion: String,
    val locale: String,
)

@Serializable
data class FeedbackResponsePayload(
    val ok: Boolean = false,
    val issueNumber: Int? = null,
    val issueUrl: String? = null,
    val error: String? = null,
)

sealed class FeedbackSubmitOutcome {
    data class Sent(val issueNumber: Int?, val issueUrl: String?) : FeedbackSubmitOutcome()
    data class QueuedOffline(val pendingId: String, val reason: String) : FeedbackSubmitOutcome()
    data class ValidationError(val message: String) : FeedbackSubmitOutcome()
}

data class RetrySummary(
    val sentCount: Int,
    val remainingCount: Int,
    val lastIssueNumber: Int? = null,
    val lastError: String? = null,
)
