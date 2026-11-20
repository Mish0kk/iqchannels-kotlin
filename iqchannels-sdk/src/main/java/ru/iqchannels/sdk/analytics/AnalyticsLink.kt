package ru.iqchannels.sdk.analytics

import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.schema.ChatMessage
import java.net.URLDecoder

object AnalyticsLink {
    fun trackingIdFromUrl(url: String): String? {
        val fragmentIndex = url.indexOf('#')
        val withoutFragment = if (fragmentIndex >= 0) url.substring(0, fragmentIndex) else url
        val queryIndex = withoutFragment.indexOf('?')
        val query = if (queryIndex >= 0) withoutFragment.substring(queryIndex + 1) else return null
        return query.split('&')
            .mapNotNull(::paramParts)
            .firstOrNull { (name, _) -> decode(name) == TRACKING_PARAM }
            ?.second
            ?.let(::decode)
            ?.takeIf { it.isNotEmpty() }
    }

    private fun paramParts(pair: String): Pair<String, String>? {
        val separator = pair.indexOf('=')
        if (separator <= 0) {
            return null
        }
        return pair.substring(0, separator) to pair.substring(separator + 1)
    }

    private fun decode(value: String): String {
        return kotlin.runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }

    private const val TRACKING_PARAM = "iq_ref"
}

fun replaceUrlSpansWithTracking(
    spannable: android.text.Spannable,
    message: ChatMessage?,
) {
    for (span in spannable.getSpans(0, spannable.length, android.text.style.URLSpan::class.java).toList()) {
        val start = spannable.getSpanStart(span)
        val end = spannable.getSpanEnd(span)
        spannable.removeSpan(span)
        spannable.setSpan(
            AnalyticsUrlSpan(span.url, message),
            start,
            end,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
}

class AnalyticsUrlSpan(
    private val url: String,
    private val message: ChatMessage?,
) : ClickableSpan() {
    override fun onClick(widget: View) {
        IQChannels.openLink(url, message)
    }

    override fun updateDrawState(drawState: TextPaint) {
        drawState.isUnderlineText = true
    }
}
