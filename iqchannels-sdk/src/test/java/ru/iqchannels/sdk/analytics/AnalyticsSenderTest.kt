package ru.iqchannels.sdk.analytics

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.schema.ChatExceptionCode

class AnalyticsSenderTest {
    private lateinit var transport: FakeTransport
    private lateinit var sender: AnalyticsSender

    @Before
    fun setUp() {
        IQLog.configure(false)
    }

    @Test
    fun cacheStoresEventWithoutSendUntilFlushTest() =
        runBlocking {
            transport = FakeTransport(listOf(FakeTransport.Result.Success))
            sender = AnalyticsSender(transport, delayFn = {})

            val cached = event()
            sender.cache(cached)

            assertTrue(transport.sent.isEmpty())
            assertEquals(listOf(cached.eventId), sender.pendingCacheEventIds())

            sender.flushCache()

            assertEquals(listOf(cached.eventId), transport.sent.map { it.eventId })
            assertTrue(sender.pendingCacheEventIds().isEmpty())
        }

    @Test
    fun forbidden403DisablesSenderTest() =
        runBlocking {
            transport = FakeTransport(listOf(FakeTransport.Result.failure(403, ChatExceptionCode.FORBIDDEN)))
            sender = AnalyticsSender(transport, delayFn = {})

            sender.send(event())

            assertTrue(sender.isDisabled())
            assertEquals(1, transport.sent.size)

            sender.send(event())
            assertEquals(1, transport.sent.size)
        }

    @Test
    fun other403IsClientErrorDroppedTest() =
        runBlocking {
            transport = FakeTransport(listOf(FakeTransport.Result.failure(403, ChatExceptionCode.UNAUTHORIZED)))
            sender = AnalyticsSender(transport, delayFn = {})

            sender.send(event())

            assertFalse(sender.isDisabled())
            assertEquals(1, transport.sent.size)
            assertTrue(sender.pendingCacheEventIds().isEmpty())
        }

    @Test
    fun clientError422DroppedWithoutRetryTest() =
        runBlocking {
            transport = FakeTransport(listOf(FakeTransport.Result.failure(422, ChatExceptionCode.INVALID)))
            sender = AnalyticsSender(transport, delayFn = {})

            sender.send(event())

            assertEquals(1, transport.sent.size)
            assertTrue(sender.pendingCacheEventIds().isEmpty())
        }

    @Test
    fun serverErrorRetriedOnceWithSameEventIdTest() =
        runBlocking {
            transport =
                FakeTransport(
                    listOf(
                        FakeTransport.Result.failure(500, null),
                        FakeTransport.Result.Success,
                    ),
                )
            sender = AnalyticsSender(transport, delayFn = {})

            val sent = event()
            sender.send(sent)

            assertEquals(2, transport.sent.size)
            assertEquals(listOf(sent.eventId, sent.eventId), transport.sent.map { it.eventId })
            assertFalse(sender.isDisabled())
        }

    @Test
    fun serverErrorRetryFailureDropsEventTest() =
        runBlocking {
            transport =
                FakeTransport(
                    listOf(
                        FakeTransport.Result.failure(500, null),
                        FakeTransport.Result.failure(503, null),
                    ),
                )
            sender = AnalyticsSender(transport, delayFn = {})

            sender.send(event())

            assertEquals(2, transport.sent.size)
            assertTrue(sender.pendingCacheEventIds().isEmpty())
            assertFalse(sender.isDisabled())
        }

    @Test
    fun networkErrorCachesUntilNextSuccessTest() =
        runBlocking {
            transport =
                FakeTransport(
                    listOf(
                        FakeTransport.Result.failure(null, null),
                        FakeTransport.Result.Success,
                        FakeTransport.Result.Success,
                    ),
                )
            sender = AnalyticsSender(transport, delayFn = {})

            val cached = event()
            sender.send(cached)
            assertEquals(1, sender.pendingCacheEventIds().size)

            sender.send(event())
            assertTrue(sender.pendingCacheEventIds().isEmpty())

            assertEquals(3, transport.sent.size)
            assertEquals(cached.eventId, transport.sent.last().eventId)
        }

