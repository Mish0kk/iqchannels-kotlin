package ru.iqchannels.sdk.analytics

import android.content.SharedPreferences
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.iqchannels.sdk.IQLog

class AnalyticsManagerTest {
    private lateinit var transport: FakeTransport
    private lateinit var manager: AnalyticsManager

    @Before
    fun setUp() {
        IQLog.configure(false)
    }

    @Test
    fun noAnalyticsBlockSendsNothingTest() {
        transport = FakeTransport(emptyList())
        manager = makeManager(online = true)

        manager.configure(clientIntegrationId = "101", projectId = 1L, config = null, source = null)
        manager.track(AnalyticsEventType.SCREEN_VIEW, null)

        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun disabledConfigSendsNothingTest() {
        transport = FakeTransport(emptyList())
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fromJson("""{"enabled":false,"events":["screen_view"]}"""),
            source = null,
        )
        manager.track(AnalyticsEventType.SCREEN_VIEW, null)

        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun offlineEventsCachedUntilNetworkRecoveryTest() {
        transport = FakeTransport(List(2) { FakeTransport.Result.Success })
        var online = false
        manager =
            AnalyticsManager(
                scope = CoroutineScope(Dispatchers.Unconfined),
                isOnline = { online },
                transport = transport,
            )

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )
        manager.track(AnalyticsEventType.SCREEN_VIEW, null)
        manager.track(AnalyticsEventType.CHANNEL_ENTER, null)

        assertTrue(transport.sent.isEmpty())

        online = true
        manager.onNetworkAvailable()

        assertEquals(2, transport.delivered.size)
        assertEquals(
            setOf(AnalyticsEventType.SCREEN_VIEW, AnalyticsEventType.CHANNEL_ENTER),
            transport.delivered.map { it.type }.toSet(),
        )
    }

    @Test
    fun forbiddenDisablesUntilResetTest() {
        transport =
            FakeTransport(
                listOf(FakeTransport.Result.failure(403, ru.iqchannels.sdk.schema.ChatExceptionCode.FORBIDDEN)) +
                    List(2) { FakeTransport.Result.Success },
            )
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )
        manager.track(AnalyticsEventType.SCREEN_VIEW, null)
        assertEquals(1, transport.sent.size)

        manager.track(AnalyticsEventType.SCREEN_VIEW, null)
        assertEquals(1, transport.sent.size)

        manager.reset()
        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )
        manager.track(AnalyticsEventType.SCREEN_VIEW, null)
        assertEquals(2, transport.sent.size)
    }

    @Test
    fun sourceAttributionSentOncePerConfigureTest() {
        transport = FakeTransport(List(4) { FakeTransport.Result.Success })
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = "push",
        )
        assertEquals(
            1,
            transport.sent.count { it.type == AnalyticsEventType.SOURCE_ATTRIBUTION },
        )

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = "push",
        )
        assertEquals(
            2,
            transport.sent.count { it.type == AnalyticsEventType.SOURCE_ATTRIBUTION },
        )
    }

    @Test
    fun sourceAttributionSkippedWithoutSourceTest() {
        transport = FakeTransport(emptyList())
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )

        assertTrue(transport.sent.none { it.type == AnalyticsEventType.SOURCE_ATTRIBUTION })
    }

    @Test
    fun channelEnterOncePerConfigureTest() {
        transport = FakeTransport(List(3) { FakeTransport.Result.Success })
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )
        manager.trackChannelEnterOnce(null)
        manager.trackChannelEnterOnce(null)
        assertEquals(1, transport.sent.count { it.type == AnalyticsEventType.CHANNEL_ENTER })

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )
        manager.trackChannelEnterOnce(null)
        assertEquals(2, transport.sent.count { it.type == AnalyticsEventType.CHANNEL_ENTER })
    }

    @Test
    fun offerThresholdRequiresConfigTest() {
        transport = FakeTransport(emptyList())
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fromJson("""{"enabled":true,"events":["screen_view"]}"""),
            source = null,
        )
        assertEquals(null, manager.offerThresholdMs())

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fromJson("""{"enabled":true,"events":["offer_read"],"viewability_threshold_ms":700}"""),
            source = null,
        )
        assertEquals(700, manager.offerThresholdMs())
    }

    @Test
    fun configureKeepsCachedEventsAcrossReconfigureTest() {
        transport =
            FakeTransport(
                listOf(FakeTransport.Result.failure(null, null)) + List(3) { FakeTransport.Result.Success },
            )
        manager = makeManager(online = true)

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config = fullConfig(),
            source = null,
        )
        manager.track(AnalyticsEventType.SCREEN_VIEW, null)
        assertEquals(1, transport.sent.size)
        val cachedEventId = transport.sent.first().eventId

        manager.configure(
            clientIntegrationId = "202",
            projectId = 2L,
            config = fullConfig(),
            source = null,
        )
        manager.track(AnalyticsEventType.CHANNEL_ENTER, null)

        assertEquals(3, transport.sent.size)
        assertTrue(transport.delivered.any { it.eventId == cachedEventId })
        assertTrue(transport.delivered.any { it.type == AnalyticsEventType.CHANNEL_ENTER })
    }

    private fun makeManager(online: Boolean): AnalyticsManager {
        val transport = this.transport
        return AnalyticsManager(
            scope = CoroutineScope(Dispatchers.Unconfined),
            isOnline = { online },
            transport = transport,
        )
    }

    private fun fullConfig() =
        fromJson(
            """{"enabled":true,"events":["screen_view","channel_enter","source_attribution",""" +
                """"offer_read","offer_skipped","link_click"],"viewability_threshold_ms":1500}""",
        )

    private fun fromJson(json: String): AnalyticsConfig = Gson().fromJson(json, AnalyticsConfig::class.java)
}

