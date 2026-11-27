package ru.iqchannels.sdk.schema

class ChatStatusRequest {
	var client_id: Long = 0
	var statusChat: String? = null

	constructor()
	constructor(clientId: Long, statusChat: String) {
		client_id = clientId
		this.statusChat = statusChat
	}
}
