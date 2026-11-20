@file:Suppress("DEPRECATION") // тесты намеренно проверяют legacy-путь через deprecated NetworkInfo

package ru.iqchannels.sdk.analytics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.NetworkRequest
import android.os.Build
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.iqchannels.sdk.IQLog

class NetworkStateWatcherTest {

    @Test
    fun repeatedStartRegistersCallbackOnceTest() {
        IQLog.configure(false)
        val manager = mockk<ConnectivityManager>(relaxed = true)
        val context = mockk<Context>()
        every { context.getSystemService(Context.CONNECTIVITY_SERVICE) } returns manager
        val watcher = NetworkStateWatcher()

        watcher.start(context, {}, requestFactory = { mockk() })
        watcher.start(context, {}, requestFactory = { mockk() })

        verify(exactly = 1) {
            manager.registerNetworkCallback(
                any<NetworkRequest>(),
                any<ConnectivityManager.NetworkCallback>(),
            )
        }
    }

    @Test
    fun failedStartAllowsRetryTest() {
        IQLog.configure(false)
        val manager = mockk<ConnectivityManager>()
        val context = mockk<Context>()
        every { context.getSystemService(Context.CONNECTIVITY_SERVICE) } returns manager
        every {
            manager.registerNetworkCallback(
                any<NetworkRequest>(),
                any<ConnectivityManager.NetworkCallback>(),
            )
        } throws SecurityException("denied")
        val watcher = NetworkStateWatcher()

        watcher.start(context, {}, requestFactory = { mockk() })
        every {
            manager.registerNetworkCallback(
                any<NetworkRequest>(),
                any<ConnectivityManager.NetworkCallback>(),
            )
        } returns Unit
        watcher.start(context, {}, requestFactory = { mockk() })

        verify(exactly = 2) {
            manager.registerNetworkCallback(
                any<NetworkRequest>(),
                any<ConnectivityManager.NetworkCallback>(),
            )
        }
    }

    @Test
    fun preMarshmallowOnlineUsesLegacyNetworkInfoTest() {
        val manager = mockk<ConnectivityManager>()
        val info = mockk<NetworkInfo>()
        every { manager.activeNetworkInfo } returns info
        every { info.isConnected } returns true

        assertTrue(NetworkStateWatcher.managerOnline(manager, Build.VERSION_CODES.LOLLIPOP_MR1))

        verify(exactly = 0) { manager.activeNetwork }
    }

    @Test
    fun preMarshmallowOfflineWithoutNetworkInfoTest() {
        val manager = mockk<ConnectivityManager>()
        every { manager.activeNetworkInfo } returns null

        assertFalse(NetworkStateWatcher.managerOnline(manager, Build.VERSION_CODES.LOLLIPOP_MR1))
    }

    @Test
    fun marshmallowOnlineUsesCapabilitiesTest() {
        val manager = mockk<ConnectivityManager>()
        val network = mockk<Network>()
        val capabilities = mockk<NetworkCapabilities>()
        every { manager.activeNetwork } returns network
        every { manager.getNetworkCapabilities(network) } returns capabilities
        every { capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) } returns true

        assertTrue(NetworkStateWatcher.managerOnline(manager, Build.VERSION_CODES.M))

        verify(exactly = 0) { manager.activeNetworkInfo }
    }
}
