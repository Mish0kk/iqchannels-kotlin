package ru.iqchannels.sdk.schema

object ProductOfferState {
	const val PENDING = "pending"
	const val ACCEPTED = "accepted"
	const val DECLINED = "declined"
}

class Product {
	var Id: Long = 0
	var PeriodicPaymentPrice: Long = 0
	var PeriodicPaymentType: String? = null

	override fun toString(): String {
		return com.google.gson.Gson().toJson(this)
	}
}
