package ru.iqchannels.sdk.schema

import com.google.gson.Gson
import ru.iqchannels.sdk.analytics.AnalyticsConfig

class ClientAuth {
	var Client: Client? = null
	var Session: ClientSession? = null
	var analytics: AnalyticsConfig? = null

	override fun toString(): String {
		return Gson().toJson(this)
	}
}
