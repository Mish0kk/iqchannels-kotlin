package ru.iqchannels.sdk.analytics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import ru.iqchannels.sdk.IQLog

class NetworkStateWatcher {
    private var registered = false

    fun start(
        context: Context,
        onAvailable: () -> Unit,
        requestFactory: () -> NetworkRequest = Companion::defaultRequest,
    ) {
        synchronized(this) {
            if (registered) {
                return
            }
            registered = true
        }
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            manager.registerNetworkCallback(
                requestFactory(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        onAvailable()
                    }
                },
            )
        } catch (e: SecurityException) {
            registered = false
            IQLog.e(TAG, "Failed to register network callback: $e")
        } catch (e: IllegalArgumentException) {
            registered = false
            IQLog.e(TAG, "Failed to register network callback: $e")
        }
    }

    companion object {
        private const val TAG = "iqchannels.analytics"

        fun isOnline(context: Context?): Boolean {
            val manager = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            return managerOnline(manager, Build.VERSION.SDK_INT)
        }

        internal fun managerOnline(
            manager: ConnectivityManager,
            sdkInt: Int,
        ): Boolean =
            if (sdkInt >= Build.VERSION_CODES.M) {
                val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
                capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false
            } else {
                legacyOnline(manager)
            }

        @Suppress("DEPRECATION")
        private fun legacyOnline(manager: ConnectivityManager): Boolean = manager.activeNetworkInfo?.isConnected == true

        private fun defaultRequest(): NetworkRequest =
            NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
    }
}
