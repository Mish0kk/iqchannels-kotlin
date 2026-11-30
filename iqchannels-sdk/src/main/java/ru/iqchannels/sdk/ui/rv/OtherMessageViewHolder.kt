package ru.iqchannels.sdk.ui.rv

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Html
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.text.util.Linkify
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLinks
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.annotation.ColorRes
import androidx.constraintlayout.helper.widget.Flow
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.LayoutParams
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.GranularRoundedCorners
import io.noties.markwon.Markwon
import java.text.DateFormat
import java.text.DecimalFormat
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.R
import ru.iqchannels.sdk.applyIQStyles
import ru.iqchannels.sdk.databinding.ItemOtherMessageBinding
import ru.iqchannels.sdk.http.HttpCallback
import ru.iqchannels.sdk.schema.Action
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.schema.ChatPayloadType
import ru.iqchannels.sdk.schema.FileValidState
import ru.iqchannels.sdk.schema.Product
import ru.iqchannels.sdk.schema.ProductOfferState
import ru.iqchannels.sdk.schema.Rating
import ru.iqchannels.sdk.schema.RatingPollClientAnswerInput
import ru.iqchannels.sdk.schema.RatingState
import ru.iqchannels.sdk.schema.SingleChoice
import ru.iqchannels.sdk.schema.UploadedFile
import ru.iqchannels.sdk.setBackgroundDrawable
import ru.iqchannels.sdk.setBackgroundStyle
import ru.iqchannels.sdk.styling.IQStyles
import ru.iqchannels.sdk.styling.Text
import ru.iqchannels.sdk.ui.ActionsAdapter
import ru.iqchannels.sdk.ui.ButtonsAdapter
import ru.iqchannels.sdk.ui.ChatMessagesAdapter
import ru.iqchannels.sdk.ui.Colors
import ru.iqchannels.sdk.ui.UiUtils
import ru.iqchannels.sdk.ui.UiUtils.getRatingScaleMaxValue
import ru.iqchannels.sdk.ui.widgets.DropDownButton
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.ui.widgets.toPx
import java.util.regex.Pattern
import kotlin.math.roundToInt

interface RatingPollListener {
	fun onRatingPollAnswersSend(
		answers: List<RatingPollClientAnswerInput>,
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>
	)
	fun onRatingPollIgnored(
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>
	)
	fun onRatingPollFinished(rating: Rating, value: Int?): Boolean
	fun onRatingRenderQuestion()
}

interface ChangeSegmentListener {
	fun onChangeSegment(
		messageId: Long,
		callback: HttpCallback<Void>
	)
}


