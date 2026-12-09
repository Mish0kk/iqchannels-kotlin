package ru.iqchannels.sdk.schema

import com.google.gson.annotations.SerializedName

enum class ChatEventType {
	@SerializedName("")
	INVALID,
	@SerializedName("chat_created")
	CHAT_CREATED,
	@SerializedName("chat_opened")
	CHAT_OPENED,
	@SerializedName("chat_closed")
	CHAT_CLOSED,
	@SerializedName("personal_manager_changed")
	PERSONAL_MANAGER_CHANGED,
	@SerializedName("close-system-chat")
	CLOSE_SYSTEM_CHAT,
	@SerializedName("typing")
	TYPING,
	@SerializedName("message_created")
	MESSAGE_CREATED,
	@SerializedName("rating_ignored")
	RATING_IGNORED,
	@SerializedName("system_message_created")
	SYSTEM_MESSAGE_CREATED,
	@SerializedName("message_received")
	MESSAGE_RECEIVED,
	@SerializedName("message_read")
	MESSAGE_READ,
	@SerializedName("delete-messages")
	MESSAGE_DELETED,
	@SerializedName("file_updated")
	FILE_UPDATED,
	@SerializedName("chat_subtitle_changed")
	CHAT_SUBTITLE_CHANGED
}
