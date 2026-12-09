/*
 * Copyright (c) 2017 iqstore.ru.
 * All rights reserved.
 */
package ru.iqchannels.sdk.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Parcelable

import android.util.TypedValue
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.RelativeLayout
import android.widget.Space
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnScrollListener
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.noties.markwon.Markwon
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.R
import ru.iqchannels.sdk.app.Callback
import ru.iqchannels.sdk.app.Cancellable
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.app.IQChannels.auth
import ru.iqchannels.sdk.app.IQChannels.chatSubtitleFlow
import ru.iqchannels.sdk.app.IQChannels.chatTypingFlow
import ru.iqchannels.sdk.app.IQChannels.chatTitleFlow
import ru.iqchannels.sdk.app.IQChannels.chatType
import ru.iqchannels.sdk.app.IQChannels.getBlocker
import ru.iqchannels.sdk.app.IQChannels.isAnonim
import ru.iqchannels.sdk.app.IQChannels.isInfoChat
import ru.iqchannels.sdk.app.IQChannelsConfig
import ru.iqchannels.sdk.app.SecureScreenController
import ru.iqchannels.sdk.app.UIOptions
import ru.iqchannels.sdk.app.IQChannelsConfigRepository
import ru.iqchannels.sdk.app.IQChannelsListener
import ru.iqchannels.sdk.app.MessagesListener
import ru.iqchannels.sdk.applyIQStyles
import ru.iqchannels.sdk.domain.models.ChatType
import ru.iqchannels.sdk.domain.models.PreFilledMessages
import ru.iqchannels.sdk.download.FileConfigChecker
import ru.iqchannels.sdk.http.HttpException
import ru.iqchannels.sdk.lib.InternalIO.copy
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.schema.Action
import ru.iqchannels.sdk.schema.ActionType
import ru.iqchannels.sdk.schema.ActorType
import ru.iqchannels.sdk.schema.ChatEvent
import ru.iqchannels.sdk.schema.ChatException
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.schema.ClientAuth
import ru.iqchannels.sdk.schema.Language
import ru.iqchannels.sdk.schema.SingleChoice
import ru.iqchannels.sdk.schema.UploadedFile
import ru.iqchannels.sdk.setBackgroundDrawable
import ru.iqchannels.sdk.setRoundedBackground
import ru.iqchannels.sdk.styling.IQChannelsStyles
import ru.iqchannels.sdk.styling.IQStyles
import ru.iqchannels.sdk.ui.backdrop.ErrorPageBackdropDialog
import ru.iqchannels.sdk.ui.images.ImagePreviewFragment
import ru.iqchannels.sdk.ui.nav_bar.NavBar
import ru.iqchannels.sdk.ui.results.ClassParcelable
import ru.iqchannels.sdk.ui.results.IQChatEvent
import ru.iqchannels.sdk.ui.results.toParcelable
import ru.iqchannels.sdk.ui.rv.SwipeController
import ru.iqchannels.sdk.ui.theming.IQChannelsTheme
import ru.iqchannels.sdk.ui.widgets.ReplyMessageView
import ru.iqchannels.sdk.ui.widgets.FileMessageView
import ru.iqchannels.sdk.ui.widgets.TopNotificationWidget
import ru.iqchannels.sdk.ui.widgets.toPx
import java.net.NetworkInterface
import kotlin.math.roundToInt

class ChatFragment : Fragment() {

	companion object {
		const val REQUEST_KEY = "ChatFragment#requestKey"
		const val RESULT_KEY_EVENT = "ChatFragment#resultKeyEvent"
		internal const val TAG = "iqchannels"
		private const val SEND_FOCUS_SCROLL_THRESHOLD_PX = 300
		private const val PARAM_LM_STATE = "ChatFragment#lmState"
		private const val ARG_TITLE = "ChatFragment#title"
		private const val ARG_STYLES = "ChatFragment#styles"
		private const val ARG_LANGUAGE = "ChatFragment#language"
		private const val ARG_HANDLED_EVENTS = "ChatFragment#handledEvents"
		private const val ARG_PREFILLED_MSG = "ChatFragment#preFilledMsg"

		/**
		 * Use this factory method to create a new instance of
		 * this fragment using the provided parameters.
		 *
		 * @return A new instance of fragment ChatFragment.
		 */
		fun newInstance(
			title: String? = null,
			stylesJson: String? = null,
			localizationJson: String? = null,
			handledEvents: List<Class<out IQChatEvent>>? = null,
			preFilledMessages: PreFilledMessages? = null
		): ChatFragment {
			val fragment = ChatFragment()
			val args = Bundle().apply {
				putString(ARG_TITLE, title)
				putString(ARG_STYLES, stylesJson)
				putString(ARG_LANGUAGE, localizationJson)
				putParcelableArray(
					ARG_HANDLED_EVENTS,
					handledEvents?.map { it.toParcelable() }?.toTypedArray()
				)
				putParcelable(ARG_PREFILLED_MSG, preFilledMessages)
			}
			fragment.arguments = args
			return fragment
		}
	}

	private var iqchannelsListenerCancellable: Cancellable? = null

	// Messages
	private var messagesLoaded = false
	private var messagesRequest: Cancellable? = null
	private var moreMessagesRequest: Cancellable? = null

	// Auth layout
	private var authLayout: RelativeLayout? = null

	// Signup layout
	private var signupLayout: LinearLayout? = null
	private var signupTextName: EditText? = null
	private var signupButton: Button? = null
	private var signupError: TextView? = null
	private var signupTitle: TextView? = null
	private var signupSubtitle: TextView? = null
	private var signupCheckBox: CheckBox? = null

	// Chat layout
	private var chatLayout: RelativeLayout? = null
	private var chatUnavailableLayout: ConstraintLayout? = null
	private var chatUnavailableErrorText: TextView? = null
	private var tnwMsgCopied: TopNotificationWidget? = null
	private var btnGoBack: Button? = null

	// Message views
	private var progress: ProgressBar? = null
	private var refresh: SwipeRefreshLayout? = null
	private var adapter: ChatMessagesAdapter? = null
	private val offerLifecycle = ru.iqchannels.sdk.analytics.TrackerLifecycle()
	private var offerWatcher: ru.iqchannels.sdk.analytics.OfferVisibilityWatcher? = null
	private var offerTicker: kotlinx.coroutines.Job? = null
	private var recycler: RecyclerView? = null
	private var btnScrollToBottom: FrameLayout? = null
	private var btnScrollToBottomBackground: ImageView? = null
	private var btnScrollToBottomDot: ImageView? = null

	// Send views
	private var sendText: EditText? = null
	private var attachButton: ImageButton? = null
	private var sendButton: ImageButton? = null
	private var sendLayout: View? = null
	private var tvNoPersonalManager: TextView? = null
	private var currentChatId: Long? = null
	private var clReply: ReplyMessageView? = null
	private var clFile: FileMessageView? = null
	private var selectedFilesWrap: LinearLayout? = null
	private var selectedFilesContainer: LinearLayout? = null
	private var selectedFilesClose: ImageButton? = null
	private val selectedFiles: MutableList<File> = mutableListOf()
	private val pendingSendFiles: MutableList<File> = mutableListOf()

	// Camera and gallery
	private var cameraTempFile: File? = null
	private var selectedFile: File? = null
	private var replyingMessage: ChatMessage? = null

