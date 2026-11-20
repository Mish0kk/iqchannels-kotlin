package ru.iqchannels.sdk.app

import android.os.Handler
import android.os.Looper
import android.view.Window
import android.view.WindowManager
import ru.iqchannels.sdk.IQLog
import java.util.concurrent.atomic.AtomicInteger

/**
 * Applies FLAG_SECURE to the host activity window while any SDK screen
 * (chat, channels list) is visible and the config requests it.
 *
 * Reference counted with a deferred clear: during a fragment replacement the
 * new screen starts BEFORE the old one stops, so the old screen's release
 * must not clear the flag the new screen has just acquired. The clear is
 * therefore posted to the end of the frame and only executed if no screen
 * holds the flag by then. The flag is only cleared by us when it was set by
 * us — a host app using FLAG_SECURE for its own screens is never affected.
 */
internal object SecureScreenController {

	private val counter = AtomicInteger(0)

	@Volatile
	private var setBySdk = false

	private val handler = Handler(Looper.getMainLooper())

	private var pendingClear: Runnable? = null

	fun acquire(window: Window?) {
		if (window == null) {
			IQLog.e("iqchannels", "SecureScreen: acquire skipped, window is null")
			return
		}
		val enabled = IQChannels.config?.disableScreenshots == true
		IQLog.i(
			"iqchannels",
			"SecureScreen: acquire, disableScreenshots=$enabled, window=${window.javaClass.simpleName}"
		)
		if (!enabled) {
			return
		}

		pendingClear?.let {
			handler.removeCallbacks(it)
			pendingClear = null
		}

		counter.incrementAndGet()
		if (!setBySdk) {
			window.setFlags(
				WindowManager.LayoutParams.FLAG_SECURE,
				WindowManager.LayoutParams.FLAG_SECURE
			)
			setBySdk = true
			IQLog.i("iqchannels", "FLAG_SECURE enabled (screenshots blocked)")
		}
	}

	fun release(window: Window?) {
		if (window == null) {
			return
		}
		if (counter.get() <= 0) {
			// acquire was skipped (flag off at that moment) — nothing to release.
			return
		}

		if (counter.decrementAndGet() > 0) {
			return
		}
		if (setBySdk && pendingClear == null) {
			val clear = Runnable {
				pendingClear = null
				if (counter.get() <= 0 && setBySdk) {
					window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
					setBySdk = false
					IQLog.i("iqchannels", "FLAG_SECURE disabled (screenshots allowed)")
				}
			}
			pendingClear = clear
			handler.post(clear)
		}
	}
}
