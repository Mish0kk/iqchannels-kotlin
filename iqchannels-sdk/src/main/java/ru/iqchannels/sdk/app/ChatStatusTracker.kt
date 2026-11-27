package ru.iqchannels.sdk.app

import android.os.Handler
import android.os.Looper
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.http.HttpCallback
import ru.iqchannels.sdk.http.HttpRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal class ChatStatusTracker {

	companion object {
		private const val TAG = "iqchannels"
		private const val STATUS_ON = "on"
		private const val STATUS_OFF = "off"
	}

	private val handler = Handler(Looper.getMainLooper())
	private val timestampFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

	private var chatActive = false
	private var appInForeground = false
	private var lastSentStatus: String? = null
	private var pendingStatus: String? = null
	private var statusRequest: HttpRequest? = null

	fun setChatActive(active: Boolean) {
		if (chatActive == active) {
			return
		}
		chatActive = active
		updateStatus()
	}

	fun setAppInForeground(foreground: Boolean) {
		if (appInForeground == foreground) {
			return
		}
		appInForeground = foreground
		updateStatus()
	}

	fun onAuthorized() {
		updateStatus()
	}

	fun reset() {
		statusRequest?.cancel()
		statusRequest = null
		pendingStatus = null
		lastSentStatus = null
	}

	private fun updateStatus() {
		val status = desiredStatus() ?: return
		if (lastSentStatus == null && status == STATUS_OFF) {
			return
		}
		if (statusRequest != null) {
			pendingStatus = status
			return
		}
		if (status == lastSentStatus) {
			return
		}
		sendStatus(status)
	}

	private fun desiredStatus(): String? {
		if (IQChannels.auth?.Client == null) {
			return null
		}
		return if (chatActive && appInForeground) STATUS_ON else STATUS_OFF
	}

	private fun sendStatus(status: String) {
		val clientId = IQChannels.auth?.Client?.Id
		if (clientId == null || clientId <= 0) {
			return
		}
		val client = IQChannels.httpClient() ?: return

		lastSentStatus = status
		IQLog.i(
			TAG, String.format(
				"Sending chat status, client_id=%d, statusChat=%s, timestamp=%s",
				clientId, status, timestampFormat.format(Date())
			)
		)

		statusRequest = client.clientsEventsStatusChat(
			clientId,
			status,
			object : HttpCallback<Void> {
				override fun onResult(result: Void?) {
					handler.post { onSent() }
				}

				override fun onException(exception: Exception) {
					handler.post { onFailed(exception) }
				}
			}
		)
	}

	private fun onSent() {
		if (statusRequest == null) {
			return
		}
		statusRequest = null
		IQLog.i(TAG, String.format("Sent chat status, statusChat=%s", lastSentStatus))
		sendPendingStatus()
	}

	private fun onFailed(exception: Exception) {
		if (statusRequest == null) {
			return
		}
		statusRequest = null
		IQLog.e(
			TAG, String.format(
				"Failed to send chat status, statusChat=%s, error=%s",
				lastSentStatus, exception
			)
		)
		sendPendingStatus()
	}

	private fun sendPendingStatus() {
		val pending = pendingStatus ?: return
		pendingStatus = null
		if (pending == lastSentStatus) {
			return
		}
		sendStatus(pending)
	}
}
