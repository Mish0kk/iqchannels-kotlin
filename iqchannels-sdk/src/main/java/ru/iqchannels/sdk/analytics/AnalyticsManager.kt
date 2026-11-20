package ru.iqchannels.sdk.analytics

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ru.iqchannels.sdk.http.HttpCallback
import ru.iqchannels.sdk.http.HttpClient
import ru.iqchannels.sdk.http.HttpException
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class AnalyticsHttpTransport(
    private val clientProvider: () -> HttpClient?,
) : AnalyticsTransport {
    override suspend fun send(event: AnalyticsEvent): AnalyticsSendResult =
        suspendCoroutine { continuation ->
            val client = clientProvider()
            if (client == null) {
                continuation.resume(AnalyticsSendResult.Failure(null, null))
                return@suspendCoroutine
            }
            client.sendAnalyticsEvent(
                event,
                object : HttpCallback<Void> {
                    override fun onResult(result: Void?) {
                        continuation.resume(AnalyticsSendResult.Success)
                    }

                    override fun onException(exception: Exception) {
                        val httpException = exception as? HttpException
                        val status = httpException?.code?.takeIf { it > 0 }
                        continuation.resume(AnalyticsSendResult.Failure(status, httpException?.errorCode))
                    }
                },
            )
        }
}

class AnalyticsManager(
    private val scope: CoroutineScope,
    private val isOnline: () -> Boolean,
    private val transport: AnalyticsTransport? = null,
    private val transportFactory: () -> AnalyticsTransport = {
        AnalyticsHttpTransport { ru.iqchannels.sdk.app.IQChannels.httpClient }
    },
) {
    private class Session(
        val sender: AnalyticsSender,
        val clientIntegrationId: String?,
        val projectId: Long?,
        val source: String?,
    )

    private var session: Session? = null
    private var config: AnalyticsConfig? = null
    private var sender: AnalyticsSender? = null
    private var sourceAttributionSent = false
    private var channelEnterSent = false

    @Synchronized
    fun configure(
        clientIntegrationId: String?,
        projectId: Long?,
        config: AnalyticsConfig?,
        source: String?,
    ) {
        this.config = config
        this.sourceAttributionSent = false
        this.channelEnterSent = false
        val currentSender =
            sender ?: AnalyticsSender(transport ?: transportFactory()).also { sender = it }
        session =
            config?.let {
                Session(
                    sender = currentSender,
                    clientIntegrationId = clientIntegrationId,
                    projectId = projectId,
                    source = source,
                )
            }

        if (!source.isNullOrEmpty() && config?.allows(AnalyticsEventType.SOURCE_ATTRIBUTION) == true) {
            sourceAttributionSent = true
            track(AnalyticsEventType.SOURCE_ATTRIBUTION, null)
        }
    }

    @Synchronized
    fun allows(type: AnalyticsEventType): Boolean {
        return session != null && config?.allows(type) == true
    }

    @Synchronized
    fun offerThresholdMs(): Int? {
        val current = config ?: return null
        val offersAllowed =
            current.allows(AnalyticsEventType.OFFER_READ) ||
                current.allows(AnalyticsEventType.OFFER_SKIPPED)
        return if (offersAllowed) current.thresholdMs else null
    }

    fun track(
        type: AnalyticsEventType,
        payload: Map<String, Any?>?,
    ) {
        scope.launch {
            trackInternal(type, payload)
        }
    }

    @Synchronized
    fun trackChannelEnterOnce(payload: Map<String, Any?>?) {
        if (channelEnterSent) {
            return
        }
        channelEnterSent = true
        track(AnalyticsEventType.CHANNEL_ENTER, payload)
    }

    @Synchronized
    fun reset() {
        session = null
        config = null
        sender = null
        sourceAttributionSent = false
        channelEnterSent = false
    }

    fun onNetworkAvailable() {
        scope.launch {
            val current = synchronized(this) { session } ?: return@launch
            current.sender.flushCache()
        }
    }

    private suspend fun trackInternal(
        type: AnalyticsEventType,
        payload: Map<String, Any?>?,
    ) {
        val current =
            synchronized(this) {
                val s = session ?: return
                if (config?.allows(type) != true) {
                    return
                }
                s
            }
        val event =
            AnalyticsEvent.make(
                type = type,
                clientIntegrationId = current.clientIntegrationId,
                projectId = current.projectId,
                source = current.source,
                payload = payload,
            )
        if (!isOnline()) {
            current.sender.cache(event)
        } else {
            current.sender.send(event)
        }
    }
}
