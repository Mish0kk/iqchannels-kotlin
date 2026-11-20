package ru.iqchannels.sdk.http

import com.google.gson.Gson
import ru.iqchannels.sdk.schema.ChatExceptionCode
import ru.iqchannels.sdk.schema.Response
import ru.iqchannels.sdk.schema.ResponseError

class HttpException : RuntimeException {
	constructor() : super()
	constructor(message: String?) : super(message)
	constructor(message: String?, throwable: Throwable?) : super(message, throwable)

	var code = -1
	var errorCode: ChatExceptionCode? = null
}

internal fun parseErrorResponse(gson: Gson, body: String?): ResponseError? {
	if (body.isNullOrBlank()) {
		return null
	}
	return try {
		@Suppress("UNCHECKED_CAST")
		gson.fromJson(body, Response::class.java)?.Error
	} catch (e: Exception) {
		null
	}
}