class AnalyticsTransportMappingTest {
    @Test
    fun forbiddenExceptionMapsToWireCodeTest() {
        val exception = ru.iqchannels.sdk.http.HttpException("403 Forbidden")
        exception.code = 403
        exception.errorCode = ru.iqchannels.sdk.schema.ChatExceptionCode.FORBIDDEN

        val result =
            kotlinx.coroutines.runBlocking {
                val client = io.mockk.mockk<ru.iqchannels.sdk.http.HttpClient>()
                io.mockk.every {
                    client.sendAnalyticsEvent(any(), any())
                } answers {
                    secondArg<ru.iqchannels.sdk.http.HttpCallback<Void>>().onException(exception)
                    io.mockk.mockk<ru.iqchannels.sdk.http.HttpRequest>()
                }
                ru.iqchannels.sdk.analytics.AnalyticsHttpTransport { client }.send(
                    ru.iqchannels.sdk.analytics.AnalyticsEvent.make(
                        type = ru.iqchannels.sdk.analytics.AnalyticsEventType.SCREEN_VIEW,
                        clientIntegrationId = null,
                        projectId = null,
                        source = null,
                        payload = null,
                    ),
                )
            }

        assertEquals(403, (result as ru.iqchannels.sdk.analytics.AnalyticsSendResult.Failure).statusCode)
        assertEquals(
            ru.iqchannels.sdk.schema.ChatExceptionCode.FORBIDDEN,
            result.errorCode,
        )
    }
}

class AnalyticsIdentityAttachTest {
    @org.junit.After
    fun tearDown() {
        AnalyticsIdentity.attachPreferences(null)
    }

    @Test
    fun attachPreferencesAppliesToDeviceIdTest() {
        val editor = io.mockk.mockk<SharedPreferences.Editor>(relaxed = true)
        val prefs = io.mockk.mockk<SharedPreferences>(relaxed = true)
        io.mockk.every { prefs.getString("iqchannels_analytics_device_id", null) } returns "stored-id"
        io.mockk.every { prefs.edit() } returns editor

        AnalyticsIdentity.attachPreferences(prefs)

        assertEquals("stored-id", AnalyticsIdentity.deviceId)
    }
}

class AnalyticsSourceEdgeTest {
    @Before
    fun setUp() {
        IQLog.configure(false)
    }

    @Test
    fun blankSourceSkipsAttributionTest() {
        val transport = FakeTransport(emptyList())
        val manager =
            AnalyticsManager(
                scope = CoroutineScope(Dispatchers.Unconfined),
                isOnline = { true },
                transport = transport,
            )

        manager.configure(
            clientIntegrationId = "101",
            projectId = 1L,
            config =
                Gson().fromJson(
                    """{"enabled":true,"events":["source_attribution"]}""",
                    AnalyticsConfig::class.java,
                ),
            source = "",
        )

        assertTrue(transport.sent.none { it.type == AnalyticsEventType.SOURCE_ATTRIBUTION })
    }
}
