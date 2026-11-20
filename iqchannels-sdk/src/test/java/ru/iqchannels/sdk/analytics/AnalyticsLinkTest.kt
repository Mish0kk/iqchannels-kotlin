package ru.iqchannels.sdk.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnalyticsLinkTest {
    @Test
    fun extractsSimpleTrackingIdTest() {
        assertEquals("abc123", AnalyticsLink.trackingIdFromUrl("https://example.com/offer?iq_ref=abc123"))
    }

    @Test
    fun extractsAmongOtherParamsTest() {
        assertEquals(
            "abc",
            AnalyticsLink.trackingIdFromUrl("https://example.com/offer?utm_source=x&iq_ref=abc&foo=bar"),
        )
    }

    @Test
    fun decodesPercentEncodedValueTest() {
        assertEquals("a/b=c", AnalyticsLink.trackingIdFromUrl("https://example.com/offer?iq_ref=a%2Fb%3Dc"))
    }

    @Test
    fun returnsNullWithoutParamTest() {
        assertNull(AnalyticsLink.trackingIdFromUrl("https://example.com/offer?utm_source=x"))
        assertNull(AnalyticsLink.trackingIdFromUrl("https://example.com/offer"))
    }

    @Test
    fun returnsNullForEmptyValueTest() {
        assertNull(AnalyticsLink.trackingIdFromUrl("https://example.com/offer?iq_ref="))
        assertNull(AnalyticsLink.trackingIdFromUrl("https://example.com/offer?iq_ref"))
    }

    @Test
    fun ignoresParamInsideFragmentTest() {
        assertNull(AnalyticsLink.trackingIdFromUrl("https://example.com/offer#?iq_ref=abc"))
        assertNull(AnalyticsLink.trackingIdFromUrl("https://example.com/offer?a=1#iq_ref=abc"))
    }
}
