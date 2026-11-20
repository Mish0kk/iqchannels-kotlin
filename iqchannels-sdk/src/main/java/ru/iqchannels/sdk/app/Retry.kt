/*
 * Copyright (c) 2017 iqstore.ru.
 * All rights reserved.
 */
package ru.iqchannels.sdk.app

internal object Retry {
	fun delaySeconds(attempt: Int): Int {
		return when (attempt) {
			0 -> 1
			1 -> 1
			2 -> 2
			3 -> 5
			4 -> 10
			5 -> 15
			6 -> 20
			else -> 30
		}
	}

	fun jitteredDelayMillis(attempt: Int): Long {
		val base = delaySeconds(attempt) * 1000.0
		val jitter = base * 0.25 * (Math.random() * 2.0 - 1.0)
		return Math.round(base + jitter)
	}
}