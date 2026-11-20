package ru.iqchannels.sdk.app

import android.view.Window
import android.view.WindowManager

/**
 * Applies FLAG_SECURE to a dialog's own window (image preview, file actions
 * sheet) when the config requests it. Dialog windows are exclusive, so no
 * reference counting is needed.
 */
internal object SecureDialogController {

	fun apply(window: Window?) {
		if (window == null) {
			return
		}
		if (IQChannels.config?.disableScreenshots != true) {
			return
		}

		window.setFlags(
			WindowManager.LayoutParams.FLAG_SECURE,
			WindowManager.LayoutParams.FLAG_SECURE
		)
	}
}
