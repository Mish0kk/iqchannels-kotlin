package ru.iqchannels.sdk.analytics

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.schema.ChatExceptionCode

sealed class AnalyticsSendResult {
    object Success : AnalyticsSendResult()

    data class Failure(val statusCode: Int?, val errorCode: ChatExceptionCode?) : AnalyticsSendResult()
}

interface AnalyticsTransport {
    suspend fun send(event: AnalyticsEvent): AnalyticsSendResult
}

class AnalyticsSender(
    private val transport: AnalyticsTransport,
    private val maxCached: Int = MAX_CACHED_EVENTS,
    private val retryDelayMs: Long = RETRY_DELAY_MS,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()

    private var disabled = false
    private var flushing = false
    private val cache = mutableListOf<AnalyticsEvent>()

    suspend fun send(event: AnalyticsEvent) {
        mutex.withLock {
            if (disabled) {
                return
            }
        }
        attempt(event, isRetry = false)
    }

    suspend fun isDisabled(): Boolean = mutex.withLock { disabled }

    suspend fun cache(event: AnalyticsEvent) {
        mutex.withLock {
            if (disabled) {
                return
            }
            cacheEventLocked(event)
        }
    }

    suspend fun pendingCacheEventIds(): List<String> =
        mutex.withLock {
            cache.map { it.eventId }
        }

    suspend fun flushCache() {
        val pending =
            mutex.withLock {
                if (cache.isEmpty() || disabled || flushing) {
                    return
                }
                val taken = cache.toList()
                cache.clear()
                flushing = true
                taken
            }
        try {
            for (event in pending) {
                attempt(event, isRetry = false)
            }
        } finally {
            mutex.withLock {
                flushing = false
            }
        }
    }

    private suspend fun attempt(
        event: AnalyticsEvent,
        isRetry: Boolean,
    ) {
        when (val result = transport.send(event)) {
            is AnalyticsSendResult.Success -> flushCache()
            is AnalyticsSendResult.Failure -> handleError(event, result, isRetry)
        }
    }

    private suspend fun handleError(
        event: AnalyticsEvent,
        error: AnalyticsSendResult.Failure,
        isRetry: Boolean,
    ) {
        val status = error.statusCode
        when {
            status == FORBIDDEN_STATUS && error.errorCode == ChatExceptionCode.FORBIDDEN ->
                disableByServer()

            status == null ->
                mutex.withLock {
                    cacheEventLocked(event)
                }

            status in CLIENT_ERROR_RANGE ->
                IQLog.e(
                    TAG,
                    "Событие аналитики ${event.type.wire} отброшено: ошибка клиента $status",
                )

            isRetry ->
                IQLog.e(
                    TAG,
                    "Событие аналитики ${event.type.wire} отброшено: повтор не удался, статус $status",
                )

            else -> retryLater(event)
        }
    }

    private suspend fun disableByServer() {
        mutex.withLock {
            disabled = true
            cache.clear()
        }
        IQLog.w(TAG, ANALYTICS_DISABLED_MESSAGE)
    }

    private suspend fun retryLater(event: AnalyticsEvent) {
        delayFn(retryDelayMs)
        mutex.withLock {
            if (disabled) {
                return
            }
        }
        attempt(event, isRetry = true)
    }

    private fun cacheEventLocked(event: AnalyticsEvent) {
        if (cache.any { it.eventId == event.eventId }) {
            return
        }
        if (cache.size >= maxCached) {
            val dropped = cache.removeAt(0)
            IQLog.w(
                TAG,
                "Кэш аналитики переполнен, отброшено самое старое событие ${dropped.type.wire}",
            )
        }
        cache.add(event)
    }

    companion object {
        const val MAX_CACHED_EVENTS = 3
        const val RETRY_DELAY_MS = 2000L
        private const val TAG = "iqchannels.analytics"
        private const val ANALYTICS_DISABLED_MESSAGE =
            "Аналитика отключена сервером, отправка приостановлена до конца сессии"
        private const val FORBIDDEN_STATUS = 403
        private val CLIENT_ERROR_RANGE = 400..499
    }
}
