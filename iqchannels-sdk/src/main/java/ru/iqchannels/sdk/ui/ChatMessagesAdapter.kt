/*
 * Copyright (c) 2017 iqstore.ru.
 * All rights reserved.
 */
package ru.iqchannels.sdk.ui

import android.os.Handler
import android.os.Looper
import android.text.Spanned
import android.text.TextUtils
import androidx.core.text.HtmlCompat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import io.noties.markwon.Markwon
import java.util.*
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.R
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.databinding.ItemMyMessageBinding
import ru.iqchannels.sdk.databinding.ItemNewMsgHeaderBinding
import ru.iqchannels.sdk.databinding.ItemOtherMessageBinding
import ru.iqchannels.sdk.http.HttpCallback
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.schema.Action
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.schema.ProductOfferState
import ru.iqchannels.sdk.schema.RatingPollClientAnswerInput
import ru.iqchannels.sdk.schema.RatingState
import ru.iqchannels.sdk.schema.SingleChoice
import ru.iqchannels.sdk.schema.UploadedFile
import ru.iqchannels.sdk.ui.rv.MyMessageViewHolder
import ru.iqchannels.sdk.ui.rv.NewMessagesHeaderVH
import ru.iqchannels.sdk.ui.rv.OtherMessageViewHolder

internal class ChatMessagesAdapter(
	private val iqchannels: IQChannels,
	private val rootView: View,
	private val rootViewDimens: () -> Pair<Int, Int>,
	private val markwon: Markwon,
	private val itemClickListener: ItemClickListener
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

	companion object {
		private val GROUP_TIME_DELTA_MS = 60000
		internal const val PAYLOAD_UPLOAD_PROGRESS = "upload_progress"

		fun objectEquals(a: Any?, b: Any?): Boolean {
			return (a === b) || (a != null && (a == b))
		}
	}

	private val messages: MutableList<ChatMessage> = ArrayList()
	private var agentTyping = false

	internal fun messageAt(position: Int): ChatMessage? {
		return messages.getOrNull(position)
	}

	internal fun findMessageById(messageId: Long): ChatMessage? {
		return messages.firstOrNull { it.Id == messageId }
	}

	fun clear() {
		messages.clear()
		agentTyping = false
		notifyDataSetChanged()
		iqchannels.infoChatSettings?.IsVisibleBlocker = false
	}

	fun loaded(messages: List<ChatMessage>) {
		this.messages.clear()
		this.messages.addAll(messages)
		notifyDataSetChanged()
	}

	fun loadedMore(moreMessages: List<ChatMessage>) {
		messages.addAll(0, moreMessages)
		notifyItemRangeInserted(0, moreMessages.size)
	}

	fun received(message: ChatMessage) {
		messages.add(message)
		if (messages.size > 1) {
			notifyItemChanged(messages.size - 2)
		}
		notifyItemInserted(messages.size - 1)
	}

	fun sent(message: ChatMessage) {
		messages.add(message)
		if (messages.size > 1) {
			notifyItemChanged(messages.size - 2)
		}
		notifyItemInserted(messages.size - 1)
	}

	fun cancelled(message: ChatMessage) {
		val i = messages.indexOf(message)
		if (i < 0) {
			return
		}
		messages.removeAt(i)
		notifyItemRemoved(i)
	}

	fun deleted(messageToDelete: ChatMessage) {
		var oldMessage: ChatMessage? = null
		for (message: ChatMessage in messages) {
			if (message.Id == messageToDelete.Id) {
				oldMessage = message
			}
		}
		if (oldMessage != null) {
			val i = messages.indexOf(oldMessage)
			if (i < 0) {
				return
			}
			messages.removeAt(i)
			notifyItemRemoved(i)
		}
	}

	fun deleteNewMsgHeader() {
		var oldMessage: ChatMessage? = null
		for (message: ChatMessage in messages.reversed()) {
			if (message.NewMsgHeader) {
				oldMessage = message
				break
			}
		}

		if (oldMessage != null) {
			val i = messages.indexOf(oldMessage)
			if (i < 0) {
				return
			}
			messages.removeAt(i)
			notifyItemRemoved(i)
		}
	}

	fun updated(message: ChatMessage) {
		val i = getIndexByMessage(message)
		if (i < 0) {
			return
		}
		messages[i] = message
		notifyItemChanged(i)
	}

	fun uploadProgressUpdated(message: ChatMessage) {
		val i = getIndexByMessage(message)
		if (i < 0) {
			return
		}
		messages[i] = message
		notifyItemChanged(i, PAYLOAD_UPLOAD_PROGRESS)
	}

	fun getItem(position: Int): ChatMessage {
		return messages[position]
	}

	fun getItemPosition(message: ChatMessage): Int {
		return messages.find { it.Id == message.Id }?.let {
			messages.indexOf(it)
		} ?: -1
	}


	private fun getIndexByMessage(message: ChatMessage): Int {
		if (message.My) {
			for (i in messages.indices) {
				val m = messages[i]
				if (m.My && m.LocalId == message.LocalId) {
					return i
				}
			}
		}

		for (i in messages.indices) {
			val m = messages[i]
			if (m.Id == message.Id) {
				return i
			}
		}

		return -1
	}

	override fun getItemCount(): Int {
		return messages.size
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
		val context = parent.context
		val inflater = LayoutInflater.from(context)

		return when (viewType) {
			R.layout.item_my_message -> {
				val binding = ItemMyMessageBinding.inflate(inflater, parent, false)
				MyMessageViewHolder(binding, itemClickListener)
			}

			R.layout.item_new_msg_header -> {
				val binding = ItemNewMsgHeaderBinding.inflate(inflater, parent, false)
				binding.newMessages.text = IQChannelsLanguage.iqChannelsLanguage.newMessages
				NewMessagesHeaderVH(binding)
			}

			else -> {
				val binding = ItemOtherMessageBinding.inflate(inflater, parent, false)
				OtherMessageViewHolder(binding, itemClickListener)
			}
		}
	}

	override fun getItemViewType(position: Int): Int {
		val msg = getItem(position)

		return when {
			msg.My -> R.layout.item_my_message
			msg.NewMsgHeader -> R.layout.item_new_msg_header
			else -> R.layout.item_other_message
		}
	}

	override fun onBindViewHolder(
		holder: RecyclerView.ViewHolder,
		position: Int,
		payloads: MutableList<Any>
	) {
		if (payloads.contains(PAYLOAD_UPLOAD_PROGRESS)) {
			return
		}
		super.onBindViewHolder(holder, position, payloads)
	}

	override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
		val message = messages[position]

		when (holder) {
			is MyMessageViewHolder -> holder.bind(message, rootViewDimens())
			is OtherMessageViewHolder -> {
				val prevMessage = if (messages.count() > position + 1) messages[position + 1] else null
				val isPreviousFromOtherUser = prevMessage != null && prevMessage.My
				holder.bind(message, isPreviousFromOtherUser, rootViewDimens(), markwon)
			}
			else -> Unit
		}

		iqchannels.markAsRead(message)
	}

	fun findMessage(message: ChatMessage): ChatMessage? {
		for (msg: ChatMessage in messages) {
			if (msg.Id == message.ReplyToMessageId) {
				return msg
			}
		}

		return null
	}

	fun isNewDay(position: Int): Boolean {
		if (position == 0) {
			return true
		}
		val curMessage = messages[position]
		val prevMessage = messages[position - 1]
		val curDate = curMessage.Date ?: return true
		val prevDate = prevMessage.Date ?: return true
		val cur = Calendar.getInstance()
		val prev = Calendar.getInstance()
		cur.time = curDate
		prev.time = prevDate
		return (cur[Calendar.YEAR] != prev[Calendar.YEAR]
				) || (cur[Calendar.MONTH] != prev[Calendar.MONTH]
				) || (cur[Calendar.DAY_OF_MONTH] != prev[Calendar.DAY_OF_MONTH])
	}

	fun isGroupStart(position: Int): Boolean {
		if (position == 0) {
			return true
		}

		val cur = messages[position]
		val prev = messages[position - 1]
		return ((cur.My != prev.My
				) || !objectEquals(cur.UserId, prev.UserId)
				|| ((cur.CreatedAt - prev.CreatedAt) > GROUP_TIME_DELTA_MS))
	}

	fun isGroupEnd(position: Int): Boolean {
		if (position == messages.size - 1) {
			return true
		}
		val cur = messages[position]
		val next = messages[position + 1]
		return ((cur.My != next.My
				) || !objectEquals(cur.UserId, next.UserId)
				|| ((next.CreatedAt - cur.CreatedAt) > GROUP_TIME_DELTA_MS))
	}

	fun isLast(message: ChatMessage) = messages.indexOf(message) == (messages.size - 1)

	private fun computeImageSizeFromFile(file: UploadedFile?): IntArray {
		if (file == null) {
			return intArrayOf(0, 0)
		}
		val imageWidth = file.ImageWidth ?: 0
		val imageHeight = file.ImageHeight ?: 0

		return computeImageSize(imageWidth, imageHeight)
	}

	private fun computeImageSize(imageWidth: Int, imageHeight: Int): IntArray {
		if (imageWidth == 0 || imageHeight == 0) {
			return intArrayOf(0, 0)
		}
		val width = (Math.min(rootView.width, rootView.height) * 3) / 5
		var height = (imageHeight * width) / imageWidth
		if (height > (width * 2)) {
			height = width * 2
		}
		return intArrayOf(width, height)
	}

	private fun makeFileLink(file: UploadedFile?): Spanned? {
		if (file == null) {
			return null
		}
		if (file.Url == null) {
			return null
		}

		val html = ("<a href=\"" + TextUtils.htmlEncode(file.Url) + "\">"
				+ TextUtils.htmlEncode(file.Name) + "</a>")
		return HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
	}

	internal fun messageForPosition(position: Int): ChatMessage? {
		if (position == RecyclerView.NO_POSITION) {
			return null
		}
		if (position < 0 || position >= messages.size) {
			return null
		}
		return messages[position]
	}

	fun onUploadCancelClicked(position: Int) {
		val message = messageForPosition(position) ?: return
		iqchannels.cancelUpload(message)
	}

	fun onUploadRetryClicked(position: Int) {
		val message = messageForPosition(position) ?: return
		iqchannels.sendFile(message, 0, false)
	}

	fun onRateDown(position: Int, value: Int) {
		val message = messageForPosition(position) ?: return
		val rating = message.Rating ?: return
		if (rating.Sent) {
			return
		}

		rating.Value = value
		notifyItemChanged(position)
	}

	fun onRateClicked(position: Int, value: Int) {
		val message = messageForPosition(position) ?: return
		val rating = message.Rating ?: return
		if (rating.Sent) {
			return
		}

		rating.Sent = true
		rating.Value = value
		rating.State = RatingState.RATED
		iqchannels.ratingsRate(rating.Id, value)
		notifyItemChanged(position)
	}

	fun onRatePollClicked(position: Int, value: Int) {
		val message = messageForPosition(position) ?: return
		val rating = message.Rating ?: return
		if (rating.Sent) {
			return
		}

		rating.Sent = true
		rating.Value = value
		notifyItemChanged(position)
	}

	private val mainHandler = Handler(Looper.getMainLooper())

	fun onProductClicked(position: Int, isAccept: Boolean) {
		val message = messageForPosition(position) ?: return
		val product = message.Product ?: return
		if (message.ProductOfferState != ProductOfferState.PENDING) {
			return
		}

		iqchannels.acceptOrDeclineProduct(
			message.Id,
			product.Id,
			isAccept,
			object : HttpCallback<Void> {
				override fun onResult(result: Void?) {
					mainHandler.post {
						message.ProductOfferState =
							if (isAccept) ProductOfferState.ACCEPTED else ProductOfferState.DECLINED
						val index = getItemPosition(message)
						if (index != -1) {
							notifyItemChanged(index)
						}
					}
				}

				override fun onException(exception: Exception) {
					IQLog.e(
						"iqchannels",
						String.format(
							"Failed to send product offer response, messageId=%d, error=%s",
							message.Id, exception
						)
					)
				}
			}
		)
	}

	fun onRatingPollAnswersSend(
		answers: List<RatingPollClientAnswerInput>,
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>,
	) {
		iqchannels.ratingsSendPoll(answers, ratingId, pollId, callback)
	}

	fun onRatingPollIgnored(
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>
	) {
		iqchannels.ratingsIgnorePoll(ratingId, pollId, callback)
	}

	fun onTextMessageClicked(position: Int) {
		val message = messages[position]
		val file = message.File ?: return
		val fileId = file.Id ?: return
		val fileName = file.Name ?: return

		iqchannels.filesUrl(fileId, object : HttpCallback<String?> {
			override fun onResult(result: String?) {
				result?.let {
					itemClickListener.onFileClick(result, fileName)
				}
			}

			override fun onException(exception: Exception) {}
		})
	}

	fun onImageClicked(position: Int) {
		val message = messages[position]
		message.File ?: return
		itemClickListener.onImageClick(message)
	}

	fun onChangeSegment(
		messageId: Long,
		callback: HttpCallback<Void>
	) {
		iqchannels.changeSegment(messageId, callback)
	}

	internal interface ItemClickListener {
		fun onFileClick(url: String, fileName: String)
		fun onImageClick(message: ChatMessage)

		fun onImageFileClick(message: ChatMessage, file: UploadedFile) {}
		fun onButtonClick(message: ChatMessage, singleChoice: SingleChoice)
		fun onActionClick(message: ChatMessage, action: Action)
		fun onMessageLongClick(message: ChatMessage, anchor: View)
		fun fileUploadException(errorMessage: String?)
		fun onReplyMessageClick(message: ChatMessage)
	}
}
