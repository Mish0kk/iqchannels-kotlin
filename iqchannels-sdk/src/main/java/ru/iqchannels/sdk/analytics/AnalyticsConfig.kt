package ru.iqchannels.sdk.analytics

import com.google.gson.annotations.SerializedName

enum class AnalyticsEventType(val wire: String) {
    @SerializedName("screen_view")
    SCREEN_VIEW("screen_view"),

    @SerializedName("channel_enter")
    CHANNEL_ENTER("channel_enter"),

    @SerializedName("source_attribution")
    SOURCE_ATTRIBUTION("source_attribution"),

    @SerializedName("offer_read")
    OFFER_READ("offer_read"),

    @SerializedName("offer_skipped")
    OFFER_SKIPPED("offer_skipped"),

    @SerializedName("link_click")
    LINK_CLICK("link_click"),
}

class AnalyticsConfig {
    var enabled: Boolean? = null
    var events: List<String>? = null

    @SerializedName("viewability_threshold_ms")
    var viewabilityThresholdMs: Long? = null

    fun allows(type: AnalyticsEventType): Boolean {
        return enabled == true && events?.contains(type.wire) == true
    }

    val thresholdMs: Int
        get() {
            val value = viewabilityThresholdMs ?: 0
            return if (value > 0) value.toInt() else DEFAULT_THRESHOLD_MS
        }

    companion object {
        const val DEFAULT_THRESHOLD_MS = 1500
    }
}
