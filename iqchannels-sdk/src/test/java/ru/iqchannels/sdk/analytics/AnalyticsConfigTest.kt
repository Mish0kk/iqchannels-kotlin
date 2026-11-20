package ru.iqchannels.sdk.analytics

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.schema.ClientAuth

class AnalyticsConfigTest {
    private val gson = Gson()

    @Test
    fun clientAuthDecodesAnalyticsAndIdentityTest() {
        val json =
            """
            {"Client":{"Id":1,"ProjectId":307,"CRMClientId":"101","ChannelId":42},
             "Session":{"Id":9,"Token":"t"},
             "analytics":{"enabled":true,"events":["screen_view","link_click"],"viewability_threshold_ms":800}}
            """.trimIndent()

        val auth = gson.fromJson(json, ClientAuth::class.java)

        assertEquals(307L, auth.Client?.ProjectId)
        assertEquals("101", auth.Client?.CRMClientId)
        assertEquals(42L, auth.Client?.ChannelId)
        assertTrue(auth.analytics?.allows(AnalyticsEventType.SCREEN_VIEW) == true)
        assertTrue(auth.analytics?.allows(AnalyticsEventType.LINK_CLICK) == true)
        assertTrue(auth.analytics?.allows(AnalyticsEventType.OFFER_READ) == false)
        assertEquals(800, auth.analytics?.thresholdMs)
    }

    @Test
    fun analyticsBlockAbsentTest() {
        val json = """{"Client":{"Id":1,"ProjectId":307},"Session":{"Id":9}}"""

        val auth = gson.fromJson(json, ClientAuth::class.java)

        assertNull(auth.analytics)
        assertNull(auth.Client?.CRMClientId)
    }

    @Test
    fun disabledConfigAllowsNothingTest() {
        val config = gson.fromJson("""{"enabled":false,"events":["screen_view"]}""", AnalyticsConfig::class.java)

        assertFalse(config.allows(AnalyticsEventType.SCREEN_VIEW))
    }

    @Test
    fun configWithoutEventsAllowsNothingTest() {
        val config = gson.fromJson("""{"enabled":true}""", AnalyticsConfig::class.java)

        assertFalse(config.allows(AnalyticsEventType.SCREEN_VIEW))
        assertFalse(config.allows(AnalyticsEventType.CHANNEL_ENTER))
    }

    @Test
    fun thresholdDefaultsTo1500Test() {
        val noThreshold = gson.fromJson("""{"enabled":true}""", AnalyticsConfig::class.java)
        val zeroThreshold =
            gson.fromJson(
                """{"enabled":true,"viewability_threshold_ms":0}""",
                AnalyticsConfig::class.java,
            )
        val custom = gson.fromJson("""{"enabled":true,"viewability_threshold_ms":700}""", AnalyticsConfig::class.java)

        assertEquals(1500, noThreshold.thresholdMs)
        assertEquals(1500, zeroThreshold.thresholdMs)
        assertEquals(700, custom.thresholdMs)
    }

    @Test
    fun messageDecodesMailingMessageIdTest() {
        val mailing = gson.fromJson("""{"Id":5,"MailingMessageId":77,"ChatId":42}""", ChatMessage::class.java)
        assertEquals(77L, mailing.MailingMessageId)
        assertTrue(mailing.isMailingOffer)

        val regular = gson.fromJson("""{"Id":6,"ChatId":42}""", ChatMessage::class.java)
        assertNull(regular.MailingMessageId)
        assertFalse(regular.isMailingOffer)
    }
}
