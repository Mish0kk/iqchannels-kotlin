package ru.iqchannels.sdk.analytics

import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonParser
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.domain.models.ChatType

class AnalyticsEventTest {
    private val gson = Gson()

    @org.junit.Before
    fun setUp() {
        AnalyticsIdentity.attachPreferences(null)
    }

    private val lowercaseV4 =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun eventEncodingMatchesServerContractTest() {
        val event =
            AnalyticsEvent.make(
                type = AnalyticsEventType.CHANNEL_ENTER,
                clientIntegrationId = "101",
                projectId = 307,
                source = "push",
                payload =
                    AnalyticsEvent.channelEnterPayload(
                        name = "Персональный менеджер",
                        chatType = ChatType.PERSONAL_MANAGER,
                        channelId = 42,
                        unreadInChannel = 3,
                    ),
            )

        val json = JsonParser.parseString(gson.toJson(event)).asJsonObject

        assertEquals(
            setOf(
                "event", "event_id", "session_id", "client_integration_id", "project_id",
                "device_id", "platform", "app_version", "timestamp", "client_tz", "source", "payload",
            ),
            json.keySet(),
        )
        assertEquals("channel_enter", json.get("event").asString)
        assertEquals("101", json.get("client_integration_id").asString)
        assertEquals(307L, json.get("project_id").asLong)
        assertEquals("android", json.get("platform").asString)
        assertEquals(IQChannels.SDK_VERSION, json.get("app_version").asString)
        assertEquals("push", json.get("source").asString)
        assertTrue(lowercaseV4.containsMatchIn(json.get("event_id").asString))
        assertTrue(lowercaseV4.containsMatchIn(json.get("session_id").asString))
        assertTrue(lowercaseV4.containsMatchIn(json.get("device_id").asString))
        val timestampPattern = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$")
        assertTrue(timestampPattern.containsMatchIn(json.get("timestamp").asString))
        assertFalse(json.get("client_tz").asString.isEmpty())

        val payload = json.getAsJsonObject("payload")
        assertEquals("Персональный менеджер", payload.get("channel_name").asString)
        assertEquals("personal_manager", payload.get("channel_type").asString)
        assertEquals(42L, payload.get("channel_id").asLong)
        assertEquals(3L, payload.get("unread_in_channel").asLong)
    }

    @Test
    fun makeFallsBackToEmptyIntegrationIdAndZeroProjectTest() {
        val event =
            AnalyticsEvent.make(
                type = AnalyticsEventType.SCREEN_VIEW,
                clientIntegrationId = null,
                projectId = null,
                source = null,
                payload = null,
            )

        val json = JsonParser.parseString(gson.toJson(event)).asJsonObject

        assertEquals("", json.get("client_integration_id").asString)
        assertEquals(0L, json.get("project_id").asLong)
        assertNull(json.get("source"))
        assertNull(json.get("payload"))
    }

    @Test
    fun sessionIdStableLowercaseV4Test() {
        assertEquals(AnalyticsIdentity.sessionId, AnalyticsIdentity.sessionId)
        assertTrue(lowercaseV4.containsMatchIn(AnalyticsIdentity.sessionId))
    }

    @Test
    fun deviceIdPersistedAcrossCallsTest() {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        val prefs = mockk<SharedPreferences>(relaxed = true)
        var stored: String? = null
        every { prefs.getString("iqchannels_analytics_device_id", null) } answers { stored }
        every { editor.putString(any(), any<String>()) } answers {
            stored = secondArg()
            editor
        }
        every { prefs.edit() } returns editor

        val first = AnalyticsIdentity.deviceId(prefs)
        val second = AnalyticsIdentity.deviceId(prefs)

        assertTrue(lowercaseV4.containsMatchIn(first))
        assertEquals(first, second)
        verify(exactly = 1) { editor.putString("iqchannels_analytics_device_id", first) }
    }

    @Test
    fun payloadBuildersTest() {
        assertEquals(
            mapOf("screen" to "chat_list" as Any?, "channel_count" to 3L, "unread_total" to 7L),
            AnalyticsEvent.screenViewPayload(channelCount = 3, unreadTotal = 7),
        )
        assertEquals(
            mapOf(
                "message_id" to 5L as Any?,
                "channel_id" to 42L,
                "visible_duration_ms" to 1600L,
            ),
            AnalyticsEvent.offerReadPayload(messageId = 5, channelId = 42, visibleDurationMs = 1600),
        )
        assertEquals(
            mapOf("message_id" to 5L as Any?, "channel_id" to 42L, "skip_reason" to "scrolled_past"),
            AnalyticsEvent.offerSkippedPayload(
                messageId = 5,
                channelId = 42,
                reason = AnalyticsSkipReason.SCROLLED_PAST,
            ),
        )
        assertEquals(
            mapOf("tracking_id" to "abc" as Any?, "message_id" to 5L, "channel_id" to 42L),
            AnalyticsEvent.linkClickPayload(
                trackingId = "abc",
                messageId = 5,
                channelId = 42,
            ),
        )
        assertEquals(
            mapOf("channel_type" to "info" as Any?, "unread_in_channel" to 0L),
            AnalyticsEvent.channelEnterPayload(
                name = null,
                chatType = ChatType.INFO,
                channelId = null,
                unreadInChannel = 0,
            ),
        )
    }

    @Test
    fun skipReasonsMatchContractTest() {
        assertEquals("scrolled_past", AnalyticsSkipReason.SCROLLED_PAST.wire)
        assertEquals("left_channel", AnalyticsSkipReason.LEFT_CHANNEL.wire)
        assertEquals("app_background", AnalyticsSkipReason.APP_BACKGROUND.wire)
    }
}
