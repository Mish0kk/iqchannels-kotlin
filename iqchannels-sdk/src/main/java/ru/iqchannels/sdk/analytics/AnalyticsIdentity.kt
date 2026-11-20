package ru.iqchannels.sdk.analytics

import android.content.SharedPreferences
import java.util.Locale
import java.util.UUID

object AnalyticsIdentity {
    val sessionId: String = UUID.randomUUID().toString().lowercase(Locale.US)

    @Volatile
    private var attachedPreferences: SharedPreferences? = null

    @Volatile
    private var memoryDeviceId: String? = null

    fun attachPreferences(preferences: SharedPreferences?) {
        attachedPreferences = preferences
    }

    fun deviceId(preferences: SharedPreferences?): String {
        preferences?.getString(DEVICE_ID_KEY, null)?.let { return it }
        val id =
            memoryDeviceId
                ?: UUID.randomUUID().toString().lowercase(Locale.US).also { memoryDeviceId = it }
        preferences?.edit()?.putString(DEVICE_ID_KEY, id)?.apply()
        return id
    }

    val deviceId: String
        get() = deviceId(attachedPreferences)

    private const val DEVICE_ID_KEY = "iqchannels_analytics_device_id"
}
