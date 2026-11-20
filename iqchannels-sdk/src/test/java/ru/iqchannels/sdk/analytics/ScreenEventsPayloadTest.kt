package ru.iqchannels.sdk.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import ru.iqchannels.sdk.app.AdvancedUnread
import ru.iqchannels.sdk.domain.models.ChatType

class ScreenEventsPayloadTest {
    @Test
    fun screenViewPayloadSumsChannelsAndUnreadTest() {
        val items =
            listOf(
                channel("a", ChatType.REGULAR),
                channel("a", ChatType.PERSONAL_MANAGER),
                channel("b", ChatType.INFO),
            )
        val unread =
            unreadOf(
                listOf(
                    unreadChannel("a", "regular", 2),
                    unreadChannel("a", "personal_manager", 3),
                    unreadChannel("b", "info", 5),
                    unreadChannel("c", "regular", 100),
                ),
            )

        val payload =
            AnalyticsEvent.screenViewPayload(
                channelCount = items.size,
                unreadTotal = AnalyticsEvent.unreadTotal(items, unread),
            )

        assertEquals("chat_list", payload["screen"])
        assertEquals(3L, payload["channel_count"])
        assertEquals(10L, payload["unread_total"])
    }

    @Test
    fun channelEnterPayloadFallsBackToChannelNameTest() {
        val item = channel("finance", ChatType.REGULAR, name = null)
        val unread = unreadOf(listOf(unreadChannel("finance", "regular", 4)))

        val payload =
            AnalyticsEvent.channelEnterPayload(
                name = item.name,
                chatType = item.chatType,
                channelId = 42L,
                unreadInChannel = AnalyticsEvent.unreadInChannel(item, unread),
            )

        assertFalse(payload.containsKey("channel_name"))
        assertEquals("regular", payload["channel_type"])
        assertEquals(42L, payload["channel_id"])
        assertEquals(4L, payload["unread_in_channel"])
    }

    @Test
    fun channelEnterPayloadWithoutUnreadEntryIsZeroTest() {
        val item = channel("a", ChatType.REGULAR)

        val payload =
            AnalyticsEvent.channelEnterPayload(
                name = item.name,
                chatType = item.chatType,
                channelId = null,
                unreadInChannel = AnalyticsEvent.unreadInChannel(item, null),
            )

        assertEquals(0L, payload["unread_in_channel"])
        assertNull(payload["channel_id"])
    }

    private fun channel(
        id: String,
        chatType: ChatType,
        name: String? = "$id-name",
    ) = ru.iqchannels.sdk.domain.models.Channel(id = id, name = name, chatType = chatType)

    private fun unreadChannel(
        name: String,
        chatType: String,
        unread: Int,
    ) = ru.iqchannels.sdk.app.Channel().apply {
        this.name = name
        this.chatType = chatType
        unreadCount = unread
    }

    private fun unreadOf(channels: List<ru.iqchannels.sdk.app.Channel>) =
        AdvancedUnread().apply { this.channels = channels }
}
