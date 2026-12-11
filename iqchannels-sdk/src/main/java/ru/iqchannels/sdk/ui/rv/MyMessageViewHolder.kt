package ru.iqchannels.sdk.ui.rv

import android.app.Activity
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.webkit.MimeTypeMap
import android.os.Build
import android.text.Html
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.text.util.Linkify
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLinks
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import java.text.DateFormat
import java.text.DecimalFormat
import kotlin.math.roundToInt
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.R
import ru.iqchannels.sdk.applyIQStyles
import ru.iqchannels.sdk.databinding.ItemMyMessageBinding
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.schema.ChatPayloadType
import ru.iqchannels.sdk.schema.FileValidState
import ru.iqchannels.sdk.setBackgroundDrawable
import ru.iqchannels.sdk.styling.IQStyles
import ru.iqchannels.sdk.styling.Text
import ru.iqchannels.sdk.ui.ChatMessagesAdapter
import ru.iqchannels.sdk.ui.widgets.toPx
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.schema.ChatMessageForm
import java.util.regex.Pattern


internal class MyMessageViewHolder(
	private val binding: ItemMyMessageBinding,
	private val itemClickListener: ChatMessagesAdapter.ItemClickListener
) : ViewHolder(binding.root) {

	private val dateFormat: DateFormat =
		android.text.format.DateFormat.getDateFormat(binding.root.context)
	private val timeFormat: DateFormat =
		android.text.format.DateFormat.getTimeFormat(binding.root.context)

	fun bind(message: ChatMessage, rootViewDimens: Pair<Int, Int>) = with(binding) {
		my.visibility = View.VISIBLE

		val adapter = bindingAdapter as? ChatMessagesAdapter ?: return@with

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

		myImageSrc.setOnClickListener { adapter.onImageClicked(bindingAdapterPosition) }
		tvMyFileName.setOnClickListener {
			adapter.onTextMessageClicked(
				bindingAdapterPosition
			)
		}

		myUpload.setOnClickListener { adapter.onUploadCancelClicked(bindingAdapterPosition) }
		myImgUploadOverlay.setOnClickListener { adapter.onUploadCancelClicked(bindingAdapterPosition) }

		// Time
		if (message.Sending) {
			mySending.visibility = View.VISIBLE
			myDate.visibility = View.INVISIBLE
			myReceived.visibility = View.GONE
			myRead.visibility = View.GONE
			myDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
		} else {
			mySending.visibility = View.GONE
			myDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
			myDate.visibility = if (message.Date != null) View.VISIBLE else View.GONE
			myReceived.visibility = if (message.Id > 0 && !message.Read) View.VISIBLE else View.GONE
			myRead.visibility = if (message.Read) View.VISIBLE else View.GONE
		}

		// Error icon
		if (message.Error) {
			IQStyles.iqChannelsStyles?.messages?.errorBackground
				?.let {
					val background = errorIcon.background.mutate() as GradientDrawable
					background.setColor(it.getColorInt(root.context))
				}

			errorIcon.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.errorIcon)

			errorIcon.visibility = View.VISIBLE
		} else {
			errorIcon.visibility = View.GONE
		}

		run {
			IQStyles.iqChannelsStyles?.messages?.backgroundClient
				?.let {
					myMsgContainer.setBackgroundDrawable(it, R.drawable.my_msg_bg)
				}

			myText.setTextColor(
				ContextCompat.getColor(
					root.context,
					R.color.my_text_color
				)
			)

			myText.applyIQStyles(
				IQStyles.iqChannelsStyles?.messages?.textClient
			)

			myDate.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.textTimeClient)

			IQStyles.iqChannelsStyles?.messages?.checkmarkRead
				?.let {
					myRead.setColorFilter(it.getColorInt(binding.root.context))
				}
			IQStyles.iqChannelsStyles?.messages?.checkmarkReceived
				?.let {
					myReceived.setColorFilter(it.getColorInt(binding.root.context))
				}
			IQStyles.iqChannelsStyles?.messages?.sending
				?.let {
					mySending.setIndicatorColor(it.getColorInt(binding.root.context))
				}

			myReply.tvSenderName.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.replySenderTextClient)
			myReply.tvText.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.replyTextClient)
			myReply.tvFileName.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.replyTextClient)

			tvMyFileSize.applyIQStyles(IQStyles.iqChannelsStyles?.messageFile?.textFileSizeClient)
			tvMyFileName.applyIQStyles(IQStyles.iqChannelsStyles?.messageFile?.textFilenameClient)

			IQStyles.iqChannelsStyles?.messageFile?.iconFileClient?.let {
				val glideUrl = GlideUrl(
					it,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(root.context)
					.load(glideUrl)
					.into(ivFile)
			}

			errorIcon.setOnClickListener { view ->
				showPopupMenu(view, message)
			}
		}

		// Reset the visibility.
		run {
			clTextsMy.visibility = View.GONE
			tvMyFileName.visibility = View.GONE
			tvMyFileSize.visibility = View.GONE
			ivFile.isVisible = false
			myFileTexts.visibility = View.GONE
			myImgUploadOverlay.isVisible = false

			(myText.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
				params.width = ConstraintLayout.LayoutParams.WRAP_CONTENT
				myText.layoutParams = params
			}

			(myFileTexts.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
				params.width = ConstraintLayout.LayoutParams.WRAP_CONTENT
				myFileTexts.layoutParams = params
			}
		}


		// Message
		if (message.Upload != null) {
			myUpload.visibility = View.VISIBLE

			if (message.UploadExc != null) {
				myUpload.visibility = View.GONE
			}

			val file = message.Upload ?: return@with

			val ext = MimeTypeMap.getFileExtensionFromUrl(file.absolutePath)
			val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
			if (mime != null && mime.startsWith("image/")) {
				myUpload.visibility = View.GONE

				ivFile.isVisible = false
				tvMyFileName.visibility = View.GONE
				tvMyFileSize.visibility = View.GONE
				myFileTexts.visibility = View.GONE

				if (!message.Text.isNullOrEmpty()) {
					clTextsMy.visibility = View.VISIBLE
					myText.visibility = View.VISIBLE
					myFlags.isVisible = true
					myImgFlags.isVisible = false
					myDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
					myDate.visibility = if (message.Date != null) View.VISIBLE else View.GONE
					myReceived.visibility = View.GONE
					myRead.visibility = View.GONE

					(myText.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
						params.width = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
						myText.layoutParams = params
					}
				} else {
					clTextsMy.visibility = View.GONE
					myText.visibility = View.GONE
					myFlags.isVisible = false

					myImgFlags.isVisible = true
					myImgDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
					myImgDate.visibility = if (message.Date != null) View.VISIBLE else View.GONE
					myImgReceived.visibility = View.GONE
					myImgRead.visibility = View.GONE
				}

				myImgUploadOverlay.isVisible = message.UploadExc == null
				val options = BitmapFactory.Options().apply {
					inJustDecodeBounds = true
				}
				BitmapFactory.decodeFile(file.absolutePath, options)
				if (options.outWidth > 0 && options.outHeight > 0) {
					val imageSize = Utils.computeImageSize(
						options.outWidth, options.outHeight, rootViewDimens, true
					)
					val params = myImageFrame.layoutParams as LinearLayout.LayoutParams
					params.width = imageSize[0]
					params.height = imageSize[1]
					params.gravity = Gravity.CENTER_HORIZONTAL
					myImageFrame.layoutParams = params
				}
				myImageFrame.visibility = View.VISIBLE
				myImageFrame.requestLayout()

				val context = root.context
				val activityDestroyed = context is Activity &&
					(context.isDestroyed || context.isFinishing)
				if (!activityDestroyed) {
					Glide.with(context)
						.load(file)
						.transform(
							CenterCrop(),
							RoundedCorners(11.toPx.roundToInt())
						)
						.into(myImageSrc)
				}
			} else {
				clTextsMy.visibility = View.VISIBLE
				myImageFrame.visibility = View.GONE

				(myFileTexts.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
					params.width = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
					myFileTexts.layoutParams = params
				}

				tvMyFileName.visibility = View.VISIBLE
				tvMyFileName.text = file.name
				myFileTexts.visibility = View.VISIBLE
				val size = file.length()

				showFileSize(size)
			}

			myText.text = message.Text
		} else if (!message.Files.isNullOrEmpty() && (message.Files?.size ?: 0) > 1) {
			showFilesList(message)
		} else if (message.File != null) {
			when (message.File?.State) {
				FileValidState.Rejected -> showFileStateMsg(
					IQChannelsLanguage.iqChannelsLanguage.textFileStateRejected,
					R.color.red,
					IQStyles.iqChannelsStyles?.messages?.textFileStateRejectedClient
				)

				FileValidState.OnChecking -> showApprovedFile(message, rootViewDimens)

				FileValidState.SentForChecking -> showFileStateMsg(
					IQChannelsLanguage.iqChannelsLanguage.textFileStateSentForCheck,
					R.color.blue,
					IQStyles.iqChannelsStyles?.messages?.textFileStateSentForCheckingClient
				)

				FileValidState.CheckError -> showFileStateMsg(
					IQChannelsLanguage.iqChannelsLanguage.textFileStateCheckError,
					R.color.red,
					IQStyles.iqChannelsStyles?.messages?.textFileStateCheckErrorClient
				)

				else -> showApprovedFile(message, rootViewDimens)
			}
		} else {
			myImageFrame.visibility = View.GONE
			myUpload.visibility = View.GONE
			clTextsMy.visibility = View.VISIBLE
			myText.visibility = View.VISIBLE

		val rawText = message.Text.orEmpty()

		val htmlText = HtmlCompat.fromHtml(
		rawText.replace("\n", "<br>"),
		HtmlCompat.FROM_HTML_MODE_LEGACY
		)

			val spannable = SpannableStringBuilder(htmlText)

			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
				val textClassifier = myText.context
					.getSystemService(TextClassificationManager::class.java)
					.textClassifier

				val request = TextLinks.Request.Builder(htmlText.toString()).build()
				val textLinks = textClassifier.generateLinks(request)

				textLinks.apply(
					spannable,
					TextLinks.APPLY_STRATEGY_REPLACE,
					null
				)
			}

			Linkify.addLinks(spannable, Linkify.WEB_URLS)

			val phonePattern = Pattern.compile("7\\d{10}")
			Linkify.addLinks(spannable, phonePattern, "tel:")

			ru.iqchannels.sdk.analytics.replaceUrlSpansWithTracking(spannable, message)
			myText.text = spannable
			myText.movementMethod = LinkMovementMethod.getInstance()

			myText.setTextColor(
				ContextCompat.getColor(
					root.context,
					R.color.my_text_color
				)
			)

			myText.applyIQStyles(
				IQStyles.iqChannelsStyles?.messages?.textClient
			)

			myText.minWidth = 0
			myText.maxWidth = (rootViewDimens.first * 0.7f).toInt()
		}

		// Reply message (attached message)
		myReply.visibility = View.GONE
		val replyToMessageId = message.ReplyToMessageId
		if (replyToMessageId != null && replyToMessageId > 0) {
			val replyMsg = (bindingAdapter as? ChatMessagesAdapter)?.findMessage(message)
			if (replyMsg != null) {
				myReply.showReplyingMessage(replyMsg)
				myReply.setCloseBtnVisibility(View.GONE)

				IQStyles.iqChannelsStyles?.messages?.replyLeftLineClient?.getColorInt(root.context)?.let {
					myReply.setVerticalDividerColorInt(it)
				}

				val lp = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.WRAP_CONTENT,
					LinearLayout.LayoutParams.WRAP_CONTENT
				)
				lp.gravity = Gravity.END
				myReply.layoutParams = lp

				syncReplyAndTextWidths(rootViewDimens.first)

				myReply.setOnClickListener {
					itemClickListener.onReplyMessageClick(replyMsg)
				}
			}
		}

		binding.root.setOnLongClickListener {
			itemClickListener.onMessageLongClick(message, myText)
			true
		}
		myText.setOnLongClickListener {
			itemClickListener.onMessageLongClick(message, myText)
			true
		}
	}

	private fun syncReplyAndTextWidths(parentWidth: Int) = with(binding) {
		val widthSpec = View.MeasureSpec.makeMeasureSpec(
			parentWidth.takeIf { it > 0 } ?: Resources.getSystem().displayMetrics.widthPixels,
			View.MeasureSpec.EXACTLY
		)
		root.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))

		val targetWidth = maxOf(myReply.measuredWidth, myText.measuredWidth)

		(myReply.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
			params.width = targetWidth
			myReply.layoutParams = params
		}

		(myText.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
			params.width = targetWidth
			myText.layoutParams = params
		}
	}

	private fun showPopupMenu(view: View, message: ChatMessage) {
		val inflater = LayoutInflater.from(view.context)
		val popupView = inflater.inflate(R.layout.popup_menu, null)


		IQStyles.iqChannelsStyles?.messages?.errorPopupMenuBackground
			?.let {
				popupView?.setBackgroundDrawable(it, null)
			}


		val popupWindow = PopupWindow(
			popupView,
			ViewGroup.LayoutParams.WRAP_CONTENT,
			ViewGroup.LayoutParams.WRAP_CONTENT,
			true
		)
		popupWindow.inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
		popupWindow.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING

		val retryButton: Button = popupView.findViewById(R.id.retryButton)
		val deleteButton: Button = popupView.findViewById(R.id.deleteButton)

		retryButton.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.errorPopupMenuText)
		deleteButton.applyIQStyles(IQStyles.iqChannelsStyles?.messages?.errorPopupMenuText)

		retryButton.text = IQChannelsLanguage.iqChannelsLanguage.resend
		deleteButton.text = IQChannelsLanguage.iqChannelsLanguage.delete

		retryButton.setOnClickListener {
			if(message.Upload != null){
				IQChannels.sendFile(message, 0, true)
			}else{
				val form = ChatMessageForm.text(message.LocalId, message.Text, message.ReplyToMessageId)
				IQChannels.resend( form, 0, true)
			}
			popupWindow.dismiss()
		}

		deleteButton.setOnClickListener {
			IQChannels.messageDelete(message)
			popupWindow.dismiss()
		}

		popupView.startAnimation(AnimationUtils.loadAnimation(view.context, R.anim.popup_enter))

		val location = IntArray(2)
		view.getLocationOnScreen(location)

		val screenWidth = Resources.getSystem().displayMetrics.widthPixels

		popupView.measure(
			View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
			View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
		)
		val menuWidth = popupView.measuredWidth
		val menuHeight = popupView.measuredHeight

		val buttonY = location[1]
		val spaceAbove = buttonY - 40

		val offsetX = screenWidth - menuWidth - 10

		if (spaceAbove >= menuHeight) {
			popupWindow.showAtLocation(view, Gravity.NO_GRAVITY, offsetX, buttonY - menuHeight)
		} else {
			popupWindow.showAtLocation(view, Gravity.NO_GRAVITY, offsetX, buttonY + view.height)
		}
	}

	private fun ItemMyMessageBinding.showFileSize(size: Long) {
		if (size > 0) {
			tvMyFileSize.visibility = View.VISIBLE
			val sizeKb = size.toFloat() / 1024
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
			tvMyFileSize.text = "$fileSize $str"
		} else {
			tvMyFileSize.text = null
		}
	}

	private fun showFilesList(message: ChatMessage) {
		binding.apply {
			myImageFrame.visibility = View.GONE
			myUpload.visibility = View.GONE
			clTextsMy.visibility = View.VISIBLE
			ivFile.visibility = View.GONE
			tvMyFileName.visibility = View.GONE
			tvMyFileSize.visibility = View.GONE

			MultiFilesView.render(
				myFileTexts,
				message,
				message.Files.orEmpty(),
				isMy = true,
				itemClickListener
			)

			if (!message.Text.isNullOrEmpty()) {
				myText.visibility = View.VISIBLE
				myText.text = message.Text
			} else {
				myText.visibility = View.GONE
			}
		}
	}

	private fun showApprovedFile(
		message: ChatMessage,
		rootViewDimens: Pair<Int, Int>
	) {
		binding.apply {
			MultiFilesView.clear(myFileTexts)

			(myFileTexts.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
				params.width = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
				myFileTexts.layoutParams = params
			}

			tvMyFileName.visibility = View.VISIBLE
			tvMyFileSize.visibility = View.VISIBLE
			val text = message.Text
			if (!text.isNullOrEmpty()) {
				clTextsMy.visibility = View.VISIBLE
				myText.visibility = View.VISIBLE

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
				myText.text = spannable
				myText.movementMethod = LinkMovementMethod.getInstance()
				myText.linksClickable = true
			} else {
				myText.visibility = View.GONE
			}






			myUpload.visibility = View.GONE
			val file = message.File
			val imageUrl = file?.imageUrl ?: file?.ImagePreviewUrl
			if (imageUrl != null) {
				val size = Utils.computeImageSizeFromFile(file, rootViewDimens, true)

				if (!message.Text.isNullOrEmpty()) {
					myFlags.isVisible = true

					(myText.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
						params.width = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
						myText.layoutParams = params
					}

					myImgFlags.isVisible = false
					myDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
					myDate.visibility = if (message.Date != null) View.VISIBLE else View.GONE
					myReceived.visibility = if (message.Received) View.VISIBLE else View.GONE
					myRead.visibility = if (message.Read) View.VISIBLE else View.GONE
					val isRead = message.Read
					myRead.isVisible = isRead
					myReceived.isVisible = !isRead && message.Received == true
				} else {
					clTextsMy.visibility = View.GONE
					myText.visibility = View.GONE
					myFlags.isVisible = false

					myImgFlags.isVisible = true
					myImgDate.text = message.Date?.let { timeFormat.format(it) } ?: ""
					myImgDate.visibility = if (message.Date != null) View.VISIBLE else View.GONE

					val isRead = message.Read
					myImgRead.isVisible = isRead
					myImgReceived.isVisible = !isRead && message.Id > 0
				}

				myImageFrame.visibility = View.VISIBLE
				myImageFrame.layoutParams.width = size[0]
				myImageFrame.layoutParams.height = size[1]

				val params = myImageFrame.layoutParams as LinearLayout.LayoutParams
				params.width = size[0]
				params.height = size[1]
				params.gravity = Gravity.CENTER_HORIZONTAL

				myImageFrame.layoutParams = params
				myImageFrame.requestLayout()

				myImageFrame.post {
					val context = root.context
					val activityDestroyed = context is Activity &&
						(context.isDestroyed || context.isFinishing)
					if (activityDestroyed) {
						return@post
					}

					val glideUrl = GlideUrl(
						imageUrl,
						LazyHeaders.Builder()
							.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
							.build()
					)
					Glide.with(context)
						.load(glideUrl)
						.transform(
							CenterCrop(),
							RoundedCorners(11.toPx.roundToInt())
						)
						.into(myImageSrc)
				}
			} else {
				myFlags.isVisible = true
				myImageFrame.visibility = View.GONE
				clTextsMy.visibility = View.VISIBLE
				tvMyFileName.visibility = View.VISIBLE
				myFileTexts.visibility = View.VISIBLE
				tvMyFileName.text = file?.Name
				ivFile.isVisible = true
				val size = file?.Size

				size?.let { showFileSize(it) }
			}
		}
	}

	private fun ItemMyMessageBinding.showFileStateMsg(
		message: String,
		@ColorRes colorRes: Int,
		text: Text?
	) {
		myImageFrame.visibility = View.GONE
		myUpload.visibility = View.GONE
		clTextsMy.visibility = View.VISIBLE
		myText.visibility = View.VISIBLE
		myText.text = message
		myText.setTextColor(
			ContextCompat.getColor(root.context, colorRes)
		)
		myText.applyIQStyles(text)
	}
}