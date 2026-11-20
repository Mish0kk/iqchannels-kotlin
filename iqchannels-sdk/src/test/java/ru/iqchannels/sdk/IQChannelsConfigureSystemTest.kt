package ru.iqchannels.sdk

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Test
import ru.iqchannels.sdk.app.IQChannels

class IQChannelsConfigureSystemTest {

    @After
    fun tearDown() {
        ru.iqchannels.sdk.analytics.AnalyticsIdentity.attachPreferences(null)
        unmockkAll()
    }

    @Test
    fun configureSystemInitializesApplicationContextTest() {
        mockkStatic(android.util.Log::class)
        every { android.util.Log.i(any(), any()) } returns 0
        every { android.util.Log.e(any(), any()) } returns 0
        every { android.util.Log.w(any<String>(), any<String>()) } returns 0

        val appContext = mockk<Context>()
        every { appContext.getSystemService(Context.CONNECTIVITY_SERVICE) } returns null
        every { appContext.getSharedPreferences(any(), any()) } returns mockk<SharedPreferences>(relaxed = true)
        every { appContext.mainLooper } returns mockkClass(Looper::class)
        val context = mockk<Context>()
        every { context.applicationContext } returns appContext

        val appContextField = IQChannels::class.java.getDeclaredField("appContext")
        appContextField.isAccessible = true
        appContextField.set(IQChannels, null)

        IQChannels.configureSystem(context)

        assertNotNull(appContextField.get(IQChannels))
    }
}
