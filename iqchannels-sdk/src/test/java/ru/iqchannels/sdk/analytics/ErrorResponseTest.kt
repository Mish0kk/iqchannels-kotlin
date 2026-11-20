package ru.iqchannels.sdk.analytics

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.iqchannels.sdk.http.parseErrorResponse
import ru.iqchannels.sdk.schema.ChatExceptionCode

class ErrorResponseTest {
    private val gson = Gson()

    @Test
    fun envelopeWithCodeTest() {
        val body = """{"OK":false,"Error":{"Code":"forbidden","Text":"Аналитика отключена"}}"""

        val error = parseErrorResponse(gson, body)

        assertEquals(ChatExceptionCode.FORBIDDEN, error?.Code)
        assertEquals("Аналитика отключена", error?.Text)
    }

    @Test
    fun emptyBodyTest() {
        assertNull(parseErrorResponse(gson, ""))
    }

    @Test
    fun nonJsonBodyTest() {
        assertNull(parseErrorResponse(gson, "not-json"))
    }

    @Test
    fun envelopeWithoutErrorTest() {
        assertNull(parseErrorResponse(gson, """{"OK":false}"""))
    }
}