	private val requestPickImageFromFiles =
		registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
			if (it.resultCode == Activity.RESULT_OK) {
				val intent = it.data
				val uri = intent?.data

				clFile?.imageView?.setImageResource(R.drawable.doc_32)
				clFile?.imageView?.imageTintList =
					context?.let { it1 -> ContextCompat.getColor(it1, R.color.other_file_icon) }
						?.let { it2 ->
							ColorStateList.valueOf(
								it2
							)
						}

				when (uri == null) {
					true -> { // multiple choice
						it.data?.clipData?.let { clipData ->
							val uris = ArrayList<Uri>()
							clFile?.imageView?.imageTintList = null
							clFile?.imageView?.scaleType = ImageView.ScaleType.CENTER_CROP
							val itemCount = clipData.itemCount
							for (i in 0 until itemCount) {
								val itemUri = clipData.getItemAt(i).uri
								clFile?.imageView?.setImageURI(itemUri)
								uris.add(itemUri)
							}

							val checkedFiles = context?.let { context ->
								FileConfigChecker.checkFiles(context, uris, childFragmentManager)
							} ?: uris

							when (checkedFiles.size) {
								1 -> {
									onGalleryResult(checkedFiles.first())
								}

								else -> {
									sendMultipleFiles(checkedFiles)
								}
							}
						}
					}

					false -> { // single choice
						var isCamera = false
						if (!isCamera) {
							val action = intent.action
							isCamera = MediaStore.ACTION_IMAGE_CAPTURE == action
						}
						if (isCamera) {
							onCameraResult(it.resultCode)
						} else {
							val ctx = context

							val mimeType = context?.contentResolver?.getType(uri)
							if (mimeType != null && mimeType.startsWith("image/")) {
								clFile?.imageView?.imageTintList = null
								clFile?.imageView?.scaleType = ImageView.ScaleType.CENTER_CROP
								clFile?.imageView?.setImageURI(uri)
							}

							val checkedFile = if (ctx != null) {
								FileConfigChecker.checkFiles(ctx, listOf(uri), childFragmentManager).firstOrNull()
							} else {
								uri
							}

							checkedFile?.let {
								onGalleryResult(checkedFile)
							}
						}
					}
				}
			}
		}

	private var lmState: Parcelable? = null

	@Suppress("UNCHECKED_CAST", "DEPRECATION")
	private val handledEvents: List<Class<IQChatEvent>>?
		get() {
			return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
				arguments?.getParcelableArray(ARG_HANDLED_EVENTS, ClassParcelable::class.java)?.map {
					it.clazz
				} as? List<Class<IQChatEvent>>
			} else {
				(arguments?.getParcelableArray(ARG_HANDLED_EVENTS)?.toList() as? List<ClassParcelable<Class<IQChatEvent>>>)?.map {
					it.clazz
				} as? List<Class<IQChatEvent>>
			}
		}

	private var lastUnreadMsgIndex = -1

	private val viewModel: ChatViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.getConfigs()
	}

	override fun onCreateView(
		inflater: LayoutInflater, container: ViewGroup?,
		savedInstanceState: Bundle?
	): View? {

		arguments?.getString(ARG_STYLES)?.let { json ->
			try {
				Gson().fromJson(json, TypeToken.get(IQChannelsStyles::class.java))?.also {
					IQStyles.iqChannelsStyles = it
				}
			} catch (e: Exception) {
				IQLog.e("ChatFragment", "Error on parsing", e)
			}
		}

		arguments?.getString(ARG_LANGUAGE)?.let { json ->
			try {
				Gson().fromJson(json, TypeToken.get(Language::class.java))?.also {
					IQChannelsLanguage.iqChannelsLanguage = it
				}
			} catch (e: Exception) {
				IQLog.e("ChatFragment", "Error on parsing", e)
			}
		}

		arguments?.let {
			BundleCompat.getParcelable(it, ARG_PREFILLED_MSG, PreFilledMessages::class.java)?.let { prefilled ->
				viewModel.applyPrefilledMessages(prefilled)
			}
		}

		val view = inflater.inflate(R.layout.fragment_chat, container, false)

		view.setBackgroundColor(
			IQStyles.iqChannelsStyles?.chat?.background?.getColorInt(requireContext())
				?: ContextCompat.getColor(requireContext(), R.color.white)
		)

		// Auth views.
		authLayout = view.findViewById<View>(R.id.authLayout) as RelativeLayout

		// Login views.
		signupLayout = view.findViewById<View>(R.id.signupLayout) as LinearLayout
		signupTitle = view.findViewById<View>(R.id.signupTitle) as TextView
		signupSubtitle = view.findViewById<View>(R.id.signupSubtitle) as TextView
		signupCheckBox = view.findViewById<View>(R.id.signupCheckBox) as CheckBox
		signupTextName = view.findViewById<View>(R.id.signupName) as EditText
		signupButton = view.findViewById<View>(R.id.signupButton) as Button
		signupButton?.setOnClickListener { signup() }
		signupError = view.findViewById<View>(R.id.signupError) as TextView

		signupTitle?.text = IQChannelsLanguage.iqChannelsLanguage.signupTitle
		signupSubtitle?.text = IQChannelsLanguage.iqChannelsLanguage.signupSubtitle
		signupCheckBox?.text = IQChannelsLanguage.iqChannelsLanguage.signupCheckboxText
		signupTextName?.hint = IQChannelsLanguage.iqChannelsLanguage.signupNamePlaceholder
		signupButton?.text = IQChannelsLanguage.iqChannelsLanguage.signupButtonText

		IQStyles.iqChannelsStyles?.signup?.let { signupStyles ->
			val context = requireContext()

			val activeColor = signupStyles.checkBoxEnabled?.getColorInt(context)
				?: ContextCompat.getColor(context, android.R.color.holo_blue_light)

			val inactiveColor = signupStyles.checkBoxDisabled?.getColorInt(context)
				?: ContextCompat.getColor(context, android.R.color.darker_gray)

			val states = arrayOf(
				intArrayOf(android.R.attr.state_checked),
				intArrayOf(-android.R.attr.state_checked)
			)

			val colors = intArrayOf(activeColor, inactiveColor)
			val colorStateList = ColorStateList(states, colors)

			signupCheckBox?.buttonTintList = colorStateList
		}

		clReply = view.findViewById<ReplyMessageView?>(R.id.reply).apply {
			applyReplyStyles()
		}
		clFile = view.findViewById<FileMessageView?>(R.id.file).apply {
			applyFileStyles()
		}
		selectedFilesWrap = view.findViewById<LinearLayout?>(R.id.selectedFilesWrap)?.apply {
			setBackgroundColor(
				IQStyles.iqChannelsStyles?.answer?.backgroundTextUpMessage?.getColorInt(requireContext())
					?: ContextCompat.getColor(requireContext(), R.color.white)
			)
		}
		selectedFilesContainer = view.findViewById(R.id.selectedFilesContent)
		selectedFilesClose = view.findViewById<ImageButton?>(R.id.selectedFilesClose)?.apply {
			setOnClickListener { hideSelectedFile() }

			IQStyles.iqChannelsStyles?.answer?.iconCancel?.let {
				val glideUrl = GlideUrl(
					it,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(context)
					.load(glideUrl)
					.into(this)
			}
		}

		// Chat.
		chatLayout = view.findViewById<View>(R.id.chatLayout) as RelativeLayout
		chatUnavailableLayout = view.findViewById(R.id.chatUnavailableLayout)
		chatUnavailableErrorText = view.findViewById<TextView?>(R.id.tv_description)?.apply {
			text = IQChannelsLanguage.iqChannelsLanguage.textError
			applyIQStyles(IQStyles.iqChannelsStyles?.error?.textError)
		}
		view.findViewById<TextView?>(R.id.tv_title)?.apply {
			text = IQChannelsLanguage.iqChannelsLanguage.titleError
			applyIQStyles(IQStyles.iqChannelsStyles?.error?.titleError)
		}

		IQStyles.iqChannelsStyles?.error?.iconError?.let {
			view.findViewById<ImageView?>(R.id.iv_error)?.apply {
				val glideUrl = GlideUrl(
					it,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(context)
					.load(glideUrl)
					.into(this)
			}
		}

		tnwMsgCopied = view.findViewById(R.id.tnw_msg_copied)
		btnGoBack = view.findViewById(R.id.btn_go_back)
		btnGoBack?.text = IQChannelsLanguage.iqChannelsLanguage.buttonError

		IQStyles.iqChannelsStyles?.error?.backgroundButtonError
			?.let {
				btnGoBack?.backgroundTintList = null
				btnGoBack?.backgroundTintMode = null
				btnGoBack?.setBackgroundDrawable(it, R.drawable.my_msg_bg)
			}
		btnGoBack?.applyIQStyles(IQStyles.iqChannelsStyles?.error?.textButtonError)

		// Messages.
		progress = (view.findViewById<View>(R.id.messagesProgress) as ProgressBar)
		IQStyles.iqChannelsStyles?.chat?.chatLoader?.getColorInt(requireContext())?.let {
			progress?.indeterminateDrawable?.colorFilter = PorterDuffColorFilter(it, PorterDuff.Mode.SRC_ATOP)
			(view.findViewById<View>(R.id.authProgress) as ProgressBar).indeterminateDrawable?.colorFilter =
				PorterDuffColorFilter(it, PorterDuff.Mode.SRC_ATOP)
		}

		refresh = view.findViewById<View>(R.id.messagesRefresh) as SwipeRefreshLayout
		refresh?.isEnabled = false
		refresh?.setOnRefreshListener { refreshMessages() }
		IQStyles.iqChannelsStyles?.chat?.chatHistory?.getColorInt(requireContext())?.let {
			refresh?.setColorSchemeColors(it)
		}

		val markwon = Markwon.builder(requireContext())
			.usePlugin(StrikethroughPlugin.create())
			.build()

		adapter = ChatMessagesAdapter(
			IQChannels,
			view,
			{ view.width to view.height },
			markwon,
			ItemClickListener()
		)

		recycler = view.findViewById(R.id.messages)
		recycler?.adapter = adapter
		when (val animator = recycler?.itemAnimator) {
			is DefaultItemAnimator -> {
				animator.supportsChangeAnimations = false
				animator.changeDuration = 0
			}

			else -> recycler?.itemAnimator = null
		}
		btnScrollToBottom = view.findViewById(R.id.fl_scroll_down)
		btnScrollToBottomDot = view.findViewById(R.id.iv_scroll_down_dot)
		btnScrollToBottomBackground = view.findViewById(R.id.iv_scroll_down)

		IQStyles.iqChannelsStyles?.chat?.scrollDownButtonBackground?.let { style ->
			btnScrollToBottomBackground?.apply {
				setRoundedBackground(style)
			}
		}
		IQStyles.iqChannelsStyles?.chat?.scrollDownButtonIconColor
			?.let {
				btnScrollToBottomBackground?.setColorFilter(it.getColorInt(requireContext()))
			}

		btnScrollToBottom?.setOnClickListener {
			adapter?.itemCount?.let {
				recycler?.scrollToPosition(it - 1)
			}
			btnScrollToBottomDot?.isVisible = true
		}

		recycler?.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
			maybeScrollToBottomOnKeyboardShown(
				bottom,
				oldBottom
			)
		}

		val swipeController = SwipeController(object : SwipeController.SwipeListener {

			override fun onSwiped(position: Int) {
				val chatMessage = adapter?.getItem(position) ?: return
				startReplying(chatMessage)
			}
		})

		val itemTouchHelper = ItemTouchHelper(swipeController)
		itemTouchHelper.attachToRecyclerView(recycler)
		clReply?.setCloseBtnClickListener { hideReplying() }
		clFile?.setCloseBtnClickListener { hideSelectedFile() }

		// Send.
		sendLayout = view.findViewById(R.id.send)
		tvNoPersonalManager = view.findViewById<TextView?>(R.id.tv_no_personal_manager)?.apply {
			text = IQChannelsLanguage.iqChannelsLanguage.noPersonalManagerText
			applyIQStyles(IQStyles.iqChannelsStyles?.chat?.systemText)
		}
		sendText = view.findViewById<EditText?>(R.id.sendText)?.apply {
			applyIQStyles(IQStyles.iqChannelsStyles?.toolsToMessage?.textInput)

			setHintTextColor(
				IQStyles.iqChannelsStyles?.toolsToMessage?.textInput?.color?.getColorInt(requireContext())
					?: ContextCompat.getColor(requireContext(), R.color.default_color)
			)

			hint = IQChannelsLanguage.iqChannelsLanguage.inputMessagePlaceholder

			IQStyles.iqChannelsStyles?.toolsToMessage?.backgroundInput
				?.let {
					background = GradientDrawable().apply {
						setColor(it.color?.getColorInt(context) ?: ContextCompat.getColor(context, R.color.default_color))
						setStroke(
							it.border?.size?.toPx?.roundToInt() ?: 0,
							it.border?.color?.getColorInt(context) ?: ContextCompat.getColor(context, R.color.default_color)
						)
						cornerRadius = it.border?.borderRadius?.toPx ?: 12.toPx
					}
				}
		}
		sendText?.setOnEditorActionListener { _, actionId, _ ->
			var handled = false
			if (actionId == EditorInfo.IME_ACTION_SEND) {
				sendMessage()
				handled = true
			}
			handled
		}

		sendText?.addTextChangedListener(object : TextWatcher {
			override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
				IQChannels.sendTyping()
			}

			override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}
			override fun afterTextChanged(s: Editable) {
				sendButton?.isVisible = s.isNotEmpty()
			}
		})

		view.findViewById<RelativeLayout?>(R.id.send)?.apply {
			IQStyles.iqChannelsStyles?.toolsToMessage?.background?.let {
				this.setBackgroundColor(it.getColorInt(context))
			}

			visibility = View.INVISIBLE

			fun checkAuth() {
				if (auth == null) {
					postDelayed({
						checkAuth()
					}, 10)
					return
				}

				isInfoChat = auth?.Client?.MultiChatsInfo?.ChannelType == "info"

				if (isInfoChat) {
					chatType = ChatType.INFO

					setPadding(
						paddingLeft,
						paddingTop,
						paddingRight,
						0
					)

					listOf(
						R.id.reply,
						R.id.file,
						R.id.divider,
						R.id.attachButton,
						R.id.sendText,
						R.id.sendButton
					).forEach { id ->
						findViewById<View>(id)?.visibility = View.GONE
					}

					visibility = View.INVISIBLE
				} else if ((auth?.Client?.PersonalManagerId == 0L && auth?.Client?.PersonalManagerGroupId == 0L) && chatType == ChatType.PERSONAL_MANAGER){
					visibility = View.INVISIBLE
				} else {
					visibility = View.VISIBLE
				}
			}


			checkAuth()
		}

		attachButton = view.findViewById<ImageButton?>(R.id.attachButton)?.apply {
			IQStyles.iqChannelsStyles?.toolsToMessage?.iconClip?.let {
				val glideUrl = GlideUrl(
					it,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(context)
					.load(glideUrl)
					.into(this)
			}

			IQStyles.iqChannelsStyles?.toolsToMessage?.backgroundIconClip
				?.let {
					this.setBackgroundDrawable(it, null)
				}
		}
		attachButton?.setOnClickListener {
			IQChannels.fileСhooser = true
			showAttachChooser()
		}
		sendButton = view.findViewById<ImageButton?>(R.id.sendButton)?.apply {
			IQStyles.iqChannelsStyles?.toolsToMessage?.iconSent?.let {
				val glideUrl = GlideUrl(
					it,
					LazyHeaders.Builder()
						.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
						.build()
				)
				Glide.with(context)
					.load(glideUrl)
					.into(this)
			}

			IQStyles.iqChannelsStyles?.toolsToMessage?.backgroundIconSent
				?.let {
					this.setBackgroundDrawable(it, null)
				}
		}
		sendButton?.setOnClickListener { sendMessage() }

		if (!requireActivity().packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
			attachButton?.visibility = View.GONE
		}

		arguments?.getString(ARG_TITLE)?.let { title ->
			chatTitleFlow.value = title
		}

		view.findViewById<ComposeView>(R.id.nav_bar)?.setContent {
			IQChannelsTheme {
				val chatTitle by chatTitleFlow.collectAsState()
				val chatSubtitle by chatSubtitleFlow.collectAsState()
				val chatTyping by chatTypingFlow.collectAsState()

				NavBar(
					title = chatTitle ?: "",
					subtitle = chatSubtitle,
					typing = chatTyping
				) {
					if (checkEvent(IQChatEvent.NavBarBackButtonPressed::class.java)) {
						sendChatEvent(IQChatEvent.NavBarBackButtonPressed)
					} else {
						parentFragmentManager.popBackStack()
					}
				}
			}
		}

		IQLog.d(TAG, "isVpnActive   ${isVpnActive(context = requireContext())}")

		return view
	}



	fun isVpnActive(context: Context): Boolean {
		return isVpnActiveMain(context) || isVpnActiveFallback()
	}

	fun isVpnActiveMain(context: Context): Boolean {
		val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
		val network = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			cm.activeNetwork ?: return false
		} else {
			TODO("VERSION.SDK_INT < M")
		}
		val capabilities = cm.getNetworkCapabilities(network) ?: return false

		return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
	}

	fun isVpnActiveFallback(): Boolean {
		return try {
			NetworkInterface.getNetworkInterfaces().toList().any {
				it.isUp && (
						it.name.contains("tun") ||
								it.name.contains("ppp") ||
								it.name.contains("pptp")
						)
			}
		} catch (e: Exception) {
			false
		}
	}

	private fun ReplyMessageView.applyReplyStyles() {
		tvFileName.applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)
		tvText.applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)
		tvSenderName.applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textSender)
		tvText.width = maxWidth
		tvSenderName.width = maxWidth
		setBackgroundColor(
			IQStyles.iqChannelsStyles?.answer?.backgroundTextUpMessage?.getColorInt(context)
				?: ContextCompat.getColor(requireContext(), R.color.white)
		)

		IQStyles.iqChannelsStyles?.answer?.iconCancel?.let {
			val glideUrl = GlideUrl(
				it,
				LazyHeaders.Builder()
//					.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
					.build()
			)
			Glide.with(context)
				.load(glideUrl)
				.into(ibClose)
		}

		IQStyles.iqChannelsStyles?.answer?.leftLine?.getColorInt(context)?.let {
			setVerticalDividerColorInt(it)
		}
	}

	private fun FileMessageView.applyFileStyles() {
		tvFileName.applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)
		tvFileSize.applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)

		setBackgroundColor(
			IQStyles.iqChannelsStyles?.answer?.backgroundTextUpMessage?.getColorInt(context)
				?: ContextCompat.getColor(requireContext(), R.color.white)
		)

		IQStyles.iqChannelsStyles?.answer?.iconCancel?.let {
			val glideUrl = GlideUrl(
				it,
				LazyHeaders.Builder()
					.addHeader("Cookie", "client-session=${IQChannels.getCurrentToken()}")
					.build()
			)
			Glide.with(context)
				.load(glideUrl)
				.into(ibClose)
		}
	}

	@RequiresApi(Build.VERSION_CODES.TIRAMISU)
	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		refreshOfferTracking()

		savedInstanceState?.let {
			lmState = BundleCompat.getParcelable(it, PARAM_LM_STATE, Parcelable::class.java)
		}

		recycler?.addOnScrollListener(object : OnScrollListener() {
			override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
				super.onScrolled(recyclerView, dx, dy)
				val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
				val messagesCount = adapter?.itemCount ?: return
				val lastVisibleItemPosition = lm.findLastVisibleItemPosition()
				val isVisible = lastVisibleItemPosition < messagesCount - 5
				btnScrollToBottom?.isVisible = isVisible

				if (!isVisible) {
					btnScrollToBottomDot?.isVisible = false
				}
			}
		})

		btnGoBack?.setOnClickListener {
			if (checkEvent(IQChatEvent.ErrorGoBackButtonPressed::class.java)) {
				sendChatEvent(IQChatEvent.ErrorGoBackButtonPressed)
			} else {
				parentFragmentManager.popBackStack()
			}
		}
	}

	override fun onDestroyView() {
		offerLifecycle.tracker?.flush(ru.iqchannels.sdk.analytics.AnalyticsSkipReason.LEFT_CHANNEL)
		teardownOfferTracking()
		tnwMsgCopied?.destroy()
		super.onDestroyView()
	}

	override fun onDestroy() {
		super.onDestroy()
	}

	fun updateViews() {
		val token = IQChannels.getCurrentToken()

		chatUnavailableLayout?.isVisible = false
		authLayout?.visibility =
			if (IQChannels.auth == null && IQChannels.authRequest != null && token != null) View.VISIBLE else View.GONE

		if (chatType == ChatType.PERSONAL_MANAGER) {
			val hasPersonalManager = IQChannels.pmHasPersonalManager
				?: IQChannels.auth?.Client?.let {
					it.PersonalManagerId > 0L || it.PersonalManagerGroupId > 0L
				}
			if (hasPersonalManager == false && IQChannels.pmChatExists != true) {
				view?.findViewById<TextView?>(R.id.tv_title)?.apply {
					text = IQChannelsLanguage.iqChannelsLanguage.titleErrorPm
					applyIQStyles(IQStyles.iqChannelsStyles?.error?.titleError)
				}

				showUnavailableView(IQChannelsLanguage.iqChannelsLanguage.textErrorPm)
				return
			}
			setPmInputBlocked(IQChannels.isPmInputBlocked())
		} else {
			setPmInputBlocked(false)
		}

		if((chatType == ChatType.INFO || isInfoChat) && (IQChannels.infoChatSettings?.IsVisibleBlocker ?: false || isAnonim)){
			lifecycleScope.launch(Dispatchers.Main) {
				view?.findViewById<TextView?>(R.id.tv_title)?.apply {
					text = IQChannels.infoChatSettings?.BlockerText
					applyIQStyles(IQStyles.iqChannelsStyles?.error?.titleError)
				}
				btnGoBack?.visibility = View.GONE

				IQChannels.infoChatSettings?.BlockerIcon?.let { icon ->
					view?.findViewById<ImageView>(R.id.iv_error)?.apply {

						val glideUrl = GlideUrl(
							icon,
							LazyHeaders.Builder()
								.addHeader(
									"Cookie",
									"client-session=${IQChannels.getCurrentToken()}"
								)
								.build()
						)

						Glide.with(context)
							.load(glideUrl)
							.into(this)
					}
				}

				showUnavailableView("")
			}
			return
		}

		if(IQChannels.auth == null && IQChannels.authRequest == null && token == null && !IQChannels.authFailed && IQChannels.authScreenEnabled){
			changeStyleButton(signupButton?.isEnabled)

			IQStyles.iqChannelsStyles?.signup?.button?.backgroundDisabled
				?.let {
					signupButton?.backgroundTintList = null
					signupButton?.backgroundTintMode = null
					signupButton?.setBackgroundDrawable(it, null)
				}
			signupButton?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.button?.textDisabled)

			signupTextName?.addTextChangedListener(object : TextWatcher {
				override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
				override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}
				override fun afterTextChanged(name: Editable) {
					signupButton?.isEnabled = name.isNotEmpty() && signupCheckBox?.isChecked ?: false
					changeStyleButton(signupButton?.isEnabled)
				}
			})

			IQStyles.iqChannelsStyles?.signup?.inputBackground
				?.let {
					signupTextName?.setBackgroundDrawable(it, null)
				}
			signupTextName?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.inputText)

			signupCheckBox?.setOnCheckedChangeListener { _, isChecked ->
				signupButton?.isEnabled = signupTextName?.text?.isNotEmpty() ?: false && isChecked
				changeStyleButton(signupButton?.isEnabled)
			}
			signupCheckBox?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.checkBoxText)

			val greetingBold = IQChannels.signupGreetingSettings?.GreetingBold
			val greeting = IQChannels.signupGreetingSettings?.Greeting
			if (!greetingBold.isNullOrBlank()) {signupTitle?.text = greetingBold}
			signupTitle?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.title)
			if (!greeting.isNullOrBlank()) {signupSubtitle?.text = greeting}
			signupSubtitle?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.subtitle)

			signupLayout?.visibility = View.VISIBLE
			signupLayout?.setBackgroundColor(
				IQStyles.iqChannelsStyles?.signup?.background?.getColorInt(requireContext())
					?: ContextCompat.getColor(requireContext(), R.color.white)
			)

			signupError?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.errorText)
		} else if(IQChannels.authFailed){
			showUnavailableView(IQChannelsLanguage.iqChannelsLanguage.textError)
		}
		else{
			signupLayout?.visibility = View.GONE
		}
		signupTextName?.isEnabled = IQChannels.authRequest == null
		chatLayout?.visibility = if (IQChannels.auth != null) View.VISIBLE else View.GONE
	}

	private fun showLoading() {
		if (chatUnavailableLayout?.isVisible == false) {
			authLayout?.isVisible = true
			signupLayout?.isVisible = false
			chatLayout?.isVisible = false
			chatUnavailableLayout?.isVisible = false
		}
	}

	private fun showUnavailableView(errorMessage: String) {
		if (chatUnavailableLayout?.isVisible == false) {
			authLayout?.visibility = View.GONE
			signupLayout?.visibility = View.GONE

			chatLayout?.visibility = View.VISIBLE
			listOf(
				R.id.messagesProgress,
				R.id.messagesRefresh,
				R.id.tnw_msg_copied,
				R.id.fl_scroll_down,
				R.id.typing,
				R.id.send
			).forEach { id ->
				view?.findViewById<View>(id)?.visibility = View.GONE
			}


			chatUnavailableLayout?.isVisible = true
			chatUnavailableErrorText?.text = errorMessage
		}
	}

	override fun onStart() {
		super.onStart()
		offerWatcher?.resetGate()

		IQChannels.setChatActive(true)

		SecureScreenController.acquire(activity?.window)

		iqchannelsListenerCancellable = IQChannels.addListener(object : IQChannelsListener {
			override fun authenticating() {
				signupError?.text = ""
				showLoading()
			}

			override fun authComplete(auth: ClientAuth) {
				signupError?.text = ""
				refreshOfferTracking()
				loadMessages()
				updateViews()
			}

			override fun authFailed(e: Exception, attempt: Int) {
				signupError?.text = String.format("Ошибка: %s", e.localizedMessage)
				showUnavailableView(IQChannelsLanguage.iqChannelsLanguage.textError)
			}
		})

		if (auth != null) {
			loadMessages()
		}
		updateViews()
	}

	override fun onPause() {
		val leavingScreen = isRemoving || isDetached || activity?.isFinishing == true
		if (!leavingScreen) {
			offerLifecycle.tracker?.flush(ru.iqchannels.sdk.analytics.AnalyticsSkipReason.APP_BACKGROUND)
		}
		super.onPause()
	}

	override fun onStop() {
		val leavingScreen = isRemoving || isDetached || activity?.isFinishing == true
		val reason = if (leavingScreen) {
			ru.iqchannels.sdk.analytics.AnalyticsSkipReason.LEFT_CHANNEL
		} else {
			ru.iqchannels.sdk.analytics.AnalyticsSkipReason.APP_BACKGROUND
		}
		offerLifecycle.tracker?.flush(reason)

		SecureScreenController.release(activity?.window)

		if (iqchannelsListenerCancellable != null) {
			iqchannelsListenerCancellable?.cancel()
			iqchannelsListenerCancellable = null
		}

		lmState = (recycler?.layoutManager as? LinearLayoutManager)?.onSaveInstanceState()

		IQChannels.setChatActive(false)

		clearMessages()
		clearMoreMessages()
		super.onStop()
	}

	override fun onHiddenChanged(hidden: Boolean) {
		super.onHiddenChanged(hidden)
		IQChannels.setChatActive(!hidden)
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putParcelable(PARAM_LM_STATE, lmState)
	}

	// Messages scroll
	private fun maybeScrollToBottomOnKeyboardShown(bottom: Int, oldBottom: Int) {
		if (sendText?.hasFocus() != true) {
			return
		}

		if (bottom >= oldBottom) {
			return
		}

		recycler?.let { recycler ->
			val extent = recycler.computeVerticalScrollExtent()
			val offset = recycler.computeVerticalScrollOffset()
			val range = recycler.computeVerticalScrollRange()
			if (range - (oldBottom - bottom) - (extent + offset) > SEND_FOCUS_SCROLL_THRESHOLD_PX) {
				return
			}
			val count = adapter!!.itemCount
			recycler.smoothScrollToPosition(if (count == 0) 0 else count - 1)
		}
	}

	private fun maybeScrollToBottomOnNewMessage(force: Boolean = false) {
		if (btnScrollToBottom?.isVisible != true || force) {
			recycler?.let { recycler ->
				val count = adapter?.itemCount ?: 0
				recycler.smoothScrollToPosition(if (count == 0) 0 else count - 1)
			}
		}
	}

	// Signup
	private fun signup() {
		val name = signupTextName?.text?.toString() ?: return
		if (name.length < 3) {
			signupError!!.text = IQChannelsLanguage.iqChannelsLanguage.signupError
			return
		}
		signupError?.text = ""
		IQChannels.signup(name)
	}

	// Messages
	private fun sendNextPendingFile() {
		if (pendingSendFiles.isEmpty()) {
			return
		}

		val next = pendingSendFiles.removeAt(0)
		IQChannels.sendFile(next, "", null)
	}

	private fun clearMessages() {
		messagesRequest?.cancel()
		messagesLoaded = false
		messagesRequest = null
		pendingSendFiles.clear()
		adapter?.clear()
		progress?.visibility = View.GONE
		refresh?.isRefreshing = false
		refresh?.isEnabled = false
		updateViews()
	}

	private fun refreshMessages() {
		if (!messagesLoaded) {
			if (messagesRequest != null) {
				refresh?.isRefreshing = false
				return
			}

			// Load messages.
			loadMessages()
			return
		}
		loadMoreMessages()
	}

	private fun loadMessages() {
		if (messagesLoaded) {
			return
		}
		if (messagesRequest != null) {
			return
		}

		// Show the progress bar only when the refresh control is not active already.
		disableSend()
		progress?.visibility = if (refresh?.isRefreshing == true) View.GONE else View.VISIBLE

		messagesRequest = IQChannels.loadMessages(object : MessagesListener {
			override fun messagesLoaded(messages: List<ChatMessage>) {
				getBlocker {
					activity?.runOnUiThread {
						updateViews()
					}
				}
				this@ChatFragment.messagesLoaded(messages)
			}

			override fun messagesException(e: Exception) {
				this@ChatFragment.messagesException(e)
			}

			override fun messagesCleared() {
				clearMessages()
			}

			override fun messageReceived(message: ChatMessage) {
				this@ChatFragment.messageReceived(message)
			}

			override fun messageSent(message: ChatMessage) {
				this@ChatFragment.messageSent(message)
			}

			override fun messageUploaded(message: ChatMessage) {
				this@ChatFragment.messageUploaded(message)
			}

			override fun messageUpdated(message: ChatMessage) {
				this@ChatFragment.messageUpdated(message)
			}

			override fun messageUploadProgress(message: ChatMessage) {
				if (messagesRequest == null) {
					return
				}
				adapter?.uploadProgressUpdated(message)
			}

			override fun messageCancelled(message: ChatMessage) {
				this@ChatFragment.messageCancelled(message)
			}

			override fun messageDeleted(message: ChatMessage) {
				this@ChatFragment.messageDeleted(message)
			}

			override fun eventChangeChannel(channel: String) {
				this@ChatFragment.onChannelChange(channel)
			}

			override fun eventTyping(event: ChatEvent) {
				this@ChatFragment.eventTyping(event)
			}

			override fun ratingRenderQuestion() {
				this@ChatFragment.maybeScrollToBottomOnNewMessage()
			}

			override fun pmChatBlockedChanged(blocked: Boolean, chatId: Long?) {
				this@ChatFragment.pmChatBlockedChanged(blocked, chatId)
			}
		})
	}

	private fun checkDisableFreeText(message: ChatMessage) {
		disableFreeText(message.DisableFreeText == true)
	}

	private fun disableFreeText(disable: Boolean) {
		sendText?.isEnabled = !disable
		sendText?.isFocusable = !disable
		sendText?.isFocusableInTouchMode = !disable
		attachButton?.isClickable = !disable
	}

	private fun messagesLoaded(messages: List<ChatMessage>) {
		if (messagesRequest == null) {
			return
		}

		currentChatId = messages.firstOrNull { !it.NewMsgHeader }?.ChatId
		messagesLoaded = true
		if (messages.isNotEmpty()) {
			val lastMsg = messages[messages.size - 1]
			checkDisableFreeText(lastMsg)
		}
		enableSend()

		val messagesWithUnread: MutableList<ChatMessage>? = checkForUnreadMessages(messages)
		adapter?.loaded(messagesWithUnread ?: messages)

		lmState?.let {
			(recycler?.layoutManager as? LinearLayoutManager)?.onRestoreInstanceState(it)
		} ?: run {
			val scrollPosition = when {
				messagesWithUnread != null && lastUnreadMsgIndex > 0 -> lastUnreadMsgIndex
				messages.isEmpty() -> 0
				else -> messages.size - 1
			}
			recycler?.scrollToPosition(scrollPosition)
		}

		progress?.visibility = View.GONE
		refresh?.isRefreshing = false
		refresh?.isEnabled = true

		viewModel.startSendPrefilled(requireActivity())
	}

	private fun messagesException(e: Exception) {
		if (messagesRequest == null) {
			return
		}

		messagesRequest = null
		progress?.visibility = View.GONE
		refresh?.isRefreshing = false
		refresh?.isEnabled = true

		if (checkEvent(IQChatEvent.MessagesLoadException::class.java)) {
			sendChatEvent(IQChatEvent.MessagesLoadException(e))
		} else {
			showMessagesErrorAlert(e)
		}
	}

	private fun messageReceived(message: ChatMessage) {
		if (messagesRequest == null) {
			return
		}

		checkDisableFreeText(message)
		adapter?.received(message)

		if (!message.My) {
			maybeScrollToBottomOnNewMessage()
		}

		if (btnScrollToBottom?.isVisible == true) {
			btnScrollToBottomDot?.isVisible = true
		}
	}

	private fun messageSent(message: ChatMessage) {
		if (messagesRequest == null) {
			return
		}

		adapter?.sent(message)
		maybeScrollToBottomOnNewMessage(true)
	}

	private fun messageUploaded(message: ChatMessage) {
		if (messagesRequest == null) {
			return
		}

		adapter?.updated(message)
		maybeScrollToBottomOnNewMessage()
		sendNextPendingFile()

		IQLog.d("abctag", "messageUploaded")
		viewModel.sendNextFile(requireActivity())
	}

	private fun messageCancelled(message: ChatMessage) {
		if (messagesRequest == null) {
			return
		}

		adapter?.cancelled(message)
	}

	private fun messageDeleted(message: ChatMessage) {
		if (messagesRequest == null) {
			return
		}

		adapter?.deleted(message)
	}

	private fun eventTyping(event: ChatEvent) {
		if (event.Actor == ActorType.CLIENT) {
			return
		}

		val name = if (event.User != null) event.User?.DisplayName else "Оператор"
		val typingText = "$name ${IQChannelsLanguage.iqChannelsLanguage.operatorTyping}..."

		if (IQChannels.config?.uiOptions?.showBottomTypingBar == true) {
			showBottomTypingBar(typingText)
		} else {
			IQChannels.chatTypingFlow.value = typingText
			Handler(Looper.getMainLooper()).postDelayed(
				{
					if (IQChannels.chatTypingFlow.value == typingText) {
						IQChannels.chatTypingFlow.value = null
					}
				},
				3000
			)
		}
	}

	private fun showBottomTypingBar(typingText: String) {
		val typingTextView = view?.findViewById<TextView?>(R.id.typing)
		typingTextView?.text = typingText
		typingTextView?.applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textOperatorTyping)
		typingTextView?.setBackgroundColor(
			IQStyles.iqChannelsStyles?.answer?.backgroundOperatorTyping?.getColorInt(requireContext())
				?: ContextCompat.getColor(requireContext(), R.color.white)
		)

		typingTextView?.visibility = View.VISIBLE

		Handler(Looper.getMainLooper()).postDelayed(
			{
				typingTextView?.visibility = View.GONE
			},
			3000
		)
	}

	private fun messageUpdated(message: ChatMessage) {
		if (messagesRequest == null) {
			return
		}

		if (message.Error) {
			pendingSendFiles.clear()
		}

		checkDisableFreeText(message)
		adapter?.updated(message)

		checkException(message)

		viewModel.onMessageUpdated(message, requireActivity())
	}

	private fun checkException(message: ChatMessage) {
		val exception = message.UploadExc ?: return
		val errMessage: String?

		when (exception) {
			is HttpException -> {
				errMessage = if (exception.code == 413) {
					IQChannelsLanguage.iqChannelsLanguage.fileWeightError
				} else {
					IQChannelsLanguage.iqChannelsLanguage.textError
				}
			}

			is UnknownHostException -> {
				errMessage = IQChannelsLanguage.iqChannelsLanguage.textError
			}

			is SocketTimeoutException, is TimeoutException, is java.net.SocketException -> {
				errMessage = IQChannelsLanguage.iqChannelsLanguage.textError
			}

			is ChatException -> {
				errMessage = exception.message ?: "Exception"
			}

			else -> {
				IQLog.d(
					"UploadException",
					"Message load exception. Type: ${exception.javaClass}. Body: ${exception.stackTraceToString()}"
				)
				errMessage = "Upload exception"
			}
		}

		ItemClickListener().fileUploadException(errMessage)
	}

	// More messages
	private fun clearMoreMessages() {
		moreMessagesRequest?.cancel()
		moreMessagesRequest = null
	}

	private fun loadMoreMessages() {
		if (!messagesLoaded) {
			refresh?.isRefreshing = false
			return
		}
		if (moreMessagesRequest != null) {
			return
		}

		moreMessagesRequest = IQChannels.loadMoreMessages(object : Callback<List<ChatMessage>?> {
			override fun onResult(result: List<ChatMessage>?) {
				result?.let { moreMessagesLoaded(it) }
			}

			override fun onException(e: Exception) {
				moreMessagesException(e)
			}
		})
	}

	private fun moreMessagesException(e: Exception) {
		if (moreMessagesRequest == null) {
			return
		}

		moreMessagesRequest = null
		refresh?.isRefreshing = false

		if (checkEvent(IQChatEvent.MessagesLoadMoreException::class.java)) {
			sendChatEvent(IQChatEvent.MessagesLoadMoreException(e))
		} else {
			showMessagesErrorAlert(e)
		}
	}

	private fun moreMessagesLoaded(moreMessages: List<ChatMessage>) {
		if (moreMessagesRequest == null) {
			return
		}

		moreMessagesRequest = null
		refresh?.isRefreshing = false
		adapter?.loadedMore(moreMessages)
	}

	// Attach
	private fun showAttachChooser() {
		showAttachChooser(false)
	}

	private fun showAttachChooser(withCamera: Boolean) {
		// Try to create a camera intent.
		var cameraIntent: Intent? = null
		if (withCamera) {
			val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
			try {
				if (intent.resolveActivity(requireActivity().packageManager) != null) {
					val tmpDir = File(requireContext().cacheDir, "files")
					if (!tmpDir.exists()) {
						tmpDir.mkdirs()
					}
					val tmp = File.createTempFile("image", ".jpg", tmpDir)
					tmp.deleteOnExit()
					val outputUri = FileProvider.getUriForFile(
						requireContext(),
						String.format("%s.iqchannels.fileprovider", requireContext().packageName),
						tmp
					)
					intent.putExtra(MediaStore.EXTRA_OUTPUT, outputUri)
					intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
					intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
					cameraTempFile = tmp
				}
				cameraIntent = intent
			} catch (e: IOException) {
				IQLog.e(
					TAG, String.format(
						"showAttachChooser: Failed to create a temp file for the camera, e=%s", e
					)
				)
			}
		}

		// Create a gallery intent.
		val galleryIntent = Intent(Intent.ACTION_OPEN_DOCUMENT)
		galleryIntent.addCategory(Intent.CATEGORY_OPENABLE)
		galleryIntent.type = "*/*"

		galleryIntent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
			"image/*", "audio/*", "video/*", "text/*", "application/*"
		))

		galleryIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

		// Create and start an intent chooser.
		val chooser = Intent.createChooser(galleryIntent, "")
		if (cameraIntent != null) {
			chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf<Parcelable>(cameraIntent))
		}

		requestPickImageFromFiles.launch(chooser)
	}

	// Gallery
	private fun onGalleryResult(uri: Uri) {
		selectedFile = viewModel.prepareFile(uri, requireActivity())

		lifecycleScope.launch(Dispatchers.Main) {
			clFile?.showSelectedFile(selectedFile)
			sendButton?.isVisible = true
		}
	}

	private fun sendMultipleFiles(fileUris: List<Uri>) {
		lifecycleScope.launch {
			val prepared = fileUris.take(10).mapNotNull { uri ->
				viewModel.prepareFile(uri, requireActivity())?.let { uri to it }
			}

			if (prepared.isEmpty()) {
				return@launch
			}

			selectedFiles.clear()
			selectedFiles.addAll(prepared.map { it.second })
			selectedFile = selectedFiles.first()

			withContext(Dispatchers.Main) {
				renderSelectedFiles(prepared)
				sendButton?.isVisible = true
			}
		}
	}

	private fun renderSelectedFiles(files: List<Pair<Uri, File>>) {
		val container = selectedFilesContainer ?: return
		container.removeAllViews()
		selectedFilesWrap?.visibility = View.VISIBLE
		clFile?.visibility = View.GONE

		val density = resources.displayMetrics.density

		val images = files.filter { (uri, _) ->
			context?.contentResolver?.getType(uri)?.startsWith("image/") == true
		}
		val docs = files.filter { (uri, _) ->
			context?.contentResolver?.getType(uri)?.startsWith("image/") != true
		}

		if (images.isNotEmpty()) {
			val scroll = HorizontalScrollView(requireContext()).apply {
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.MATCH_PARENT,
					LinearLayout.LayoutParams.WRAP_CONTENT
				)
				isHorizontalScrollBarEnabled = false
			}

			val strip = LinearLayout(requireContext()).apply {
				orientation = LinearLayout.HORIZONTAL
				setPadding((16 * density).toInt(), (12 * density).toInt(), 0, (12 * density).toInt())
			}

			images.take(10).forEach { (uri, _) ->
				val thumb = ShapeableImageView(requireContext()).apply {
					layoutParams = LinearLayout.LayoutParams(
						(56 * density).toInt(),
						(56 * density).toInt()
					).apply {
						marginEnd = (8 * density).toInt()
					}
					scaleType = ImageView.ScaleType.CENTER_CROP
					shapeAppearanceModel = ShapeAppearanceModel.builder()
						.setAllCornerSizes(8 * density)
						.build()
				}
				thumb.setImageURI(uri)
				strip.addView(thumb)
			}

			if (images.size > 10) {
				strip.addView(
					TextView(requireContext()).apply {
						layoutParams = LinearLayout.LayoutParams(
							LinearLayout.LayoutParams.WRAP_CONTENT,
							LinearLayout.LayoutParams.WRAP_CONTENT
						).apply {
							gravity = Gravity.CENTER_VERTICAL
							marginEnd = (8 * density).toInt()
						}
						text = "+ ${images.size - 10}"
						setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
						setTextColor(ContextCompat.getColor(requireContext(), R.color.text_color))
					}
				)
			}

			scroll.addView(strip)
			container.addView(scroll)
		}

		if (docs.isNotEmpty()) {
			val row = LinearLayout(requireContext()).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
			}

			val icon = ImageView(requireContext()).apply {
				layoutParams = LinearLayout.LayoutParams((39 * density).toInt(), (39 * density).toInt()).apply {
					marginStart = (5 * density).toInt()
					marginEnd = (10 * density).toInt()
				}
				setImageResource(R.drawable.doc_32)
				imageTintList = ColorStateList.valueOf(
					ContextCompat.getColor(requireContext(), R.color.other_file_icon)
				)
			}

			val texts = LinearLayout(requireContext()).apply {
				orientation = LinearLayout.VERTICAL
				layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
					marginStart = (8 * density).toInt()
					marginEnd = (8 * density).toInt()
				}
			}

			val name = TextView(requireContext()).apply {
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.WRAP_CONTENT,
					LinearLayout.LayoutParams.WRAP_CONTENT
				)
				text = docs.first().second.name
				maxLines = 2
				ellipsize = TextUtils.TruncateAt.END
				applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)
			}

			val size = TextView(requireContext()).apply {
				layoutParams = LinearLayout.LayoutParams(
					LinearLayout.LayoutParams.WRAP_CONTENT,
					LinearLayout.LayoutParams.WRAP_CONTENT
				)
				text = android.text.format.Formatter.formatShortFileSize(
					requireContext(), docs.first().second.length()
				)
				maxLines = 1
				ellipsize = TextUtils.TruncateAt.END
				applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)
			}

			texts.addView(name)
			texts.addView(size)
			row.addView(icon)
			row.addView(texts)

			if (docs.size > 1) {
				row.addView(
					TextView(requireContext()).apply {
						layoutParams = LinearLayout.LayoutParams(
							LinearLayout.LayoutParams.WRAP_CONTENT,
							LinearLayout.LayoutParams.WRAP_CONTENT
						).apply {
							marginStart = (8 * density).toInt()
							marginEnd = (8 * density).toInt()
						}
						text = "+ ${docs.size - 1}"
						maxLines = 1
						applyIQStyles(IQStyles.iqChannelsStyles?.answer?.textMessage)
					}
				)
			}

			container.addView(row)
		}
	}

	private fun hideReplying() {
		clReply?.visibility = View.GONE
		replyingMessage = null
	}

	private fun setPmInputBlocked(blocked: Boolean) {
		if (blocked) {
			sendLayout?.visibility = View.GONE
			tvNoPersonalManager?.visibility = View.VISIBLE
			hideReplying()
			hideSelectedFile()
		} else {
			sendLayout?.visibility = View.VISIBLE
			tvNoPersonalManager?.visibility = View.GONE
		}
	}

	private fun pmChatBlockedChanged(blocked: Boolean, chatId: Long?) {
		if (chatType != ChatType.PERSONAL_MANAGER) {
			return
		}
		if (blocked && chatId != null && chatId != 0L &&
			currentChatId != null && chatId != currentChatId
		) {
			return
		}
		setPmInputBlocked(blocked)
	}

	private fun startReplying(chatMessage: ChatMessage) {
		replyingMessage = chatMessage
		clReply?.showReplyingMessage(chatMessage)
		clReply?.post { maybeScrollToBottomOnNewMessage() }
	}

	private fun hideSelectedFile() {
		clFile?.visibility = View.GONE
		selectedFilesWrap?.visibility = View.GONE
		selectedFilesContainer?.removeAllViews()
		selectedFiles.clear()
		sendButton?.isVisible = !sendText?.text.isNullOrEmpty()
		selectedFile = null
	}

	// Camera
	private fun onCameraResult(resultCode: Int) {
		if (resultCode != Activity.RESULT_OK || cameraTempFile == null) {
			IQLog.i(
				TAG, String.format(
					"onCameraResult: Did not capture a photo, activity result=%d", resultCode
				)
			)

			cameraTempFile?.delete()
			return
		}
		val file: File

		try {
			// Create a dst file.
			var dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
			val app = resources.getString(R.string.app_name)
			if (app.isNotEmpty()) {
				dir = File(dir, app)
				dir.mkdirs()
			}
			val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_").format(Date())
			file = File.createTempFile(timestamp, ".jpg", dir)
			copy(cameraTempFile, file)
			cameraTempFile?.delete()
			cameraTempFile = null
		} catch (e: IOException) {
			IQLog.e(TAG, String.format("showCamera: Failed to save a captured file, error=%s", e))
			return
		}

		addCameraPhotoToGallery(file)
		val text = sendText?.text.toString()
		sendText?.setText("")

		IQChannels.sendFile(file, text, replyingMessage?.Id)
		hideReplying()
	}

	private fun addCameraPhotoToGallery(file: File) {
		val scanIntent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
		val contentUri = Uri.fromFile(file)
		scanIntent.setData(contentUri)
		activity?.sendBroadcast(scanIntent)
	}

	// Send
	private fun enableSend() {
		sendText?.isEnabled = true
		attachButton?.isEnabled = true
		sendButton?.isEnabled = true
	}

	private fun disableSend() {
		sendText?.isEnabled = false
		attachButton?.isEnabled = false
		sendButton?.isEnabled = false
	}

	private fun sendMessage() {
//		if(sendingFile){
//			return
//		}
		val text = sendText?.text.toString()
		sendText?.setText("")

		if (text == "/version_sdk") {
			IQChannels.handleVersion()
			return
		}

		var replyToMessageId: Long? = null
		if (replyingMessage != null) {
			replyToMessageId = replyingMessage?.Id
		}

		if (selectedFiles.size > 1) {
			val files = selectedFiles.toList()
			selectedFiles.clear()

			pendingSendFiles.clear()
			pendingSendFiles.addAll(files.drop(1))

			IQChannels.sendFile(files.first(), text, replyToMessageId)
		} else if (selectedFile != null) {
			IQChannels.sendFile(selectedFile, text, replyToMessageId)
		} else {
			IQChannels.send(text, replyToMessageId)
		}
		hideSelectedFile()
		hideReplying()
		adapter?.deleteNewMsgHeader()
	}

	private fun sendMessage(text: String?) {
		IQChannels.send(text, null)
		hideReplying()
	}

	private fun sendSingleChoice(singleChoice: SingleChoice) {
		IQChannels.sendPostbackReply(singleChoice.ChatMessageId, singleChoice.title, singleChoice.value)
	}

	private fun sendAction(action: Action) {
		IQChannels.sendPostbackReply(action.ChatMessageId, action.Title, action.Payload)
	}

	// Error alerts
	private fun showMessagesErrorAlert(e: Exception?) {
		val builder = AlertDialog.Builder(context)
			.setTitle("Error")
			.setNeutralButton("Ok", null)

		if (e != null) {
			builder.setMessage(e.toString())
		} else {
			builder.setMessage("Unknown exception")
		}

		builder.show()
	}


	private fun onChannelChange(channel: String) {
		IQChannels.configureClient(
			IQChannelsConfig(
				address = IQChannelsConfigRepository.config?.address,
				channels = IQChannelsConfigRepository.config?.channels,
				chatToOpen = channel,
				disableSSLValidation = IQChannelsConfigRepository.config?.disableSSLValidation ?: false,
								disableScreenshots = IQChannelsConfigRepository.config?.disableScreenshots ?: false,
				uiOptions = IQChannelsConfigRepository.config?.uiOptions ?: UIOptions()
			)
		)
		chatType = ChatType.REGULAR
		IQChannelsConfigRepository.credentials?.let { IQChannels.login(it) }
		offerLifecycle.tracker?.flush(ru.iqchannels.sdk.analytics.AnalyticsSkipReason.LEFT_CHANNEL)
		refreshOfferTracking()
	}

	private fun refreshOfferTracking() {
		val channel = IQChannels.config?.chatToOpen
		val threshold = IQChannels.analytics.offerThresholdMs()
		if (threshold == null || channel == null) {
			teardownOfferTracking()
			return
		}
		when (val outcome = offerLifecycle.refresh(channel, threshold)) {
			is ru.iqchannels.sdk.analytics.TrackerLifecycle.RefreshOutcome.Recreated -> {
				teardownOfferTracking()
				attachOfferTracking(outcome.tracker)
			}
			is ru.iqchannels.sdk.analytics.TrackerLifecycle.RefreshOutcome.Unchanged -> {
				if (offerWatcher == null) {
					attachOfferTracking(outcome.tracker)
				}
			}
			ru.iqchannels.sdk.analytics.TrackerLifecycle.RefreshOutcome.None -> Unit
		}
	}

	private fun attachOfferTracking(tracker: ru.iqchannels.sdk.analytics.ViewabilityTracker) {
		if (view == null) {
			return
		}
		tracker.onRead = { messageId, durationMs ->
			trackOffer(messageId, readDurationMs = durationMs, skipReason = null)
		}
		tracker.onSkipped = { messageId, reason ->
			trackOffer(messageId, readDurationMs = null, skipReason = reason)
		}

		val currentRecycler = recycler ?: return
		val currentAdapter = adapter ?: return
		val watcher = ru.iqchannels.sdk.analytics.OfferVisibilityWatcher(
			recyclerView = currentRecycler,
			messageAt = { position -> currentAdapter.messageAt(position) }
		)
		watcher.onOfferShown = { message -> tracker.show(message.Id) }
		watcher.onOfferHidden = { message ->
			tracker.hide(message.Id, ru.iqchannels.sdk.analytics.AnalyticsSkipReason.SCROLLED_PAST)
		}
		watcher.start()
		offerWatcher = watcher

		offerTicker = viewLifecycleOwner.lifecycleScope.launch {
			viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
				while (isActive) {
					delay(250)
					tracker.tick()
				}
			}
		}
	}

	private fun teardownOfferTracking() {
		offerWatcher?.stop()
		offerWatcher = null
		offerTicker?.cancel()
		offerTicker = null
	}

	private fun trackOffer(
		messageId: Long,
		readDurationMs: Int?,
		skipReason: ru.iqchannels.sdk.analytics.AnalyticsSkipReason?
	) {
		adapter?.findMessageById(messageId) ?: return
		val channelId = IQChannels.auth?.Client?.ChannelId
		val type: ru.iqchannels.sdk.analytics.AnalyticsEventType
		val payload: Map<String, Any?>
		if (readDurationMs != null) {
			type = ru.iqchannels.sdk.analytics.AnalyticsEventType.OFFER_READ
			payload = ru.iqchannels.sdk.analytics.AnalyticsEvent.offerReadPayload(
				messageId, channelId, readDurationMs.toLong()
			)
		} else {
			val reason = skipReason ?: return
			type = ru.iqchannels.sdk.analytics.AnalyticsEventType.OFFER_SKIPPED
			payload = ru.iqchannels.sdk.analytics.AnalyticsEvent.offerSkippedPayload(
				messageId, channelId, reason
			)
		}
		IQChannels.analytics.track(type, payload)
	}

	private fun sendChatEvent(event: IQChatEvent) {
		setFragmentResult(
			REQUEST_KEY,
			bundleOf(
				RESULT_KEY_EVENT to event
			)
		)
	}

	private fun checkEvent(event: Class<out IQChatEvent>): Boolean {
		return handledEvents?.any {
			it.isAssignableFrom(event)
		} ?: false
	}

	private fun checkForUnreadMessages(messages: List<ChatMessage>): MutableList<ChatMessage>? {
		val firstUnreadMsg = messages.find { !it.My && !it.Read && it.Text?.isNotBlank() == true }
		if (firstUnreadMsg == null) {
			lastUnreadMsgIndex = -1
			return null
		}

		val index = messages.indexOf(firstUnreadMsg)
		lastUnreadMsgIndex = index

		val messagesMutable = messages.toMutableList()
		val newMsgHeader = ChatMessage().apply {
			Read = true
			System = true
			NewMsgHeader = true
			Date = Date()
		}
		messagesMutable.add(index, newMsgHeader)
		return messagesMutable
	}

	private inner class ItemClickListener : ChatMessagesAdapter.ItemClickListener {
		override fun onFileClick(url: String, fileName: String) {
			val fragmentTransaction = childFragmentManager.beginTransaction()
			fragmentTransaction.add(FileActionsChooseFragment.newInstance(url, fileName), null)
			fragmentTransaction.commit()
		}

		override fun onImageClick(message: ChatMessage) {
			val senderName: String? = if (message.My) {
				if (message.Client != null) message.Client?.Name else ""
			} else {
				if (message.User != null) message.User?.DisplayName else ""
			}

			val imageUrl: String? = if (message.File != null) message.File?.imageUrl else ""
			val date = message.Date

			if (senderName != null && imageUrl != null && date != null) {
				ImagePreviewFragment.newInstance(
					senderName, date, imageUrl
				).show(parentFragmentManager, "ImagePreviewFragment")
			}
		}

		override fun onImageFileClick(message: ChatMessage, file: UploadedFile) {
			val senderName: String? = if (message.My) {
				if (message.Client != null) message.Client?.Name else ""
			} else {
				if (message.User != null) message.User?.DisplayName else ""
			}

			val imageUrl = file.imageUrl ?: file.Url
			val date = message.Date

			if (senderName != null && imageUrl != null && date != null) {
				ImagePreviewFragment.newInstance(
					senderName, date, imageUrl
				).show(parentFragmentManager, "ImagePreviewFragment")
			}
		}

		override fun onButtonClick(message: ChatMessage, singleChoice: SingleChoice) {
			sendSingleChoice(singleChoice)
			disableFreeText(false)
		}

		override fun onActionClick(message: ChatMessage, action: Action) {
			when (action.Action) {
				ActionType.POSTBACK -> sendAction(action)
				ActionType.OPEN_URL -> {
					IQChannels.openLink(action.URL ?: return, null)
				}

				ActionType.SAY_SOMETHING -> sendMessage(action.Title)
				else -> Unit
			}
		}

		private var activeCopyPopup: PopupWindow? = null
		private var copyPopupAnchor: View? = null

		override fun onMessageLongClick(message: ChatMessage, anchor: View) {
			if (message.System) {
				return
			}

			activeCopyPopup?.dismiss()
			val popupAnchor = clampedMenuAnchor(anchor) ?: return
			showMessageActionsMenu(message, popupAnchor)
		}

		private fun showMessageActionsMenu(message: ChatMessage, anchor: View) {
			val context = anchor.context
			val content = LayoutInflater.from(context).inflate(R.layout.message_actions_menu, null)
			val actionCopy = content.findViewById<View>(R.id.action_copy)
			val actionReply = content.findViewById<View>(R.id.action_reply)
			val divider = content.findViewById<View>(R.id.actions_divider)
			content.findViewById<TextView>(R.id.tv_copy).text = IQChannelsLanguage.iqChannelsLanguage.copy
			content.findViewById<TextView>(R.id.tv_reply).text = IQChannelsLanguage.iqChannelsLanguage.reply

			val canCopy = !message.Text.isNullOrEmpty()
			val canReply = message.Id > 0
			if (!canCopy && !canReply) {
				removeCopyPopupAnchor()
				return
			}
			actionCopy.isVisible = canCopy
			actionReply.isVisible = canReply
			divider.isVisible = canCopy && canReply

			val menuWidth = context.resources.displayMetrics.widthPixels / 2
			val popup = PopupWindow(content, menuWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true)
			popup.isOutsideTouchable = true
			popup.setBackgroundDrawable(ColorDrawable())
			popup.elevation = 8f

			actionCopy.setOnClickListener {
				popup.dismiss()
				copyMessageText(message)
			}
			actionReply.setOnClickListener {
				popup.dismiss()
				startReplying(message)
			}
			popup.setOnDismissListener {
				if (activeCopyPopup === popup) {
					activeCopyPopup = null
				}
				removeCopyPopupAnchor()
			}

			activeCopyPopup = popup

			content.measure(
				View.MeasureSpec.makeMeasureSpec(menuWidth, View.MeasureSpec.EXACTLY),
				View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
			)
			val menuHeight = content.measuredHeight

			val anchorLocation = IntArray(2)
			anchor.getLocationOnScreen(anchorLocation)
			val screenWidth = context.resources.displayMetrics.widthPixels
			val screenHeight = context.resources.displayMetrics.heightPixels

			var xOffset = if (message.My) anchor.width - menuWidth else 0
			val left = (anchorLocation[0] + xOffset).coerceIn(0, screenWidth - menuWidth)
			xOffset = left - anchorLocation[0]

			val fitsBelow = anchorLocation[1] + anchor.height + menuHeight <= screenHeight
			val yOffset = if (fitsBelow) 0 else -(anchor.height + menuHeight)

			popup.showAsDropDown(anchor, xOffset, yOffset)
		}

		private fun copyMessageText(message: ChatMessage) {
			message.Text?.let { text ->
				val clipboard =
					requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
				val clip = ClipData.newPlainText(text, text)
				clipboard.setPrimaryClip(clip)

				val isXiaomi =
					Build.MANUFACTURER.equals("xiaomi", ignoreCase = true)
				val isBelowTiramisu =
					Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

				if (isBelowTiramisu || isXiaomi) {
					tnwMsgCopied?.show()
				}
			}
		}

		private fun clampedMenuAnchor(anchor: View): View? {
			val rect = Rect()
			if (!anchor.getGlobalVisibleRect(rect) || rect.isEmpty) {
				return null
			}
			if (rect.width() == anchor.width && rect.height() == anchor.height) {
				return anchor
			}

			val root = view as? ViewGroup ?: return anchor
			val rootLocation = IntArray(2)
			root.getLocationOnScreen(rootLocation)

			val left = rect.left - rootLocation[0]
			val top = rect.top - rootLocation[1]

			val popupAnchor = View(root.context)
			popupAnchor.visibility = View.INVISIBLE
			val layoutParams = FrameLayout.LayoutParams(rect.width(), rect.height())
			layoutParams.gravity = Gravity.TOP or Gravity.START
			layoutParams.leftMargin = left
			layoutParams.topMargin = top
			popupAnchor.layoutParams = layoutParams
			root.addView(popupAnchor)
			popupAnchor.measure(
				View.MeasureSpec.makeMeasureSpec(rect.width(), View.MeasureSpec.EXACTLY),
				View.MeasureSpec.makeMeasureSpec(rect.height(), View.MeasureSpec.EXACTLY)
			)
			popupAnchor.layout(left, top, left + rect.width(), top + rect.height())
			copyPopupAnchor = popupAnchor
			return popupAnchor
		}

		private fun removeCopyPopupAnchor() {
			copyPopupAnchor?.let { anchor ->
				(anchor.parent as? ViewGroup)?.removeView(anchor)
			}
			copyPopupAnchor = null
		}

		override fun fileUploadException(errorMessage: String?) {
			val backdrop = ErrorPageBackdropDialog.newInstance(errorMessage)
			backdrop.show(childFragmentManager, ErrorPageBackdropDialog.TRANSACTION_TAG)
		}

		override fun onReplyMessageClick(message: ChatMessage) {
			adapter?.getItemPosition(message)?.let {
				if (it >= 0) {
					recycler?.smoothScrollToPosition(it)
				}
			}
		}
	}

	private fun changeStyleButton(enabled: Boolean?) {
		if(enabled == true) {
			IQStyles.iqChannelsStyles?.signup?.button?.backgroundEnabled
				?.let {
					signupButton?.setBackgroundDrawable(it, null)
				}
			signupButton?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.button?.textEnabled)
		}else{
			IQStyles.iqChannelsStyles?.signup?.button?.backgroundDisabled
				?.let {
					signupButton?.setBackgroundDrawable(it, null)
				}
			signupButton?.applyIQStyles(IQStyles.iqChannelsStyles?.signup?.button?.textDisabled)
		}
	}
}