internal class OtherMessageViewHolder(
	private val binding: ItemOtherMessageBinding,
	private val itemClickListener: ChatMessagesAdapter.ItemClickListener
) : ViewHolder(binding.root), RatingPollListener, ChangeSegmentListener {

	private val dateFormat: DateFormat =
		android.text.format.DateFormat.getDateFormat(binding.root.context)
	private val timeFormat: DateFormat =
		android.text.format.DateFormat.getTimeFormat(binding.root.context)

	fun bind(message: ChatMessage, isPreviousFromOtherUser: Boolean, rootViewDimens: Pair<Int, Int>, markwon: Markwon) =
		with(binding) {
			val adapter = bindingAdapter as? ChatMessagesAdapter ?: return@with

			(root.layoutParams as? RecyclerView.LayoutParams)?.let { params ->
				val density = root.resources.displayMetrics.density
				params.topMargin = if (message.AutoGreeting) (30 * density).toInt() else 0
				root.layoutParams = params
			}

			// Day
			if (adapter.isNewDay(bindingAdapterPosition) && message.Payload !== ChatPayloadType.TYPING) {
				date.text = message.Date?.let { msgDate ->
					if (android.text.format.DateUtils.isToday(msgDate.time)) {
						IQChannelsLanguage.iqChannelsLanguage.today
					} else {
						dateFormat.format(msgDate)
					}
				}

				date.visibility = View.VISIBLE
				date.applyIQStyles(IQStyles.iqChannelsStyles?.chat?.dateText)
			} else {
				date.visibility = View.GONE
			}

			if (isPreviousFromOtherUser){
				other.setPadding(0, 0, 0, 30)
			} else {
				other.setPadding(0, 0, 0, 0)
			}

			val groupStart = adapter.isGroupStart(bindingAdapterPosition)
//			val groupEnd = adapter.isGroupEnd(bindingAdapterPosition)
			other.visibility = View.VISIBLE

			otherImageSrc.setOnClickListener { adapter.onImageClicked(bindingAdapterPosition) }
			tvOtherFileName.setOnClickListener { adapter.onTextMessageClicked(bindingAdapterPosition) }

			// Name and avatar
			val user = message.User
			if (groupStart && user != null && message.Rating == null) {
				val name = user.DisplayName
				val letter = if (name?.isEmpty() == true) "" else name?.substring(0, 1)
				otherName.text = name
				otherName.visibility = View.VISIBLE
				otherAvatar.visibility = View.VISIBLE
				val avatarUrl = user.AvatarUrl
				val iconOperator = IQStyles.iqChannelsStyles?.chat?.iconOperator
				if (!avatarUrl.isNullOrEmpty()) {
					// Avatar image
					otherAvatarText.visibility = View.GONE
					otherAvatarImage.visibility = View.VISIBLE
					val glideUrl = GlideUrl(
						avatarUrl,
						LazyHeaders.Builder()
							.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
							.build()
					)
					Glide.with(root.context)
						.load(glideUrl)
						.placeholder(R.drawable.avatar_placeholder)
						.circleCrop()
						.into(otherAvatarImage)
				} else if (!iconOperator.isNullOrEmpty()){
					// Icon operator
					otherAvatarText.visibility = View.GONE
					otherAvatarImage.visibility = View.VISIBLE
					val glideUrl = GlideUrl(
						iconOperator,
						LazyHeaders.Builder()
							.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
							.build()
					)
					Glide.with(root.context)
						.load(glideUrl)
						.placeholder(R.drawable.avatar_placeholder)
						.circleCrop()
						.into(otherAvatarImage)
				} else{
					// Avatar circle with a letter inside
					otherAvatarImage.visibility = View.GONE
					otherAvatarText.visibility = View.VISIBLE
					otherAvatarText.text = letter
					otherAvatarText.setBackgroundColor(Colors.paletteColor(letter))
				}
			} else {
				otherName.visibility = View.GONE
				otherAvatar.visibility = View.INVISIBLE
			}

			// Time
//			if (groupEnd && message.Date != null) {
			otherDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
//				otherDate.visibility = View.VISIBLE
//			} else {
//				otherDate.visibility = View.GONE
//			}

			run {
				IQStyles.iqChannelsStyles?.messages?.backgroundOperator
					?.let {
						otherMsgContainer.setBackgroundDrawable(it, R.drawable.other_msg_bg)
					}
				IQStyles.iqChannelsStyles?.rating?.backgroundContainer
					?.let { rating.root.setBackgroundDrawable(it, R.drawable.other_msg_bg) }

				otherText.setTextColor(Colors.textColor())
				otherText.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.textOperator)
				otherDate.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.textTimeOperator)
				otherName.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.textUp)

				otherReply.tvSenderName.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.replySenderTextOperator)
				otherReply.tvText.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.replyTextOperator)
				otherReply.tvFileName.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.replyTextOperator)

				tvOtherFileSize.applyIQStyles(IQStyles.iqChannelsStyles?.messageFile?.textFileSizeOperator)
				tvOtherFileName.applyIQStyles(IQStyles.iqChannelsStyles?.messageFile?.textFilenameOperator)

				IQStyles.iqChannelsStyles?.messageFile?.iconFileOperator?.let {
					val glideUrl = GlideUrl(
						it,
						LazyHeaders.Builder()
							.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
							.build()
					)
					Glide.with(root.context)
						.load(glideUrl)
						.into(ivFile)
				} ?: run {
					ivFile.imageTintList = ColorStateList.valueOf(
						ContextCompat.getColor(root.context, R.color.other_file_icon)
					)
				}
			}

			// Reset the visibility.
			run {
				clTexts.visibility = View.GONE
				otherText.visibility = View.GONE
				tvOtherFileName.visibility = View.GONE
				ivFile.visibility = View.GONE
				tvOtherFileSize.visibility = View.GONE
				otherImageFrame.visibility = View.GONE
				rating.root.visibility = View.GONE
				otherReply.visibility = View.GONE
				rvButtons.visibility = View.GONE
				clDropdownBtns.visibility = View.GONE
				rvCardButtons.visibility = View.GONE
				llProductButtons.visibility = View.GONE
				llProductButtons.removeAllViews()
				ratingPoll.root.visibility = View.GONE
				changeSegment.root.visibility = View.GONE

				(otherFileTexts.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
					params.width = ConstraintLayout.LayoutParams.WRAP_CONTENT
					otherFileTexts.layoutParams = params
				}

				(otherText.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
					params.width = ConstraintLayout.LayoutParams.WRAP_CONTENT
					otherText.layoutParams = params
				}
			}

			val file = message.File
			val msgRating = message.Rating
			val msgTransfer = message.TransferToChannel
			if (!message.Files.isNullOrEmpty() && (message.Files?.size ?: 0) > 1) {
				showFilesList(message)
			} else if (file != null) {
				when (message.File?.State) {
					FileValidState.Rejected -> showFileStateMsg(
						IQChannelsLanguage.iqChannelsLanguage.textFileStateRejected,
						R.color.red,
						IQStyles.iqChannelsStyles?.messages?.textFileStateRejectedOperator
					)

					FileValidState.OnChecking -> showApprovedState(message, file, rootViewDimens, markwon)

					FileValidState.SentForChecking -> showFileStateMsg(
						IQChannelsLanguage.iqChannelsLanguage.textFileStateSentForCheck,
						R.color.blue,
						IQStyles.iqChannelsStyles?.messages?.textFileStateSentForCheckingOperator
					)

					FileValidState.CheckError -> showFileStateMsg(
						IQChannelsLanguage.iqChannelsLanguage.textFileStateCheckError,
						R.color.red,
						IQStyles.iqChannelsStyles?.messages?.textFileStateCheckErrorOperator
					)

					else -> showApprovedState(message, file, rootViewDimens, markwon)
				}
			} else if (msgRating != null) {
				message.System = true
				applySessionSeparatorMargins()
				if (msgRating.State == RatingState.POLL && msgRating.RatingPoll != null) {
					showRatingPoll(msgRating, ratingPoll)
				} else {
					showRating(msgRating, rating)
				}
			} else if (msgTransfer != null) {
				message.System = true
				showChangeSegmentMessage(message, changeSegment)
			} else {
				clTexts.visibility = View.VISIBLE
				otherText.visibility = View.VISIBLE

				val text = message.Text.orEmpty()

				val htmlText = text.replace("\n", "<br>")

				val spanned = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
					Html.fromHtml(htmlText, Html.FROM_HTML_MODE_LEGACY)
				} else {
					@Suppress("DEPRECATION")
					Html.fromHtml(htmlText)
				}

				val spannable = SpannableStringBuilder(spanned)

				val htmlUrlSpans = spannable.getSpans(
					0,
					spannable.length,
					URLSpan::class.java
				).map {
					Triple(
						it,
						spannable.getSpanStart(it),
						spannable.getSpanEnd(it)
					)
				}

				Linkify.addLinks(spannable, Linkify.WEB_URLS)

				htmlUrlSpans.forEach { (span, start, end) ->
					spannable.getSpans(start, end, URLSpan::class.java).forEach {
						spannable.removeSpan(it)
					}

					spannable.setSpan(
						span,
						start,
						end,
						Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
					)
				}

				val phonePattern = Pattern.compile("7\\d{10}")
				Linkify.addLinks(spannable, phonePattern, "tel:")

				ru.iqchannels.sdk.analytics.replaceUrlSpansWithTracking(spannable, message)
				otherText.text = spannable
				otherText.movementMethod = LinkMovementMethod.getInstance()
				otherText.linksClickable = true
			}
			val lp = LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.WRAP_CONTENT,
				LinearLayout.LayoutParams.WRAP_CONTENT
			)
			clTexts.layoutParams = lp

			// Reply message (attached message)
			val replyToMessageId = message.ReplyToMessageId
			if (replyToMessageId != null && replyToMessageId > 0) {
				val replyMsg = adapter.findMessage(message)
				if (replyMsg != null) {
					otherReply.showReplyingMessage(replyMsg)
					otherReply.setCloseBtnVisibility(View.GONE)

					IQStyles.iqChannelsStyles?.messages?.replyLeftLineOperator?.getColorInt(root.context)?.let {
						otherReply.setVerticalDividerColorInt(it)
					}
					otherReply.layoutParams = LinearLayout.LayoutParams(
						LinearLayout.LayoutParams.WRAP_CONTENT,
						LinearLayout.LayoutParams.WRAP_CONTENT
					)

					syncReplyAndTextWidths(rootViewDimens.first)

					otherReply.setOnClickListener {
						itemClickListener.onReplyMessageClick(replyMsg)
					}
				}
			}

			// buttons
			val singleChoices = message.SingleChoices
			if (((message.Payload == ChatPayloadType.SINGLE_CHOICE) && !singleChoices.isNullOrEmpty())) {
				val isDropDown = message.IsDropDown
				if (isDropDown != null && isDropDown) {
					if (adapter.isLast(message)) {
						val flow = Flow(itemView.context)
						flow.layoutParams = ViewGroup.LayoutParams(
							ViewGroup.LayoutParams.MATCH_PARENT,
							ViewGroup.LayoutParams.WRAP_CONTENT
						)
						flow.setHorizontalStyle(Flow.CHAIN_PACKED)
						flow.setHorizontalAlign(Flow.HORIZONTAL_ALIGN_END)
						flow.setHorizontalGap(UiUtils.toPx(4))
						flow.setVerticalGap(UiUtils.toPx(4))
						flow.setWrapMode(Flow.WRAP_CHAIN)
						flow.setHorizontalBias(1f)
						clDropdownBtns.removeAllViews()
						clDropdownBtns.addView(flow)

						for (singleChoice: SingleChoice in singleChoices) {
							val btn = DropDownButton(itemView.context).apply {
								setBackgroundStyle(
									IQStyles.iqChannelsStyles?.singleChoiceBtnStyles?.backgroundIvr,
									IQStyles.iqChannelsStyles?.singleChoiceBtnStyles?.borderIvr,
									android.R.color.transparent,
									R.color.drop_down_btn_border,
									1,
									10f
								)

								applyIQStyles(IQStyles.iqChannelsStyles?.singleChoiceBtnStyles?.textIvr)
							}
							btn.id = View.generateViewId()
							btn.setSingleChoice(singleChoice)
							btn.setOnClickListener { _ ->
								itemClickListener.onButtonClick(
									message,
									singleChoice
								)
							}
							clDropdownBtns.addView(btn)
							flow.addView(btn)
						}
						clDropdownBtns.visibility = View.VISIBLE
					}
				} else {
					val screenWidth = itemView.resources.displayMetrics.widthPixels

					val params = rvButtons.layoutParams
					params.width = (screenWidth * 0.7f).toInt()
					rvButtons.layoutParams = params


					val buttonsAdapter = ButtonsAdapter(object : ButtonsAdapter.ClickListener {
						override fun onClick(item: SingleChoice) {
							itemClickListener.onButtonClick(message, item)
						}
					})
					buttonsAdapter.setItems(
						message.SingleChoices?.filter { it.Deleted != true }
					)

					if(buttonsAdapter.itemCount != 0) {
						rvButtons.adapter = buttonsAdapter
						rvButtons.visibility = View.VISIBLE
					}
				}
			} else if ((((message.Payload == ChatPayloadType.CARD) || ((message.Payload == ChatPayloadType.CAROUSEL)))
						&& (message.Actions != null) && message.Actions?.isNotEmpty() == true)
			) {
				val actionsAdapter = ActionsAdapter(object : ActionsAdapter.ClickListener {
					override fun onClick(item: Action) {
						itemClickListener.onActionClick(
							message, item
						)
					}
				})

				actionsAdapter.setItems(message.Actions)
				rvCardButtons.adapter = actionsAdapter
				rvCardButtons.visibility = View.VISIBLE
			} else if (message.Payload == ChatPayloadType.PRODUCT
				&& message.Product != null
				&& message.ProductOfferState == ProductOfferState.PENDING
			) {
				renderProductButtons(message)
			}

			binding.root.setOnLongClickListener {
				itemClickListener.onMessageLongClick(message, otherText)
				true
			}
			otherText.setOnLongClickListener {
				itemClickListener.onMessageLongClick(message, otherText)
				true
			}
		}

	private fun renderProductButtons(message: ChatMessage) = with(binding) {
		val product = message.Product ?: return
		llProductButtons.removeAllViews()

		val screenWidth = root.resources.displayMetrics.widthPixels
		llProductButtons.layoutParams = llProductButtons.layoutParams.apply {
			width = (screenWidth * 0.7f).toInt()
		}

		val acceptText = if (product.PeriodicPaymentPrice == 0L) {
			IQChannelsLanguage.iqChannelsLanguage.productAcceptFree
		} else {
			IQChannelsLanguage.iqChannelsLanguage.productAcceptPrice
				.replace("{{price}}", product.PeriodicPaymentPrice.toString())
				.replace("{{period}}", productPeriodName(product.PeriodicPaymentType))
		}
		val declineText = IQChannelsLanguage.iqChannelsLanguage.productDecline

		llProductButtons.addView(
			createProductButton(acceptText) {
				(bindingAdapter as? ChatMessagesAdapter)?.onProductClicked(
					bindingAdapterPosition,
					true
				)
			}
		)
		llProductButtons.addView(
			createProductButton(declineText) {
				(bindingAdapter as? ChatMessagesAdapter)?.onProductClicked(
					bindingAdapterPosition,
					false
				)
			}
		)
		llProductButtons.visibility = View.VISIBLE
	}

	private fun productPeriodName(periodicPaymentType: String?): String {
		return when (periodicPaymentType) {
			"year" -> "год"
			"month" -> "месяц"
			"day" -> "день"
			else -> ""
		}
	}

	private fun createProductButton(text: String, onClick: () -> Unit): Button {
		val button = Button(binding.root.context)
		button.layoutParams = LinearLayout.LayoutParams(
			LinearLayout.LayoutParams.MATCH_PARENT,
			LinearLayout.LayoutParams.WRAP_CONTENT
		).apply {
			setMargins(0, UiUtils.toPx(5), 0, 0)
		}
		button.minHeight = 0
		button.minimumHeight = 0
		button.setPadding(0, UiUtils.toPx(8), 0, UiUtils.toPx(8))
		button.setBackgroundStyle(
			IQStyles.iqChannelsStyles?.singleChoiceBtnStyles?.backgroundButton,
			IQStyles.iqChannelsStyles?.singleChoiceBtnStyles?.borderButton,
			R.color.color_single_choice_btn,
			R.color.color_single_choice_btn_border,
			1,
			4f
		)
		button.setTextColor(
			ContextCompat.getColor(binding.root.context, R.color.light_text_color)
		)
		button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
		button.applyIQStyles(IQStyles.iqChannelsStyles?.singleChoiceBtnStyles?.textButton)
		button.isAllCaps = false
		button.elevation = 0f
		button.stateListAnimator = null
		button.text = text
		button.setOnClickListener { onClick() }
		return button
	}

	private fun syncReplyAndTextWidths(parentWidth: Int) = with(binding) {
		val widthSpec = View.MeasureSpec.makeMeasureSpec(
			parentWidth.takeIf { it > 0 } ?: Resources.getSystem().displayMetrics.widthPixels,
			View.MeasureSpec.EXACTLY
		)
		root.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))

		val targetWidth = maxOf(otherReply.measuredWidth, clTexts.measuredWidth)

		(otherReply.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
			params.width = targetWidth
			otherReply.layoutParams = params
		}

		(clTexts.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
			params.width = targetWidth
			clTexts.layoutParams = params
		}
	}

	private fun onRateButtonTouch(view: View, event: MotionEvent): Boolean {
		if (event.action != MotionEvent.ACTION_DOWN) {
			return false
		}
		val value = getRateButtonValue(view)
		(bindingAdapter as? ChatMessagesAdapter)?.onRateDown(bindingAdapterPosition, value)
		return false
	}

	private fun onRateButtonClick(value: Int) {
		if (value == 0) {
			return
		}

		(bindingAdapter as? ChatMessagesAdapter)?.onRateClicked(bindingAdapterPosition, value)
	}

	override fun onRatingPollAnswersSend(
		answers: List<RatingPollClientAnswerInput>,
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>,
	) {
		(bindingAdapter as? ChatMessagesAdapter)?.onRatingPollAnswersSend(
			answers,
			ratingId,
			pollId,
			callback
		)
	}

	override fun onRatingPollIgnored(
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>
	) {
		(bindingAdapter as? ChatMessagesAdapter)?.onRatingPollIgnored(
			ratingId,
			pollId,
			callback
		)
	}

	override fun onRatingPollFinished(rating: Rating, value: Int?): Boolean {
		val position = bindingAdapterPosition
		if (position == RecyclerView.NO_POSITION) {
			return false
		}

		val adapter = bindingAdapter as? ChatMessagesAdapter
		val message = adapter?.messageForPosition(position)
		if (message?.Rating !== rating) {
			return false
		}

		if (value != null) {
			adapter?.onRatePollClicked(position, value)
		}
		return true
	}

	override fun onRatingRenderQuestion() {
		IQChannels.ratingRenderQuestion()
	}

	override fun onChangeSegment(
		messageId: Long,
		callback: HttpCallback<Void>
	) {
		(bindingAdapter as? ChatMessagesAdapter)?.onChangeSegment(
			messageId,
			callback
		)
	}

	private fun getRateButtonValue(view: View): Int {
		var value = 0
		when (view.id) {
			R.id.rating_rate_1 -> {
				value = 1
			}

			R.id.rating_rate_2 -> {
				value = 2
			}

			R.id.rating_rate_3 -> {
				value = 3
			}

			R.id.rating_rate_4 -> {
				value = 4
			}

			R.id.rating_rate_5 -> {
				value = 5
			}
		}

		return value
	}

	private fun showRatingPoll(
		msgRating: Rating,
		ratingPollBinding: ru.iqchannels.sdk.databinding.ChatRatingPollBinding,
	) = with(binding) {
		IQStyles.iqChannelsStyles?.messages?.backgroundOperator
			?.let {
				rating.root.setBackgroundDrawable(it, R.drawable.other_msg_rating_poll_bg)
			}
		val poll = msgRating.RatingPoll
		val pollViewHolder = RatingPollViewHolder(ratingPollBinding)
		binding.otherAvatar.visibility = View.GONE
		binding.date.visibility = View.GONE
		pollViewHolder.bindPoll(poll!!, msgRating)
		pollViewHolder.setRatingPollListener(this@OtherMessageViewHolder)
		ratingPoll.root.visibility = View.VISIBLE
	}

	@SuppressLint("ClickableViewAccessibility")
	private fun showRating(
		msgRating: Rating,
		rating: ru.iqchannels.sdk.databinding.ChatRatingBinding,
	) = with(binding) {
		binding.otherAvatar.visibility = View.GONE
		binding.date.visibility = View.GONE
		rating.root.visibility = View.VISIBLE
		rating.ratingRate.visibility = View.GONE
		rating.ratingRated.visibility = View.GONE
		rating.ratingRateText.applyIQStyles(IQStyles.iqChannelsStyles?.rating?.ratingTitle)
		rating.ratingRateText.text = msgRating.QuestionText
		rating.btnSendRating.text = IQChannelsLanguage.iqChannelsLanguage.sentRating

		when (msgRating.State) {
			RatingState.FINISHED, RatingState.RATED -> {
				val value = msgRating.Value ?: 0
				val template = IQChannelsLanguage.iqChannelsLanguage.ratingStateRated
				val text = template
					.replace("{{client_rating}}", value.toString())
					.replace("{{max_rating}}", getRatingScaleMaxValue(msgRating).toString())

				rating.ratingRated.visibility = View.VISIBLE
				rating.ratingRated.text = text
				rating.ratingRated.applyIQStyles(IQStyles.iqChannelsStyles?.chat?.systemText)
			}
			RatingState.IGNORED -> {
				rating.ratingRated.visibility = View.VISIBLE
				rating.ratingRated.text = IQChannelsLanguage.iqChannelsLanguage.ratingStateIgnored
				rating.ratingRated.applyIQStyles(IQStyles.iqChannelsStyles?.chat?.systemText)
			}
			RatingState.PENDING -> {
				this.rating.ratingRate.visibility = View.VISIBLE
				val value = msgRating.Value

				IQStyles.iqChannelsStyles?.rating?.sentRating?.let {
					if(value == null){
						val style = IQStyles.iqChannelsStyles?.rating?.sentRating?.backgroundDisabled
						rating.btnSendRating.background = GradientDrawable().apply {
							setColor(style?.color?.getColorInt(root.context) ?: ContextCompat.getColor(root.context, R.color.default_color))
							setStroke(
								style?.border?.size?.toPx?.roundToInt() ?: 0,
								style?.border?.color?.getColorInt(root.context) ?: ContextCompat.getColor(root.context, R.color.default_color)
							)
							cornerRadius = style?.border?.borderRadius?.toPx ?: 12.toPx
						}
					} else {
						val style = IQStyles.iqChannelsStyles?.rating?.sentRating?.backgroundEnabled
						rating.btnSendRating.background = GradientDrawable().apply {
							setColor(style?.color?.getColorInt(root.context) ?: ContextCompat.getColor(root.context, R.color.default_color))
							setStroke(
								style?.border?.size?.toPx?.roundToInt() ?: 0,
								style?.border?.color?.getColorInt(root.context) ?: ContextCompat.getColor(root.context, R.color.default_color)
							)
							cornerRadius = style?.border?.borderRadius?.toPx ?: 12.toPx
						}
					}
				}

				val ratingButtons = arrayOf(
					this.rating.ratingRate1,
					this.rating.ratingRate2,
					this.rating.ratingRate3,
					this.rating.ratingRate4,
					this.rating.ratingRate5
				)
				for (i in ratingButtons.indices) {
					val button = ratingButtons[i]
					if ((value ?: 0) >= i + 1) {
						IQStyles.iqChannelsStyles?.rating?.fullStar?.let {
							val glideUrl = GlideUrl(
								it,
								LazyHeaders.Builder()
									.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
									.build()
							)
							Glide.with(root.context)
								.load(glideUrl)
								.into(button)
						} ?: run {
							button.setImageResource(R.drawable.star_filled)
						}
					} else {
						IQStyles.iqChannelsStyles?.rating?.emptyStar?.let {
							val glideUrl = GlideUrl(
								it,
								LazyHeaders.Builder()
									.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
									.build()
							)
							Glide.with(root.context)
								.load(glideUrl)
								.into(button)
						} ?: run {
							button.setImageResource(R.drawable.star_empty)
						}
					}
				}

				for (button: ImageButton in ratingButtons) {
					button.setOnTouchListener { view, motionEvent ->
						IQStyles.iqChannelsStyles?.rating?.sentRating?.let {
							val style = IQStyles.iqChannelsStyles?.rating?.sentRating?.backgroundEnabled
							rating.btnSendRating.background = GradientDrawable().apply {
								setColor(
									style?.color?.getColorInt(root.context) ?: ContextCompat.getColor(root.context,
										R.color.default_color
									)
								)
								setStroke(
									style?.border?.size?.toPx?.roundToInt() ?: 0,
									style?.border?.color?.getColorInt(root.context)
										?: ContextCompat.getColor(root.context, R.color.default_color)
								)
								cornerRadius = style?.border?.borderRadius?.toPx ?: 12.toPx
							}
						}

						onRateButtonTouch(
							view,
							motionEvent
						)
					}
				}

				msgRating.Value?.takeIf { it > 0 }?.let { rate ->
					this.rating.btnSendRating.isEnabled = msgRating.Sent != true
					this.rating.btnSendRating.setOnClickListener {
						onRateButtonClick(rate)
					}
				}

				run {
					if (rating.btnSendRating.isEnabled) {
						rating.btnSendRating.applyIQStyles(
							IQStyles.iqChannelsStyles?.rating?.sentRating?.textEnabled
						)
					} else {
						rating.btnSendRating.applyIQStyles(
							IQStyles.iqChannelsStyles?.rating?.sentRating?.textDisabled
						)
					}
				}
			}
			else -> {
				rating.root.visibility = View.GONE
			}
		}
	}

	private fun applySessionSeparatorMargins() {
		val density = binding.root.resources.displayMetrics.density
		val margin = (16 * density).toInt()

		val views = listOf(binding.rating.root, binding.ratingPoll.root)
		views.forEach { view ->
			(view.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
				params.topMargin = margin
				params.bottomMargin = margin
				view.layoutParams = params
			}
		}
	}

	private fun showFilesList(message: ChatMessage) {
		binding.apply {
			clTexts.visibility = View.VISIBLE
			ivFile.visibility = View.GONE
			otherFileTexts.visibility = View.VISIBLE
			tvOtherFileName.visibility = View.GONE
			tvOtherFileSize.visibility = View.GONE

			MultiFilesView.render(
				otherFileTexts,
				message,
				message.Files.orEmpty(),
				isMy = false,
				itemClickListener
			)

			if (!message.Text.isNullOrEmpty()) {
				otherText.visibility = View.VISIBLE
				otherText.text = message.Text
			} else {
				otherText.visibility = View.GONE
			}
		}
	}

	@Suppress("UNUSED_PARAMETER")
	private fun showApprovedState(
		message: ChatMessage,
		file: UploadedFile,
		rootViewDimens: Pair<Int, Int>,
		markwon: Markwon
	) {
		binding.apply {
			MultiFilesView.clear(otherFileTexts)
			val text = message.Text
			if (!text.isNullOrEmpty()) {
				clTexts.visibility = View.VISIBLE
				otherText.visibility = View.VISIBLE

				val htmlText = text.replace("\n", "<br>")

				val spanned = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
					Html.fromHtml(htmlText, Html.FROM_HTML_MODE_LEGACY)
				} else {
					@Suppress("DEPRECATION")
					Html.fromHtml(htmlText)
				}

				val spannable = SpannableStringBuilder(spanned)

				val htmlUrlSpans = spannable.getSpans(
					0,
					spannable.length,
					URLSpan::class.java
				).map {
					Triple(
						it,
						spannable.getSpanStart(it),
						spannable.getSpanEnd(it)
					)
				}

				Linkify.addLinks(spannable, Linkify.WEB_URLS)

				htmlUrlSpans.forEach { (span, start, end) ->
					spannable.getSpans(start, end, URLSpan::class.java).forEach {
						spannable.removeSpan(it)
					}

					spannable.setSpan(
						span,
						start,
						end,
						Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
					)
				}

				val phonePattern = Pattern.compile("7\\d{10}")
				Linkify.addLinks(spannable, phonePattern, "tel:")

				ru.iqchannels.sdk.analytics.replaceUrlSpansWithTracking(spannable, message)
				otherText.text = spannable
				otherText.movementMethod = LinkMovementMethod.getInstance()
				otherText.linksClickable = true
			} else {
				otherText.visibility = View.GONE
			}


			val imageUrl = file.imageUrl ?: file.ImagePreviewUrl
			if (imageUrl != null) {
				val size = Utils.computeImageSizeFromFile(file, rootViewDimens, false)
				otherImageFrame.visibility = View.VISIBLE

				tvOtherFileName.visibility = View.GONE
				tvOtherFileSize.visibility = View.GONE
				ivFile.visibility = View.GONE

				val withText = !text.isNullOrEmpty()
				if (withText) {
					clTexts.setPadding(
						clTexts.paddingLeft,
						0,
						clTexts.paddingRight,
						clTexts.paddingBottom
					)

					(otherText.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
						params.width = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
						otherText.layoutParams = params
					}
				}

				otherImageFrame.layoutParams.width = size[0]
				otherImageFrame.layoutParams.height = size[1]
				otherImageFrame.requestLayout()
				val radius = UiUtils.toPx(12).toFloat()

				val glideUrl = GlideUrl(
					imageUrl,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(otherImageFrame.context)
					.load(glideUrl)
					.transform(
						CenterCrop(),
						GranularRoundedCorners(
							radius,
							radius,
							if (withText) 0f else radius,
							if (withText) 0f else radius,
						)
					)
					.into(otherImageSrc)
				otherImageSrc.post {
					val layoutParams: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
						otherImageFrame.width,
						LinearLayout.LayoutParams.WRAP_CONTENT
					)
					layoutParams.setMargins(0, 0, UiUtils.toPx(40), 0)
					clTexts.layoutParams = layoutParams
				}
				val showImgFlags = message.Text == null || message.Text == ""
				if (showImgFlags) {
					otherImgDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
					otherImgDate.visibility = if (message.Date != null) View.VISIBLE else View.GONE
					otherImgReceived.visibility = if (message.Received) View.VISIBLE else View.GONE
					otherImgRead.visibility = if (message.Read) View.VISIBLE else View.GONE
					val isRead = message.Read
					otherImgRead.isVisible = isRead
					otherImgReceived.isVisible = !isRead && message.Received == true
				}
				otherImgFlags.isVisible = showImgFlags
			} else {
				otherImageFrame.visibility = View.GONE
				clTexts.visibility = View.VISIBLE
				clTexts.setPadding(
					clTexts.paddingLeft,
					UiUtils.toPx(8),
					clTexts.paddingRight,
					clTexts.paddingBottom
				)

				(otherFileTexts.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
					params.width = ConstraintLayout.LayoutParams.WRAP_CONTENT
					otherFileTexts.layoutParams = params
				}

				tvOtherFileName.visibility = View.VISIBLE
				tvOtherFileSize.visibility = View.VISIBLE
				ivFile.visibility = View.VISIBLE
				tvOtherFileName.text = file.Name
				if (file.Size > 0) {
					tvOtherFileSize.visibility = View.VISIBLE
					val sizeKb = (file.Size / 1024).toFloat()
					var sizeMb = 0f
					if (sizeKb > 1024) {
						sizeMb = sizeKb / 1024
					}
					val str: String
					val fileSize: String
					if (sizeMb > 0) {
						str = "mb"
						val df = DecimalFormat("0.00")
						fileSize = df.format(sizeMb.toDouble())
					} else {
						str = "kb"
						val df = DecimalFormat("0.00")
						fileSize = df.format(sizeKb.toDouble())
					}
					tvOtherFileSize.text = "$fileSize $str"
				} else {
					tvOtherFileSize.text = null
				}
			}
		}
	}

	@Suppress("UNUSED_PARAMETER")
	private fun ItemOtherMessageBinding.showFileStateMsg(
		message: String,
		@ColorRes colorRes: Int,
		text: Text?
	) {
		otherImageFrame.visibility = View.GONE
		clTexts.visibility = View.VISIBLE
		clTexts.setPadding(
			clTexts.paddingLeft,
			UiUtils.toPx(8),
			clTexts.paddingRight,
			clTexts.paddingBottom
		)
		otherText.visibility = View.VISIBLE
		otherText.setTextColor(
			ContextCompat.getColor(root.context, colorRes)
		)
		otherText.applyIQStyles(text)
	}



	private fun showChangeSegmentMessage(
		message: ChatMessage,
		changeSegmentBinding: ru.iqchannels.sdk.databinding.ChatChangeSegmentBinding,
	) = with(binding) {
		IQStyles.iqChannelsStyles?.messages?.backgroundOperator
			?.let {
				rating.root.setBackgroundDrawable(it, R.drawable.other_msg_rating_poll_bg)
			}
		val changeSegmentViewHolder = ChangeSegmentViewHolder(changeSegmentBinding)

		binding.otherAvatar.visibility = View.GONE
		binding.date.visibility = View.GONE
		changeSegmentViewHolder.bind(message)
		changeSegmentViewHolder.setChangeSegmentListener(this@OtherMessageViewHolder)
		changeSegment.root.visibility = View.VISIBLE
	}
}