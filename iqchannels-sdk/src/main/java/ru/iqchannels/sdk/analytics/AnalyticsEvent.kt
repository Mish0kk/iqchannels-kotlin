package ru.iqchannels.sdk.analytics

import com.google.gson.annotations.SerializedName
import ru.iqchannels.sdk.app.AdvancedUnread
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.domain.models.Channel
import ru.iqchannels.sdk.domain.models.ChatType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

enum class AnalyticsSkipReason(val wire: String) {
    SCROLLED_PAST("scrolled_past"),
    LEFT_CHANNEL("left_channel"),
    APP_BACKGROUND("app_background"),
}

@Suppress("LongParameterList")
class AnalyticsEvent(
    @SerializedName("event") val type: AnalyticsEventType,
    @SerializedName("event_id") val eventId: String,
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("client_integration_id") val clientIntegrationId: String,
    @SerializedName("project_id") val projectId: Long,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("platform") val platform: String,
    @SerializedName("app_version") val appVersion: String,
    @SerializedName("timestamp") val timestamp: String,
    @SerializedName("client_tz") val clientTz: String?,
    @SerializedName("source") val source: String?,
    @SerializedName("payload") val payload: Map<String, Any?>?,
) {
    companion object {
        fun make(
            type: AnalyticsEventType,
            clientIntegrationId: String?,
            projectId: Long?,
            source: String?,
            payload: Map<String, Any?>?,
        ): AnalyticsEvent {
            val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            formatter.timeZone = TimeZone.getTimeZone("UTC")
            return AnalyticsEvent(
                type = type,
                eventId = UUID.randomUUID().toString().lowercase(Locale.US),
                sessionId = AnalyticsIdentity.sessionId,
                clientIntegrationId = clientIntegrationId ?: "",
                projectId = projectId ?: 0L,
                deviceId = AnalyticsIdentity.deviceId,
                platform = PLATFORM,
                appVersion = IQChannels.SDK_VERSION,
                timestamp = formatter.format(Date()),
                clientTz = TimeZone.getDefault().id,
                source = source,
                payload = payload,
            )
        }

        fun screenViewPayload(
            channelCount: Int,
            unreadTotal: Int,
        ): Map<String, Any?> =
            mapOf(
                "screen" to "chat_list",
                "channel_count" to channelCount.toLong(),
                "unread_total" to unreadTotal.toLong(),
            )

        fun channelEnterPayload(
            name: String?,
            chatType: ChatType,
            channelId: Long?,
            unreadInChannel: Int,
        ): Map<String, Any?> {
            val payload =
                mutableMapOf<String, Any?>(
                    "channel_type" to chatType.name.lowercase(Locale.US),
                    "unread_in_channel" to unreadInChannel.toLong(),
                )
            if (!name.isNullOrEmpty()) {
                payload["channel_name"] = name
            }
            channelId?.let { payload["channel_id"] = it }
            return payload
        }

        fun offerReadPayload(
            messageId: Long?,
            channelId: Long?,
            visibleDurationMs: Long,
        ): Map<String, Any?> = offerPayload(messageId, channelId, "visible_duration_ms" to visibleDurationMs)

        fun offerSkippedPayload(
            messageId: Long?,
            channelId: Long?,
            reason: AnalyticsSkipReason,
        ): Map<String, Any?> = offerPayload(messageId, channelId, "skip_reason" to reason.wire)

        private fun offerPayload(
            messageId: Long?,
            channelId: Long?,
            extra: Pair<String, Any?>,
        ): Map<String, Any?> {
            val payload = mutableMapOf<String, Any?>(extra.first to extra.second)
            messageId?.let { payload["message_id"] = it }
            channelId?.let { payload["channel_id"] = it }
            return payload
        }

        fun linkClickPayload(
            trackingId: String,
            messageId: Long?,
            channelId: Long?,
        ): Map<String, Any?> {
            val payload = mutableMapOf<String, Any?>("tracking_id" to trackingId)
            messageId?.let { payload["message_id"] = it }
            channelId?.let { payload["channel_id"] = it }
            return payload
        }

        fun unreadTotal(
            channels: List<Channel>,
            unread: AdvancedUnread?,
        ): Int {
            return channels.sumOf { unreadInChannel(it, unread) }
        }

        fun unreadInChannel(
            channel: Channel,
            unread: AdvancedUnread?,
        ): Int {
            val entry =
                unread?.channels?.firstOrNull {
                    it.name == channel.id && it.chatType == channel.chatType.name.lowercase(Locale.US)
                }
            return entry?.unreadCount ?: 0
        }

        private const val PLATFORM = "android"
    }
}
