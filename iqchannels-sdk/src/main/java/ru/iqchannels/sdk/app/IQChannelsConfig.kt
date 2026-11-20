package ru.iqchannels.sdk.app

import ru.iqchannels.sdk.IQLog

class IQChannelsConfig @JvmOverloads constructor(
	val address: String?,
	val channels: List<String>?,
	val chatToOpen: String?,
	logging: Boolean = true,
	val disableSSLValidation: Boolean = false,
	val disableScreenshots: Boolean = false,
	val uiOptions: UIOptions = UIOptions(),
	val source: String? = null,
) {

	init {
		IQLog.configure(logging)
	}
}
