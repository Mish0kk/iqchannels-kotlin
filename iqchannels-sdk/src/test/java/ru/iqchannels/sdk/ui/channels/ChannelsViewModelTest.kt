package ru.iqchannels.sdk.ui.channels

import com.google.gson.Gson
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.analytics.AnalyticsConfig
import ru.iqchannels.sdk.analytics.AnalyticsEventType
import ru.iqchannels.sdk.analytics.AnalyticsManager
import ru.iqchannels.sdk.analytics.FakeTransport
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.app.IQChannelsConfigRepository
import ru.iqchannels.sdk.app.IQChannelsListener
import ru.iqchannels.sdk.domain.models.Channel
import ru.iqchannels.sdk.domain.models.ChatType
import ru.iqchannels.sdk.schema.Client
import ru.iqchannels.sdk.schema.ClientAuth

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelsViewModelTest {
    private val listenerSlot = slot<IQChannelsListener>()
    private val channelsFlow = MutableStateFlow<List<Channel>?>(null)
    private lateinit var transport: FakeTransport
    private lateinit var analytics: AnalyticsManager

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        IQLog.configure(false)
        transport = FakeTransport(List(16) { FakeTransport.Result.Success })
        analytics =
            AnalyticsManager(
                scope = CoroutineScope(Dispatchers.Unconfined),
                isOnline = { true },
                transport = transport,
            )
        mockkObject(IQChannels)
        every { IQChannels.analytics } returns analytics
        every { IQChannels.addListener(capture(listenerSlot)) } returns mockk(relaxed = true)
        every { IQChannels.addAdvancedUnreadListener(any()) } returns mockk(relaxed = true)
        mockkObject(IQChannelsConfigRepository)
        every { IQChannelsConfigRepository.channels } returns channelsFlow
        every { IQChannelsConfigRepository.config } returns null
        every { IQChannelsConfigRepository.credentials } returns null
    }

    @After
    fun tearDown() {
        analytics.reset()
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun channelEnterSentOnlyAfterAuthCompleteTest() {
        val viewModel = ChannelsViewModel()
        viewModel.onChannelClick(channel())

        assertTrue(transport.sent.isEmpty())

        configureAnalytics()
        listenerSlot.captured.authComplete(auth(channelId = 7))

        val event = transport.sent.single { it.type == AnalyticsEventType.CHANNEL_ENTER }
        val payload = event.payload!!
        assertEquals(7L, payload["channel_id"])
        assertEquals("Support", payload["channel_name"])
        assertEquals("regular", payload["channel_type"])
        assertEquals(0L, payload["unread_in_channel"])
    }

    @Test
    fun channelEnterSentOncePerSessionTest() {
        val viewModel = ChannelsViewModel()
        viewModel.onChannelClick(channel())
        configureAnalytics()
        listenerSlot.captured.authComplete(auth(channelId = 7))
        listenerSlot.captured.authComplete(auth(channelId = 7))

        assertEquals(1, transport.sent.count { it.type == AnalyticsEventType.CHANNEL_ENTER })
    }

    @Test
    fun screenViewDeferredUntilChannelsAndAuthReadyTest() {
        val viewModel = ChannelsViewModel()

        viewModel.onFragmentResume()
        assertTrue(transport.sent.isEmpty())

        channelsFlow.value = listOf(channel())
        assertTrue(transport.sent.isEmpty())

        configureAnalytics()
        listenerSlot.captured.authComplete(auth(channelId = 7))

        val event = transport.sent.single { it.type == AnalyticsEventType.SCREEN_VIEW }
        assertEquals(1L, event.payload!!["channel_count"])
        assertEquals("chat_list", event.payload!!["screen"])
    }

    @Test
    fun screenViewSentOnEveryResumeOnceReadyTest() {
        val viewModel = ChannelsViewModel()
        channelsFlow.value = listOf(channel())
        configureAnalytics()
        listenerSlot.captured.authComplete(auth(channelId = 7))

        viewModel.onFragmentResume()
        viewModel.onFragmentResume()

        assertEquals(2, transport.sent.count { it.type == AnalyticsEventType.SCREEN_VIEW })
    }

    private fun configureAnalytics() {
        analytics.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = Gson().fromJson(
                """{"enabled":true,"events":["screen_view","channel_enter"],"viewability_threshold_ms":1500}""",
                AnalyticsConfig::class.java,
            ),
            source = null,
        )
    }

    private fun channel() = Channel(id = "support", name = "Support", chatType = ChatType.REGULAR)

    private fun auth(channelId: Long): ClientAuth =
        ClientAuth().apply {
            Client = Client().apply { ChannelId = channelId }
        }
}
