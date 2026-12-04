package ru.iqchannels.sdk.ui.widgets

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import ru.iqchannels.sdk.R
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.ui.UiUtils.getRatingScaleMaxValue

class ReplyMessageView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	defStyleAttr: Int = 0
) : ConstraintLayout(context, attrs, defStyleAttr) {

	val tvSenderName: TextView
	val tvText: TextView
	val tvFileName: TextView
	val ibClose: ImageButton
	private val imageView: ImageView
	private val dividerStart: View

	init {
		inflate(context, R.layout.layout_reply_to_message, this)
		tvSenderName = findViewById(R.id.tvSenderName)
		tvText = findViewById(R.id.tv_text)
		tvFileName = findViewById(R.id.tvFileName)
		imageView = findViewById(R.id.iv_image)
		ibClose = findViewById(R.id.ib_close)
		dividerStart = findViewById(R.id.divider_start)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			tvSenderName.setTypeface(Typeface.create(null, 400, false))
			tvText.setTypeface(Typeface.create(null, 400, false))
			tvFileName.setTypeface(Typeface.create(null, 400, false))
		}
	}

	fun showReplyingMessage(message: ChatMessage) {
		visibility = VISIBLE

		if (message.User != null) {
			tvSenderName.text =
				if (message.User?.DisplayName == "") message.User?.Name else message.User?.DisplayName
		} else if (message.Client != null) {
			tvSenderName.text = message.Client?.Name
		}

		if (message.Text != null && message.Text?.isNotEmpty() == true) {
			tvText.visibility = VISIBLE
			tvText.text = message.Text?.let {
				HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_LEGACY)
			}
		} else {
			tvText.visibility = GONE
		}

		if (message.File != null) {
			val imageUrl = message.File?.ImagePreviewUrl
			if (imageUrl != null) {
				tvFileName.visibility = GONE
				imageView.visibility = VISIBLE
				val glideUrl = GlideUrl(
					imageUrl,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(context)
					.load(glideUrl)
					.into(imageView)
			} else {
				imageView.visibility = GONE
				tvFileName.visibility = VISIBLE
				tvFileName.text = message.File?.Name
			}
		} else {
			tvFileName.visibility = GONE
			imageView.visibility = GONE
		}
	}

	fun setCloseBtnVisibility(visibility: Int) {
		ibClose.visibility = visibility
	}

	fun setVerticalDividerColor(@ColorRes id: Int) {
		dividerStart.setBackgroundColor(
			ContextCompat.getColor(context, id)
		)
	}

	fun setVerticalDividerColorInt(color: Int) {
		dividerStart.setBackgroundColor(color)
	}

	fun setCloseBtnClickListener(listener: OnClickListener?) {
		ibClose.setOnClickListener(listener)
	}

}
