package ru.iqchannels.sdk.http

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-shot watchdog for SSE streams: armed only after the first heartbeat
 * (ping) is received, reset on every incoming frame and closed by a
 * background timer when the stream goes silent for longer than the timeout.
 */
internal class SseWatchdog(
	private val timeoutMillis: Long,
	private val onTimeout: () -> Unit
) {

	private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
		Thread(runnable, "iqchannels-sse-watchdog").apply {
			isDaemon = true
		}
	}

	private val fired = AtomicBoolean(false)
	private var future: ScheduledFuture<*>? = null

	fun arm() {
		schedule()
	}

	fun reset() {
		val current = future
		if (current != null) {
			current.cancel(false)
			schedule()
		}
	}

	private fun schedule() {
		if (fired.get()) {
			return
		}
		future = scheduler.schedule({
			if (fired.compareAndSet(false, true)) {
				onTimeout()
			}
		}, timeoutMillis, TimeUnit.MILLISECONDS)
	}

	fun close() {
		fired.set(true)
		future?.cancel(false)
		scheduler.shutdownNow()
	}
}