    @Test
    fun cacheOverflowDropsOldestTest() =
        runBlocking {
            transport =
                FakeTransport(
                    List(4) { FakeTransport.Result.failure(null, null) },
                )
            sender = AnalyticsSender(transport, delayFn = {})

            val oldest = event()
            sender.send(oldest)
            sender.send(event())
            sender.send(event())
            sender.send(event())

            assertEquals(3, sender.pendingCacheEventIds().size)
            assertFalse(sender.pendingCacheEventIds().contains(oldest.eventId))
        }

    @Test
    fun forbiddenClearsCacheTest() =
        runBlocking {
            transport =
                FakeTransport(
                    listOf(
                        FakeTransport.Result.failure(null, null),
                        FakeTransport.Result.failure(null, null),
                        FakeTransport.Result.failure(403, ChatExceptionCode.FORBIDDEN),
                    ),
                )
            sender = AnalyticsSender(transport, delayFn = {})

            sender.send(event())
            sender.send(event())
            assertEquals(2, sender.pendingCacheEventIds().size)

            sender.send(event())

            assertTrue(sender.isDisabled())
            assertTrue(sender.pendingCacheEventIds().isEmpty())
        }

    private fun event() =
        AnalyticsEvent.make(
            type = AnalyticsEventType.SCREEN_VIEW,
            clientIntegrationId = null,
            projectId = null,
            source = null,
            payload = null,
        )
}

class AnalyticsSenderConcurrencyTest {
    @Before
    fun setUp() {
        IQLog.configure(false)
    }

    @Test
    fun concurrentNetworkFailuresCacheWithoutCorruptionTest() =
        runBlocking {
            val transport = FakeTransport(emptyList())
            val sender = AnalyticsSender(transport, delayFn = {})

            (0 until 10).map {
                async {
                    sender.send(
                        AnalyticsEvent.make(
                            type = AnalyticsEventType.SCREEN_VIEW,
                            clientIntegrationId = it.toString(),
                            projectId = null,
                            source = null,
                            payload = null,
                        ),
                    )
                }
            }.awaitAll()

            assertEquals(3, sender.pendingCacheEventIds().size)
        }

    @Test
    fun concurrentFlushesDoNotDuplicateTest() =
        runBlocking {
            val networkFailure = FakeTransport.Result.failure(null, null)
            val transport =
                FakeTransport(
                    listOf(networkFailure, networkFailure, networkFailure) + List(3) { FakeTransport.Result.Success },
                )
            val sender = AnalyticsSender(transport, delayFn = {})

            sender.send(AnalyticsEvent.make(AnalyticsEventType.SCREEN_VIEW, null, null, null, null))
            sender.send(AnalyticsEvent.make(AnalyticsEventType.CHANNEL_ENTER, null, null, null, null))
            sender.send(AnalyticsEvent.make(AnalyticsEventType.OFFER_READ, null, null, null, null))
            assertEquals(3, sender.pendingCacheEventIds().size)

            val flushes =
                listOf(
                    async { sender.flushCache() },
                    async { sender.flushCache() },
                )
            flushes.awaitAll()

            assertEquals(6, transport.sent.size)
            assertEquals(3, transport.delivered.size)
            assertEquals(3, transport.delivered.map { it.eventId }.toSet().size)
            assertTrue(sender.pendingCacheEventIds().isEmpty())
        }
}

class FakeTransport(private val script: List<Result>) : AnalyticsTransport {
    sealed class Result {
        object Success : Result()

        data class failure(val statusCode: Int?, val errorCode: ru.iqchannels.sdk.schema.ChatExceptionCode?) : Result()
    }

    private val queue = ArrayDeque(script)
    val sent = mutableListOf<AnalyticsEvent>()
    val delivered = mutableListOf<AnalyticsEvent>()

    override suspend fun send(event: AnalyticsEvent): AnalyticsSendResult {
        sent.add(event)
        val next = queue.removeFirstOrNull() ?: return AnalyticsSendResult.Failure(null, null)
        return when (next) {
            is Result.Success -> {
                delivered.add(event)
                AnalyticsSendResult.Success
            }
            is Result.failure -> AnalyticsSendResult.Failure(next.statusCode, next.errorCode)
        }
    }
}
