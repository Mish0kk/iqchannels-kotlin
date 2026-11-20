package ru.iqchannels.sdk.schema

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

class GreetingSettings {
	var Greeting: String? = null
	var GreetingBold: String? = null
	var PersonalDataRequestType: DataRequestType = DataRequestType.DEFAULT
	var ChannelType: String? = null

	override fun toString(): String {
		return Gson().toJson(this)
	}
}

enum class DataRequestType {
	@SerializedName("default")
	DEFAULT,

	@SerializedName("full_form")
	FULL_FORM,

	@SerializedName("none")
	NONE,
}