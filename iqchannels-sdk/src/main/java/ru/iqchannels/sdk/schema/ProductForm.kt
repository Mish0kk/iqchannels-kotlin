package ru.iqchannels.sdk.schema

class ProductForm {
	var messageID: Long? = null
	var productID: Long? = null

	constructor()
	constructor(messageId: Long?, productId: Long?) {
		messageID = messageId
		productID = productId
	}
}
