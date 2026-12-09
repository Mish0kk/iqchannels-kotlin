package ru.iqchannels.sdk.app

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.SharedPreferences
import android.os.Handler
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.ResponseBody
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.IQLogFileManager
import ru.iqchannels.sdk.configs.GetConfigsInteractorImpl
import ru.iqchannels.sdk.domain.models.ChatType
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.http.HttpCallback
import ru.iqchannels.sdk.http.HttpClient
import ru.iqchannels.sdk.http.HttpException
import ru.iqchannels.sdk.http.HttpProgressCallback
import ru.iqchannels.sdk.http.HttpRequest
import ru.iqchannels.sdk.http.HttpSseListener
import ru.iqchannels.sdk.http.retrofit.NetworkModule
import ru.iqchannels.sdk.localization.IQLanguage
import ru.iqchannels.sdk.rels.Rels
import ru.iqchannels.sdk.room.AppDatabase
import ru.iqchannels.sdk.room.DatabaseInstance
import ru.iqchannels.sdk.room.DatabaseMessage
import ru.iqchannels.sdk.room.MessageDao
import ru.iqchannels.sdk.room.toChatMessage
import ru.iqchannels.sdk.room.toDatabaseMessage
import ru.iqchannels.sdk.schema.ActorType
import ru.iqchannels.sdk.schema.ChannelsQuery
import ru.iqchannels.sdk.schema.ChatEvent
import ru.iqchannels.sdk.schema.ChatEventQuery
import ru.iqchannels.sdk.schema.ChatEventType
import ru.iqchannels.sdk.schema.ChatException
import ru.iqchannels.sdk.schema.ChatExceptionCode
import ru.iqchannels.sdk.schema.ChatMessage
import ru.iqchannels.sdk.schema.ChatMessageForm
import ru.iqchannels.sdk.schema.ChatPayloadType
import ru.iqchannels.sdk.schema.Client
import ru.iqchannels.sdk.schema.ChatSettings
import ru.iqchannels.sdk.schema.ChatSettingsQuery
import ru.iqchannels.sdk.schema.ProductForm
import ru.iqchannels.sdk.schema.ClientAuth
import ru.iqchannels.sdk.schema.ClientTypingForm
import ru.iqchannels.sdk.schema.FileImageSize
import ru.iqchannels.sdk.schema.FileType
import ru.iqchannels.sdk.schema.GreetingSettings
import ru.iqchannels.sdk.schema.InfoChatSettings
import ru.iqchannels.sdk.schema.InfoChatSettingsResponse
import ru.iqchannels.sdk.schema.LanguageQuery
import ru.iqchannels.sdk.schema.LanguageResponse
import ru.iqchannels.sdk.schema.MaxIdQuery
import ru.iqchannels.sdk.schema.RatingPollClientAnswerInput
import ru.iqchannels.sdk.schema.ResponseError
import ru.iqchannels.sdk.schema.UploadedFile
import ru.iqchannels.sdk.schema.User
import java.io.File
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

object IQChannels {

	private const val TAG = "iqchannels"
	private const val ANONYMOUS_TOKEN = "anonymous_token"
	private const val READ_FLUSH_DELAY_MILLIS = 500L
	const val SDK_VERSION = "2.4.8"

	// Config and login
	internal var config: IQChannelsConfig? = null
	private var client: HttpClient? = null
	private var handler: Handler? = null // Always nonnull where used.
	private var preferences: SharedPreferences? = null
	private var appContext: Context? = null
	private var analyticsSource: String? = null

	internal val httpClient: HttpClient?
		get() = client

	fun openLink(url: String, message: ru.iqchannels.sdk.schema.ChatMessage?) {
		val trackingId = ru.iqchannels.sdk.analytics.AnalyticsLink.trackingIdFromUrl(url)
		if (trackingId != null) {
			val payload = ru.iqchannels.sdk.analytics.AnalyticsEvent.linkClickPayload(
				trackingId = trackingId,
				messageId = message?.Id?.takeIf { it > 0 },
				channelId = message?.ChatId?.takeIf { it > 0 }
			)
			analytics.track(ru.iqchannels.sdk.analytics.AnalyticsEventType.LINK_CLICK, payload)
		}
		val context = appContext ?: return
		try {
			val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
				.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
			context.startActivity(intent)
		} catch (e: ActivityNotFoundException) {
			IQLog.e(TAG, "No activity to open url")
		}
	}

	internal val analytics by lazy {
		ru.iqchannels.sdk.analytics.AnalyticsManager(
			scope = coroutineScope,
			isOnline = { ru.iqchannels.sdk.analytics.NetworkStateWatcher.isOnline(appContext) }
		)
	}

	private val networkStateWatcher = ru.iqchannels.sdk.analytics.NetworkStateWatcher()

	private var token: String? = null
	var credentials: String? = null
	private var signupName: String? = null

	private val excHandler = CoroutineExceptionHandler { _, throwable ->
		IQLog.e(TAG, "IQChannels", throwable)
	}

	private val coroutineScope = CoroutineScope(
		SupervisorJob() + Dispatchers.IO + CoroutineName("IQChannels-coroutine-worker") + excHandler
	)
	var fileСhooser: Boolean = false
	var sendingFile: Boolean = false

	// Auth
	var auth: ClientAuth? = null
		private set
	@Volatile
	var authRequest: HttpRequest? = null
		private set
	var authFailed: Boolean = false
	var authScreenEnabled: Boolean = true


	private var authAttempt = 0
	private val listeners: MutableSet<IQChannelsListener>

	// Push token
	private var pushToken: String? = null
	private var isHuawei: Boolean = false
	private var pushTokenSent = false
	private var pushTokenAttempt = 0
	private var pushTokenRequest: HttpRequest? = null

	// Chat status
	private val chatStatusTracker = ChatStatusTracker()
	private var appLifecycleCallbacksRegistered = false

	// Personal manager
	internal var pmHasPersonalManager: Boolean? = null
	internal var pmHasActiveChat: Boolean? = null
	internal var pmChatExists: Boolean? = null

	// Unread
	private var unread = 0
	private var unreadAttempt = 0
	private var unreadRequest: HttpRequest? = null
	private val unreadListeners: MutableSet<UnreadListener>


	private var advancedUnread: AdvancedUnread? = null
	private var advancedUnreadAttempt = 0
	private var advancedUnreadRequest: HttpRequest? = null
	private val advancedUnreadListeners: MutableSet<AdvancedUnreadListener>

	private var advancedUnreadEventsAttempt = 0
	private var advancedUnreadEventsRequest: HttpRequest? = null

	var channels: List<String>? = null

	// Messages
	private var messages: MutableList<ChatMessage>? = null
	private var messageRequest: HttpRequest? = null
	private val messageListeners: MutableSet<MessagesListener>

	// More messages
	private var moreMessageRequest: HttpRequest? = null
	private val moreMessageCallbacks: MutableSet<Callback<List<ChatMessage>?>>

	// Events
	private var eventsAttempt = 0
	private var eventsRequest: HttpRequest? = null

	// Received queue
	private var receiveAttempt = 0
	private val receivedQueue: MutableSet<Long>
	private var receivedRequest: HttpRequest? = null

	// Read queue
	private var readAttempt = 0
	private val readQueue: MutableSet<Long>
	private var readRequest: HttpRequest? = null
	private var readFlushRunnable: Runnable? = null

	// Send queue
	private var localId: Long = 0
	private val sendQueue: MutableList<ChatMessageForm>
	private var sendRequest: HttpRequest? = null
	private var sendTypingRequest: HttpRequest? = null

	// chat
	@Volatile
	var chatType: ChatType = ChatType.REGULAR
	var chatTitleFlow = MutableStateFlow<String?>(null)
	var chatSubtitleFlow = MutableStateFlow<String?>(null)
	var chatTypingFlow = MutableStateFlow<String?>(null)

	internal var sslBypassEnabled: Boolean = false

	internal val trustAllManager: X509TrustManager = object : X509TrustManager {
		override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
		override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
		override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
	}

	internal val sslBypassContext: SSLContext = SSLContext.getInstance("TLS").apply {
		init(null, arrayOf(trustAllManager), SecureRandom())
	}

	private fun applySSLBypassIfNeeded(config: IQChannelsConfig?) {
		val disable = config?.disableSSLValidation ?: false
		sslBypassEnabled = disable
		if (disable) {
			HttpsURLConnection.setDefaultSSLSocketFactory(sslBypassContext.socketFactory)
			HttpsURLConnection.setDefaultHostnameVerifier { _, _ -> true }
			IQLog.e(TAG, "SSL certificate validation is DISABLED")
		}
	}
	var isInfoChat: Boolean = false
	var isAnonim: Boolean = false

	internal var systemChat: Boolean = false
	private var chatSettingsRequest: HttpRequest? = null

	internal var infoChatSettings: InfoChatSettings? = null
	private var infoChatSettingsRequest: HttpRequest? = null

	// Signup greeting
	var signupGreetingSettings: GreetingSettings? = null

	// Database
	private var database: AppDatabase? = null
	var messageDao: MessageDao? = null

	init {
		listeners = HashSet()
		unreadListeners = HashSet()
		advancedUnreadListeners = HashSet()
		messageListeners = HashSet()
		moreMessageCallbacks = HashSet()
		receivedQueue = HashSet()
		readQueue = HashSet()
		sendQueue = ArrayList()
	}

	internal fun getCurrentToken() = client?.getCurrentToken()

	fun addListener(listener: IQChannelsListener): Cancellable {
		listeners.add(listener)
		return object : Cancellable {
			override fun cancel() {
				listeners.remove(listener)
			}
		}
	}

	private fun execute(runnable: Runnable) {
		handler?.post(runnable) ?: runnable.run()
	}

	fun configure(context: Context, config: IQChannelsConfig) {
		IQLogFileManager.init(context)
		initAnalyticsContext(context)
		config.source?.let { analyticsSource = it }
		applySSLBypassIfNeeded(config)

		config.channels?.let {
			channels = config.channels
		}
		config.address?.let {
			if (this.config != null) {
				clear()
			}

			handler = Handler(context.applicationContext.mainLooper)
			this.config = config
			client = HttpClient(config.address, Rels(config.address))
			preferences = context.applicationContext.getSharedPreferences(
				"IQChannels", Context.MODE_PRIVATE
			)
			preferences?.let { ru.iqchannels.sdk.analytics.AnalyticsIdentity.attachPreferences(it) }
		}
		database = DatabaseInstance.getDatabase(context)
		messageDao = database?.messageDao()

		registerAppLifecycleCallbacks(context)
	}

	private fun initPmState(client: Client?) {
		pmHasPersonalManager =
			(client?.PersonalManagerId ?: 0) > 0 || (client?.PersonalManagerGroupId ?: 0) > 0
		pmHasActiveChat = client?.MultiChatsInfo?.PersonalManagerChatAvailable
		pmChatExists = client?.MultiChatsInfo?.PersonalManagerChatExists
	}

	internal fun isPmInputBlocked(): Boolean {
		if (pmHasPersonalManager != false) {
			return false
		}
		return pmHasActiveChat != true
	}

	private fun personalManagerChanged(event: ChatEvent) {
		val hasPm = event.HasPersonalManager ?: return
		pmHasPersonalManager = hasPm
		event.HasActivePmChat?.let {
			pmHasActiveChat = it
		}

		val blocked = isPmInputBlocked()
		IQLog.i(
			TAG, String.format(
				"Personal manager changed, hasPm=%b, hasActivePmChat=%s, blocked=%b",
				hasPm, event.HasActivePmChat, blocked
			)
		)
		for (listener in messageListeners) {
			execute { listener.pmChatBlockedChanged(blocked, event.ChatId) }
		}
	}

	private fun chatClosed(event: ChatEvent) {
		val hasPm = event.HasPersonalManager ?: return
		val currentChatId = messages?.firstOrNull()?.ChatId
		if (currentChatId == null || currentChatId == event.ChatId) {
			pmHasPersonalManager = hasPm
			if (!hasPm) {
				pmHasActiveChat = false
			}
		}

		val blocked = isPmInputBlocked()
		IQLog.i(
			TAG, String.format(
				"PM chat closed, chatId=%d, hasPm=%b, blocked=%b",
				event.ChatId, hasPm, blocked
			)
		)
		for (listener in messageListeners) {
			execute { listener.pmChatBlockedChanged(blocked, event.ChatId) }
		}
	}

	private fun initAnalyticsContext(context: Context) {
		appContext = context.applicationContext
		networkStateWatcher.start(context.applicationContext, onAvailable = {
			analytics.onNetworkAvailable()
		})
	}

	fun configureSystem(context: Context) {
		initAnalyticsContext(context)
		handler = Handler(context.applicationContext.mainLooper)
		preferences = context.applicationContext.getSharedPreferences(
			"IQChannels", Context.MODE_PRIVATE
		)
		preferences?.let { ru.iqchannels.sdk.analytics.AnalyticsIdentity.attachPreferences(it) }

		registerAppLifecycleCallbacks(context)
	}

	fun configureClient(config: IQChannelsConfig) {
		config.address?.let {
			if (this.config != null) {
				clear()
			}

			this.config = config
			config.source?.let { analyticsSource = it }
			applySSLBypassIfNeeded(config)
			client = HttpClient(config.address, Rels(config.address))
		}
	}

	fun signup(name: String?) {
		logout()
		signupName = name
		signupAnonymous()
	}

	fun login(credentials: String) {
		logout()
		isAnonim = false
		this.credentials = credentials
		auth()
	}

	internal suspend fun login2(credentials: String): ClientAuth {
		logout()
		this.credentials = credentials
		return auth2()
	}

	fun loginAnonymous() {
		logout()
		authAnonymous()
		isAnonim = true
		token = preferences?.getString(ANONYMOUS_TOKEN, null)
		if (token == null || token?.isEmpty() == true) {
			signup("")
		} else {
			auth()
		}
	}

	fun logout() {
		clear()
		credentials = null
		token = null
		IQLog.i(TAG, "Logout")
	}

	fun logoutAnonymous() {
		logout()
		preferences?.let { preferences ->
			val editor = preferences.edit()
			editor.remove(ANONYMOUS_TOKEN)
			editor.apply()
			IQLog.i(TAG, "Logout anonymous")
		}
	}

	internal fun getBaseUrl() = config?.address

	private fun clear() {
		clearAuth()
		clearPushTokenState()
		chatStatusTracker.reset()
		clearUnread()
		clearMessages()
		clearMoreMessages()
		clearEvents()
		clearReceived()
		clearRead()
		clearSend()
		IQLog.d(TAG, "Cleared")
	}

	// Auth
	private fun clearAuth() {
		analytics.reset()
		authRequest?.cancel()
		auth = null
		authRequest = null
		client?.clearToken()
		signupName = null
		authFailed = false
		pmHasPersonalManager = null
		pmHasActiveChat = null
		pmChatExists = null
		IQLog.d(TAG, "Cleared auth")
	}

	private fun auth() {
		if (auth != null) {
			return
		}
		if (authRequest != null) {
			return
		}
		if (client == null) {
			return
		}
		if (credentials == null && token == null) {
			return
		}

		var request: HttpRequest? = null
		val callback: HttpCallback<ClientAuth> = object : HttpCallback<ClientAuth> {
			override fun onResult(result: ClientAuth?) {
				if (request != null && authRequest !== request) {
					IQLog.i(TAG, "Ignoring stale auth result, the request was cancelled")
					return
				}
				result?.let {
					execute { authComplete(result) }
				}
			}

			override fun onException(exception: Exception) {
				if (request != null && authRequest !== request) {
					IQLog.i(TAG, "Ignoring stale auth exception, the request was cancelled")
					return
				}
				execute { authException(exception) }
			}
		}

		client?.let { client ->
			authAttempt++
			request = if (credentials != null) {
				config?.chatToOpen?.let { channel ->
					credentials?.let { credentials ->
						client.clientsIntegrationAuth(credentials, channel, callback)
					}
				}
			} else {
				token?.let {
					client.clientsAuth(it, callback)
				}
			}
			authRequest = request

			IQLog.i(TAG, String.format("Authenticating, attempt=%d", authAttempt))
			for (listener in listeners) {
				execute { listener.authenticating() }
			}
		}
	}

	private suspend fun auth2(): ClientAuth = suspendCoroutine { continuation ->

		var request: HttpRequest? = null
		val callback: HttpCallback<ClientAuth> = object : HttpCallback<ClientAuth> {
			override fun onResult(result: ClientAuth?) {
				if (request != null && authRequest !== request) {
					continuation.resumeWithException(
						CancellationException("Auth request was cancelled")
					)
					return
				}
				result?.let {
					authFailed = false
					continuation.resume(it)
				}
			}

			override fun onException(exception: Exception) {
				if (request != null && authRequest !== request) {
					continuation.resumeWithException(
						CancellationException("Auth request was cancelled")
					)
					return
				}
				authFailed = true
				continuation.resumeWithException(exception)
			}
		}

		client?.let { client ->
			authAttempt++
			request = if (credentials != null) {
				config?.chatToOpen?.let { channel ->
					credentials?.let { credentials ->
						client.clientsIntegrationAuth(credentials, channel, callback)
					}
				}
			} else {
				token?.let {
					client.clientsAuth(it, callback)
				}
			}
			authRequest = request

			IQLog.i(TAG, String.format("Authenticating, attempt=%d", authAttempt))
		}
	}

	private fun authException(exception: Exception) {
		if (authRequest == null) {
			IQLog.e(TAG, "authException ignored: authRequest is null, exc=%s".format(exception))
			return
		}

		authRequest = null
		authFailed = true

		if (credentials == null) {
			IQLog.e(TAG, String.format("Failed to auth, exc=%s", exception))
			return
		}

		for (listener in listeners) {
			execute { listener.authFailed(exception, authAttempt) }
		}

		handler?.let { handler ->
			val delaySec = Retry.delaySeconds(authAttempt)
			handler.postDelayed({ auth() }, (delaySec * 1000).toLong())
			IQLog.e(
				TAG, String.format(
					"Failed to auth, will retry in %d seconds, exc=%s",
					delaySec, exception
				)
			)
		}
	}

	private fun authComplete(auth: ClientAuth) {
		if (auth.Client == null || auth.Session == null || auth.Session?.Token == null) {
			authException(ChatException(ChatExceptionCode.INVALID, "Invalid client auth"))
			return
		}

		if (authRequest == null) {
			IQLog.e(
				TAG,
				"authComplete ignored: authRequest is null " +
					"(cleared by logout/reconfigure while the auth request was in flight)"
			)
			return
		}

		authRequest = null
		authFailed = false

		analytics.configure(
			clientIntegrationId = auth.Client?.CRMClientId,
			projectId = auth.Client?.ProjectId,
			config = auth.analytics,
			source = analyticsSource
		)

		client?.let { client ->
			this.auth = auth
			initPmState(auth.Client)
			authAttempt = 0
			client.setToken(auth.Session?.Token)
			IQLog.i(
				TAG, String.format(
					"Authenticated, clientId=%d, sessionId=%d",
					auth.Client?.Id, auth.Session?.Id
				)
			)
			for (listener in listeners) {
				execute { listener.authComplete(auth) }
			}
			sendPushToken()
			chatStatusTracker.onAuthorized()
			getChatSettings()
			if (advancedUnreadListeners.isNotEmpty()) {
				listenToAdvancedUnread()
			}
			if(auth.Client?.MultiChatsInfo?.ChannelType == "info") {
				chatType = ChatType.INFO
				isInfoChat = true
			}
		}
	}

	// Anonymous auth
	private fun authAnonymous() {
		if (auth != null) {
			return
		}
		if (authRequest != null) {
			return
		}
		if (client == null) {
			return
		}
		token = preferences?.getString(ANONYMOUS_TOKEN, null)

		if (token == null || token?.isEmpty() == true) {
			logout()
			signupAnonymous()
			return
		}

		var request: HttpRequest? = null
		val callback: HttpCallback<ClientAuth> = object : HttpCallback<ClientAuth> {
			override fun onResult(result: ClientAuth?) {
				if (request != null && authRequest !== request) {
					IQLog.i(TAG, "Ignoring stale anonymous auth result, the request was cancelled")
					return
				}
				result?.let {
					execute { authComplete(result) }
				}
			}

			override fun onException(exception: Exception) {
				if (request != null && authRequest !== request) {
					IQLog.i(TAG, "Ignoring stale anonymous auth exception, the request was cancelled")
					return
				}
				execute { authAnonymousException(exception) }
			}
		}

		authAttempt++
		request = token?.let { client?.clientsAuth(it, callback) }
		authRequest = request
		IQLog.i(TAG, String.format("Authenticating anonymous, attempt=%d", authAttempt))
		for (listener in listeners) {
			execute { listener.authenticating() }
		}
	}

	private fun authAnonymousException(exception: Exception) {
		if (authRequest == null) {
			return
		}

		authRequest = null
		if (credentials == null) {
			IQLog.e(TAG, String.format("Failed to auth, exc=%s", exception))
			return
		}

		for (listener in listeners) {
			execute { listener.authFailed(exception, authAttempt) }
		}

		if (exception is ChatException) {
			val code = exception.code
			if (code == ChatExceptionCode.UNAUTHORIZED) {
				IQLog.e(TAG, "Failed to auth, invalid anonymous token")
				assert(preferences != null)
				val editor = preferences?.edit()
				editor?.remove(ANONYMOUS_TOKEN)
				editor?.apply()
				token = null
				logout()
				signupAnonymous()
				return
			}
		}

		handler?.let { handler ->
			val delaySec = Retry.delaySeconds(authAttempt)
			handler.postDelayed({ auth() }, (delaySec * 1000).toLong())
			IQLog.e(
				TAG, String.format(
					"Failed to auth, will retry in %d seconds, exc=%s",
					delaySec, exception
				)
			)
		}
	}

	// Signup anonymous
	private fun signupAnonymous() {
		if (client == null) {
			return
		}

		config?.let { config ->
			val name = signupName
			config.chatToOpen?.let { channel ->
				authRequest =
					client?.clientsSignup(name, channel, object : HttpCallback<ClientAuth> {
						override fun onResult(result: ClientAuth?) {
							result?.let {
								execute { signupComplete(result) }
							}
						}

						override fun onException(exception: Exception) {
							execute { signupException(exception) }
						}
					})
			}


			IQLog.i(TAG, "Signing up anonymous client")
		}

	}

	private fun signupComplete(auth: ClientAuth) {
		if (auth.Client == null || auth.Session == null || auth.Session?.Token == null) {
			signupException(ChatException(ChatExceptionCode.INVALID, "Invalid client auth"))
			return
		}

		if (authRequest == null) {
			return
		}

		isAnonim = true

		preferences?.let { preferences ->
			val editor = preferences.edit()
			editor.putString(ANONYMOUS_TOKEN, auth.Session?.Token)
			editor.apply()
			IQLog.i(TAG, String.format("Signed up anonymous client, clientId=%d", auth.Client?.Id))
			authComplete(auth)
		}

	}

	private fun signupException(exception: Exception) {
		if (authRequest == null) {
			return
		}
		authRequest = null
		IQLog.e(TAG, String.format("Failed to sign up anonymous client, exc=%s", exception))
		for (listener in listeners) {
			execute { listener.authFailed(exception, authAttempt) }
		}

		handler?.let { handler ->
			val delaySec = Retry.delaySeconds(authAttempt)
			handler.postDelayed({
				logout()
				signupAnonymous()}, (delaySec * 1000).toLong())
			IQLog.e(
				TAG, String.format(
					"Failed to signup, will retry in %d seconds, exc=%s",
					delaySec, exception
				)
			)
		}
	}

	suspend fun getAvailableLanguages(): List<IQLanguage>? {
		if (auth == null) {
			return emptyList()
		}

		return suspendCoroutine { continuation ->
			client?.let { client ->
				config?.chatToOpen?.let { channel ->
					client.availableLanguages(
						channel,
						object : HttpCallback<LanguageResponse> {
							override fun onResult(result: LanguageResponse?) {
								continuation.resume(result?.Languages ?: emptyList())
							}

							override fun onException(exception: Exception) {
								IQLog.e(TAG, "Languages loading failed", exception)
								continuation.resumeWithException(exception)
							}
						}
					)
					IQLog.i(TAG, "Loading languages")
				} ?: continuation.resume(emptyList())
			} ?: continuation.resume(emptyList())
		}
	}

	fun setLanguage(code: String) {
		if (auth == null) {
			return
		}
		val query = LanguageQuery().apply {
			Code = code
		}

		client?.let { client ->
			client.setLanguage(
				query,
				object : HttpCallback<ResponseBody> {
					override fun onResult(result: ResponseBody?) {
					}

					override fun onException(exception: Exception) {
						execute { messagesException(exception) }
					}
				}
			)
			IQLog.i(TAG, "Set language")
		}
	}

	// Push token
	fun setPushToken(token: String?, isHuawei: Boolean = false) {
		if (token != null && pushToken != null && token == pushToken) {
			return
		}

		this.isHuawei = isHuawei
		pushToken = token
		pushTokenSent = false
		if (pushTokenRequest != null) {
			pushTokenRequest?.cancel()
			pushTokenRequest = null
		}
		sendPushToken()
	}

	private fun clearPushTokenState() {
		pushTokenRequest?.cancel()
		pushTokenSent = false
		pushTokenAttempt = 0
		pushTokenRequest = null
		IQLog.d(TAG, "Cleared push token state")
	}

	internal fun httpClient(): HttpClient? {
		return client
	}

	internal fun setChatActive(active: Boolean) {
		chatStatusTracker.setChatActive(active)
	}

	private fun registerAppLifecycleCallbacks(context: Context) {
		if (appLifecycleCallbacksRegistered) {
			return
		}
		val application = context.applicationContext as? Application ?: return
		appLifecycleCallbacksRegistered = true

		val startedActivities = java.util.concurrent.atomic.AtomicInteger(0)
		application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
			override fun onActivityStarted(activity: Activity) {
				if (startedActivities.incrementAndGet() == 1) {
					chatStatusTracker.setAppInForeground(true)
				}
			}

			override fun onActivityStopped(activity: Activity) {
				if (startedActivities.decrementAndGet() == 0) {
					chatStatusTracker.setAppInForeground(false)
				}
			}

			override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) {}

			override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) {}

			override fun onActivityResumed(activity: Activity) {}

			override fun onActivityPaused(activity: Activity) {}

			override fun onActivityDestroyed(activity: Activity) {}
		})
	}

	private fun sendPushToken() {
		if (auth == null) {
			return
		}
		if (pushToken == null) {
			return
		}
		if (pushTokenSent) {
			return
		}
		if (pushTokenRequest != null) {
			return
		}

		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				pushToken?.let { pushToken ->
					pushTokenAttempt++
					pushTokenRequest = if (isHuawei) {
						client.pushChannelHMS(channel, pushToken, object : HttpCallback<Void> {
							override fun onResult(result: Void?) {
								execute { onSentPushToken() }
							}

							override fun onException(exception: Exception) {
								execute { onFailedToSendPushToken(exception) }
							}
						})
					} else {
						client.pushChannelFCM(channel, pushToken, object : HttpCallback<Void> {
							override fun onResult(result: Void?) {
								execute { onSentPushToken() }
							}

							override fun onException(exception: Exception) {
								execute { onFailedToSendPushToken(exception) }
							}
						})
					}
					IQLog.i(TAG, String.format("Sending a push token, attempt=%d", pushTokenAttempt))
				}
			}
		}
	}

	private fun onSentPushToken() {
		if (pushTokenRequest == null) {
			return
		}
		pushTokenRequest = null
		pushTokenSent = true
		IQLog.i(TAG, "Sent a push token")
	}

	private fun onFailedToSendPushToken(e: Exception) {
		if (pushTokenRequest == null) {
			return
		}
		pushTokenRequest = null
		val delaySec = Retry.delaySeconds(pushTokenAttempt)
		handler?.postDelayed({ sendPushToken() }, (delaySec * 1000).toLong())
		IQLog.e(
			TAG, String.format(
				"Failed to send a push token, will retyr in %ds, exc=%s",
				delaySec, e
			)
		)
	}

	// Unread
	fun addUnreadListener(listener: UnreadListener): Cancellable {
		Preconditions.checkNotNull(listener, "null listener")
		unreadListeners.add(listener)
		listenToUnread()
		IQLog.d(TAG, String.format("Added an unread listener %s", listener))
		val copy = unread
		execute { listener.unreadChanged(copy) }
		return object : Cancellable {
			override fun cancel() {
				unreadListeners.remove(listener)
				IQLog.d(TAG, String.format("Removed an unread listener %s", listener))
				clearUnreadWhenNoListeners()
			}
		}
	}

	fun addAdvancedUnreadListener(listener: AdvancedUnreadListener): Cancellable {
		Preconditions.checkNotNull(listener, "null listener")
		advancedUnreadListeners.add(listener)
		listenToAdvancedUnread()
		IQLog.d(TAG, String.format("Added an advanced unread listener %s", listener))
		val copy = advancedUnread
		execute { listener.advancedUnreadChanged(copy) }
		return object : Cancellable {
			override fun cancel() {
				advancedUnreadListeners.remove(listener)
				IQLog.d(TAG, String.format("Removed an advanced unread listener %s", listener))
				clearAdvancedUnreadWhenNoListeners()
			}
		}
	}

	private fun clearUnread() {
		unreadRequest?.cancel()
		unread = 0
		unreadAttempt = 0
		unreadRequest = null
		for (listener in unreadListeners) {
			execute { listener.unreadChanged(0) }
		}
		IQLog.d(TAG, "Cleared unread")
	}

	private fun clearAdvancedUnread() {
		advancedUnreadRequest?.cancel()
		advancedUnreadEventsRequest?.cancel()
		advancedUnread = null
		advancedUnreadAttempt = 0
		advancedUnreadEventsAttempt = 0
		advancedUnreadRequest = null
		advancedUnreadEventsRequest = null
		for (listener in advancedUnreadListeners) {
			execute { listener.advancedUnreadChanged(null) }
		}
		IQLog.d(TAG, "Cleared advanced unread")
	}

	private fun clearUnreadWhenNoListeners() {
		if (unreadListeners.isEmpty()) {
			clearUnread()
		}
	}

	private fun clearAdvancedUnreadWhenNoListeners() {
		if (advancedUnreadListeners.isEmpty()) {
			clearAdvancedUnread()
		}
	}

	private fun advancedUnreadReceived(unread: AdvancedUnread?) {
		if (advancedUnreadRequest == null) {
			return
		}
		advancedUnreadRequest = null
		this.advancedUnread = unread
		advancedUnreadAttempt = 0
		val copy = this.advancedUnread
		for (listener in advancedUnreadListeners) {
			execute { listener.advancedUnreadChanged(copy) }
		}
	}

	private fun listenToUnread() {
		listenToEvents()

		CoroutineScope(Dispatchers.IO).launch {
			val allMessages = messageDao?.getAllMessages()

			var chatId = allMessages?.firstOrNull { it.clientId == auth?.Client?.Id }?.chatId

			if (chatId == 0L){
				chatId = allMessages?.last()?.chatId
			}
			val allMessagesByChatId = allMessages?.filter { it.chatId == chatId }
			val unreadCount = allMessagesByChatId?.count { !it.read && it.author == ActorType.USER}

			unreadReceived(unreadCount)
		}
	}

	private fun listenToAdvancedUnread() {
		listenToAdvancedUnreadEvents()

		CoroutineScope(Dispatchers.IO).launch {
			getAdvancedUnread()
		}
	}

	private fun listenToAdvancedUnreadEvents() {
		if (advancedUnreadEventsRequest != null) {
			return
		}
		if (auth == null) {
			return
		}

		advancedUnreadEventsAttempt++

		client?.let { client ->
			advancedUnreadEventsRequest = client.advancedUnreadEvents(
				channels,
				object : HttpSseListener<AdvancedUnreadResult> {
					override fun onConnected() {}
					override fun onEvent(event: AdvancedUnreadResult) {
						execute { advancedUnreadEventsReceived(event) }
					}

					override fun onException(e: Exception?) {
						e?.let { execute { advancedUnreadEventsException(e) } }
					}

					override fun onDisconnected() {
						execute { advancedUnreadEventsDisconnected(Exception("disconnected")) }
					}
				}
			)
		}
	}

	private fun advancedUnreadEventsReceived(event: AdvancedUnreadResult) {
		if (advancedUnreadEventsRequest == null) {
			return
		}

		advancedUnreadAttempt = 0
		IQLog.i(TAG, "Received advanced unread event: $event")

		val channelsList = this.advancedUnread?.channels?.toMutableList() ?: mutableListOf()
		val index = channelsList.indexOfFirst {
			it.name == event.name && it.chatType == event.chatType
		}

		if (index >= 0) {
			channelsList[index].apply {
				unreadCount = event.unreadCount
				lastMessage = event.lastMessage
			}
		} else {
			channelsList.add(
				Channel().apply {
					name = event.name
					chatType = event.chatType
					unreadCount = event.unreadCount
					lastMessage = event.lastMessage
				}
			)
		}

		this.advancedUnread = AdvancedUnread().apply { channels = channelsList }

		val copy = this.advancedUnread
		for (listener in advancedUnreadListeners) {
			execute { listener.advancedUnreadChanged(copy) }
		}
	}

	private fun advancedUnreadEventsException(e: Exception) {
		if (advancedUnreadEventsRequest == null) {
			return
		}
		advancedUnreadEventsRequest = null
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to listen to advancedUnreadEvents, exc=%s", e))
			return
		}

		val delaySec = Retry.delaySeconds(advancedUnreadEventsAttempt)
		val delayMillis = Retry.jitteredDelayMillis(advancedUnreadEventsAttempt)
		handler?.postDelayed({ listenToAdvancedUnread() }, delayMillis)
		IQLog.e(
			TAG, String.format(
				"Failed to listen to advancedUnreadEvents, will retry in %.1f seconds, exc=%s",
				delayMillis / 1000.0, e
			)
		)
	}

	private fun advancedUnreadEventsDisconnected(e: Exception) {
		if (advancedUnreadEventsRequest == null) {
			return
		}
		advancedUnreadEventsRequest = null
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to listen to advancedUnreadEvents, exc=%s", e))
			return
		}
		handler?.postDelayed({ listenToAdvancedUnread() }, 1000)
		IQLog.e(TAG, String.format("Failed to listen to advancedUnreadEvents, will retry in 1 seconds, exc=%s", e))
	}

	private fun unreadException(e: Exception) {
		if (unreadRequest == null) {
			return
		}
		unreadRequest = null
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to listen to unread notifications, exc=%s", e))
			return
		}
		val delaySec = Retry.delaySeconds(unreadAttempt)
		handler?.postDelayed({ listenToUnread() }, (delaySec * 1000).toLong())
		IQLog.e(
			TAG, String.format(
				"Failed to listen to unread notifications, will retry in %ds, exc=%s",
				delaySec, e
			)
		)
	}

	private fun unreadDisconnected(e: Exception) {
		if (unreadRequest == null) {
			return
		}
		unreadRequest = null
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to listen to unread notifications, exc=%s", e))
			return
		}

		handler?.postDelayed({ listenToUnread() }, 1000)
		IQLog.e(
			TAG,
			String.format("Failed to listen to unread notifications, will retry in 1s, exc=%s", e)
		)
	}

	private fun unreadReceived(unread: Int?) {
		this.unread = unread ?: 0
		unreadAttempt = 0
		IQLog.i(TAG, String.format("Received an unread notification, unread=%d", this.unread))
		val copy = this.unread
		for (listener in unreadListeners) {
			execute { listener.unreadChanged(copy) }
		}
	}

	private fun getAdvancedUnread() {
		if (advancedUnreadRequest != null) {
			return
		}
		if (auth == null) {
			return
		}

		val query = ChannelsQuery().apply {
			ChannelNames = channels
		}

		client?.let { client ->
			advancedUnreadRequest = client.getAdvancedUnread(
				query,
				object : HttpCallback<AdvancedUnread> {
					override fun onResult(result: AdvancedUnread?) {
						advancedUnreadReceived(result)
					}

					override fun onException(exception: Exception) {
						execute { advancedUnreadException(exception) }
					}
				}
			)
			IQLog.i(TAG, "Loading advanced unread")
		}
	}

	// Messages
	fun loadMessages(listener: MessagesListener): Cancellable {
		Preconditions.checkNotNull(listener, "null listener")
		messageListeners.add(listener)
		IQLog.d(TAG, String.format("Added a messages listener %s", listener))

		if(!fileСhooser) {
			getChatSettings()
		}
		fileСhooser = false

		messages?.let { currentMessages ->
			listenToEvents()
			val copy: List<ChatMessage> = ArrayList(currentMessages)
			execute { listener.messagesLoaded(copy) }
		}

		return object : Cancellable {
			override fun cancel() {
				messageListeners.remove(listener)
				IQLog.d(TAG, String.format("Removed a messages listener %s", listener))
			}
		}
	}

	private fun cancelLoadMessagesWhenNoListeners() {
		if (messageListeners.isNotEmpty()) {
			return
		}
		messageRequest?.cancel()
		clearEvents()
	}

	private fun clearMessages() {
		messageRequest?.cancel()
		for (listener in messageListeners.toList()) {
			listener.messagesCleared()
		}
		messages = null
		messageRequest = null
		IQLog.d(TAG, "Cleared messages")
	}

	private fun loadMessages(autoGreeting: ChatMessage?) {
		if (messageRequest != null) {
			return
		}
		if (auth == null) {
			return
		}
		val query = MaxIdQuery().apply {
			ChatType = chatType.name.lowercase()
		}

		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				messageRequest = client.chatsChannelMessages(
					channel,
					query,
					object : HttpCallback<List<ChatMessage>> {
						override fun onResult(result: List<ChatMessage>?) {
							if (result == null) {
								return
							}

							if (result.isNotEmpty()) {
								for (message in result) {
									messageDao?.insertMessage(message.toDatabaseMessage())
								}
							}

							messageDao?.deleteMessageByLocalId(0)
							messageDao?.deleteMessageByChatId(0)
							val copy: MutableList<ChatMessage> = ArrayList(result)

							if(!isInfoChat) {
								autoGreeting?.let {
									copy.add(autoGreeting)
								}
							}
							execute { messagesLoaded(copy) }
						}

						override fun onException(exception: Exception) {
							execute { messagesException(exception) }
						}
					}
				)
				IQLog.i(TAG, "Loading messages")
			}
		}
	}

	private fun showAutoGreeting(settings: ChatSettings?) {
		IQLog.d("chatSettings", settings.toString())
		systemChat = settings?.Enabled == true

		var message: ChatMessage? = null


		if(!isInfoChat) {
			if (settings?.GreetFrom == "bot") {
				openSystemChat()
			} else {
				if (settings?.TotalOpenedTickets == 0) {
					val now = Date()
					var avatarUrl: String? = null

					if (settings.AvatarId.isNotEmpty()) {
						avatarUrl = String.format(
							"%s/public/api/v1/files/image/%s?size=%s",
							getBaseUrl(),
							settings.AvatarId,
							FileImageSize.AVATAR
						)
					}

					message = when {
						systemChat && settings.TotalOpenedTickets == 0 -> ChatMessage().apply {
							Id = now.time
							Author = ActorType.USER
							CreatedAt = now.time
							Date = now
							Text = settings.Message
							Payload = ChatPayloadType.TEXT
							Read = true
							Received = true
							UserId = now.time
							AutoGreeting = true
							User = User().apply {
								val pseudonym: String? = settings.Pseudonym
								DisplayName = pseudonym ?: settings.OperatorName ?: "Оператор"
								AvatarUrl = avatarUrl
							}
						}

						else -> null
					}
	//				lifeTime = settings.lifetime
				}
			}
		}
		loadMessages(message)
	}

	private fun getChatSettings() {
		chatTitleFlow.value = ""
		chatSubtitleFlow.value = null

		val clientId = auth?.Client?.Id ?: return

		val query = ChatSettingsQuery().apply {
			ClientId = clientId
			ChatType = chatType.name.lowercase()
		}

		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				chatSettingsRequest = client.getChatSettings(
					channel,
					query,
					object : HttpCallback<ChatSettings> {
						override fun onResult(result: ChatSettings?) {
							chatTitleFlow.value = result?.ChatTitle
							chatSubtitleFlow.value =
								result?.ChatSubtitle ?: IQChannelsLanguage.iqChannelsLanguage.statusLabel
							showAutoGreeting(result)
						}

						override fun onException(exception: Exception) {
							IQLog.e(TAG, "Failed to get chat settings, exc=${exception.message}")
						}
					}
				)
				IQLog.i(TAG, "get chat settings")
			}
		}
	}

	fun getBlocker(onComplete: () -> Unit) {
		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				infoChatSettingsRequest = client.getBlocker(
					channel,
					object : HttpCallback<InfoChatSettingsResponse> {
						override fun onResult(result: InfoChatSettingsResponse?) {

							infoChatSettings = InfoChatSettings(
								BlockerText = result?.Text,
								BlockerIcon = fileUrl(result?.BlockerFileId ?: ""),
								IsVisibleBlocker = ((messages?.isEmpty() ?: false) && (chatType == ChatType.INFO || isInfoChat))
							)

							onComplete()
						}

						override fun onException(exception: Exception) {
							IQLog.e(TAG, "Failed to get blocker settings, exc=${exception.message}")
							onComplete()
						}
					}
				)
				IQLog.i(TAG, "get blocker settings")
			}
		}
	}

	fun getSignupGreetingSettings() {
		if(isAnonim) {
			getBlocker {}
		}

		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				client.getSignupGreetingSettings(
					channel,
					object : HttpCallback<GreetingSettings> {
						override fun onResult(result: GreetingSettings?) {
							signupGreetingSettings = result

							if(signupGreetingSettings?.ChannelType == "info") {
								chatType = ChatType.INFO
								isInfoChat = true
							}
						}

						override fun onException(exception: Exception) {
							IQLog.e(TAG, "Failed to get signup greeting settings, exc=${exception.message}")
						}
					}
				)
				IQLog.i(TAG, "get signup greeting settings")
			}
		}
	}

	private fun openSystemChat() {
		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				 client.openSystemChat(channel)
			}
		}
	}

	private fun messagesException(exception: Exception) {
		if (messageRequest == null) {
			return
		}
		messageRequest = null
		IQLog.e(TAG, String.format("Failed to load messages, exc=%s", exception))
		for (listener in messageListeners) {
			execute { listener.messagesException(exception) }
		}
		messageListeners.clear()
	}

	private fun advancedUnreadException(exception: Exception) {
		if (advancedUnreadRequest == null) {
			return
		}
		advancedUnreadRequest = null
		IQLog.e(TAG, String.format("Failed to get advanced unread, exc=%s", exception))
		for (listener in advancedUnreadListeners) {
			execute { listener.advancedUnreadException(exception) }
		}
	}

	private fun messagesLoaded(messages: List<ChatMessage>) {
		if (messageRequest == null) {
			return
		}
		messageRequest = null
		setMessages(messages)
		IQLog.i(TAG, String.format("Loaded messages, size=%d", messages.size))
		this.messages?.let {
			val copy: List<ChatMessage> = ArrayList(it)
			for (listener in messageListeners) {
				execute { listener.messagesLoaded(copy) }
			}
			listenToEvents()
		}
	}

	// More messages
	private fun clearMoreMessages() {
		moreMessageRequest?.cancel()
		val exc = CancellationException()
		for (callback in moreMessageCallbacks) {
			execute { callback.onException(exc) }
		}
		moreMessageCallbacks.clear()
	}

	fun loadMoreMessages(callback: Callback<List<ChatMessage>?>): Cancellable {
		moreMessageCallbacks.add(callback)
		loadMoreMessages()
		return object : Cancellable {
			override fun cancel() {
				moreMessageCallbacks.remove(callback)
				cancelLoadMoreMessagesWhenNoCallbacks()
			}
		}
	}

	private fun cancelLoadMoreMessagesWhenNoCallbacks() {
		if (moreMessageCallbacks.isEmpty()) {
			clearMoreMessages()
		}
	}

	private fun loadMoreMessages() {
		if (auth == null || messages == null) {
			for (callback in moreMessageCallbacks) {
				execute { callback.onResult(null) }
			}
			moreMessageCallbacks.clear()
			return
		}
		if (moreMessageRequest != null) {
			return
		}
		val query = MaxIdQuery()

		messages?.let { messages ->
			for (message in messages) {
				if (message.Id > 0) {
					query.MaxId = message.Id
					break
				}
			}

			client?.let { client ->
				config?.chatToOpen?.let { channel ->
					moreMessageRequest = client.chatsChannelMessages(
						channel,
						query,
						object : HttpCallback<List<ChatMessage>> {
							override fun onResult(result: List<ChatMessage>?) {
								result?.let {
									execute { moreMessagesLoaded(result) }
								}
							}

							override fun onException(exception: Exception) {
								execute { moreMessagesException(exception) }
							}
						})
					IQLog.i(TAG, String.format("Loading more messages, maxId=%s", query.MaxId))
				}
			}
		}
	}

	private fun moreMessagesException(exception: Exception) {
		if (moreMessageRequest == null) {
			return
		}
		moreMessageRequest = null
		IQLog.e(TAG, String.format("Failed to load more messages, exc=%s", exception))
		for (callback in moreMessageCallbacks) {
			execute { callback.onException(exception) }
		}
		moreMessageCallbacks.clear()
	}

	private fun moreMessagesLoaded(moreMessages: List<ChatMessage>) {
		if (moreMessageRequest == null) {
			return
		}
		moreMessageRequest = null
		val newMessages = prependMessages(moreMessages)

		IQLog.i(
			TAG, String.format(
				"Loaded more messages, count=%d, total=%d",
				moreMessages.size, messages?.size
			)
		)

		// Notify the callbacks.
		for (callback in moreMessageCallbacks) {
			execute { callback.onResult(newMessages) }
		}
		moreMessageCallbacks.clear()
	}

	// Events
	private fun clearEvents() {
		eventsRequest?.cancel()
		eventsAttempt = 0
		eventsRequest = null
		IQLog.d(TAG, "Cleared events")
	}

	internal var eventsReconnectPending = false

	private fun listenToEvents() {
		if (eventsRequest != null) {
			return
		}
		if (auth == null) {
			return
		}

		val query = ChatEventQuery().apply {
			ChatType = chatType.name.lowercase()
		}

		messages?.let { messages ->
			for (message in messages) {
				val messageEventId = message.EventId ?: continue

				val lastEventId = query.LastEventId
				if (lastEventId == null) {
					query.LastEventId = message.EventId
					continue
				}

				if (lastEventId < messageEventId) {
					query.LastEventId = message.EventId
				}
			}
		}

		eventsAttempt++

		client?.let { client ->
			config?.chatToOpen?.let { channel ->
				eventsRequest = client.chatsChannelEvents(
					channel,
					query,
					object : HttpSseListener<List<ChatEvent>> {
						override fun onConnected() {
							execute {
								if (eventsReconnectPending) {
									eventsReconnectPending = false
									IQLog.i(TAG, "Events stream reconnected, reloading messages")
									loadMessages(null)
								}
							}
						}
						override fun onEvent(event: List<ChatEvent>) {
							execute { eventsReceived(event) }
						}

						override fun onException(e: Exception?) {
							e?.let { execute { eventsException(e) } }
						}

						override fun onDisconnected() {
							execute { eventsDisconnected(Exception("disconnected")) }
						}
					}
				)
			}
		}
	}

	private fun eventsException(e: Exception) {
		if (eventsRequest == null) {
			return
		}
		eventsRequest = null
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to listen to events, exc=%s", e))
			return
		}

		eventsReconnectPending = true
		val delayMillis = Retry.jitteredDelayMillis(eventsAttempt)
		handler?.postDelayed({ listenToEvents() }, delayMillis)
		IQLog.e(
			TAG, String.format(
				"Failed to listen to events, will retry in %.1f seconds, exc=%s",
				delayMillis / 1000.0, e
			)
		)
	}

	private fun eventsDisconnected(e: Exception) {
		if (eventsRequest == null) {
			return
		}
		eventsRequest = null
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to listen to events, exc=%s", e))
			return
		}

		eventsReconnectPending = true
		handler?.postDelayed({ listenToEvents() }, 1000)
		IQLog.e(TAG, String.format("Failed to listen to events, will retry in 1 seconds, exc=%s", e))
	}

	private fun eventsReceived(events: List<ChatEvent>) {
		if (eventsRequest == null) {
			return
		}

		eventsAttempt = 0
		IQLog.i(TAG, String.format("Received chat events, count=%d", events.size))
		applyEvents(events)
	}

	// Received message ids
	private fun clearReceived() {
		receivedRequest?.cancel()
		receiveAttempt = 0
		receivedQueue.clear()
		receivedRequest = null
		IQLog.d(TAG, "Cleared received queue")
	}

	private fun enqueueReceived(message: ChatMessage) {
		if (message.My) {
			return
		}
		if (message.Received) {
			return
		}
		receivedQueue.add(message.Id)
		sendReceived()
	}

	private fun sendReceived() {
		if (auth == null) {
			return
		}
		if (receivedQueue.isEmpty()) {
			return
		}
		if (receivedRequest != null) {
			return
		}
		val messageIds: List<Long> = ArrayList(receivedQueue)
		receivedQueue.clear()
		receiveAttempt++
		receivedRequest = client?.chatsMessagesReceived(messageIds, object : HttpCallback<Void> {
			override fun onResult(result: Void?) {
				execute { sentReceivedMessageIds(messageIds) }
			}

			override fun onException(exception: Exception) {
				execute { sendReceivedMessageIdsException(exception, messageIds) }
			}
		})

		IQLog.i(TAG, String.format("Sending received message ids, count=%d", messageIds.size))
	}

	private fun sendReceivedMessageIdsException(exception: Exception, messageIds: List<Long>) {
		if (receivedRequest == null) {
			return
		}

		receivedRequest = null
		if (auth == null) {
			IQLog.i(TAG, "Failed to send received message ids")
			return
		}
		receivedQueue.addAll(messageIds)

		val delaySec = Retry.delaySeconds(receiveAttempt)
		handler?.postDelayed({ sendReceived() }, (delaySec * 1000).toLong())
		IQLog.e(
			TAG, String.format(
				"Failed to send received message ids, will retry in %d seconds, exc=%s",
				delaySec, exception
			)
		)
	}

	private fun sentReceivedMessageIds(messageIds: List<Long>) {
		if (receivedRequest == null) {
			return
		}

		receivedRequest = null
		receiveAttempt = 0
		IQLog.i(TAG, String.format("Sent received message ids, count=%d", messageIds.size))
		sendReceived()
	}

	// Send read message ids
	fun markAsRead(message: ChatMessage) {
		if (message.My) {
			return
		}
		if (message.Read) {
			return
		}
		message.Read = true
		CoroutineScope(Dispatchers.IO).launch {
			val dbMessage = message.toDatabaseMessage().copy(read = true)
			messageDao?.insertMessage(dbMessage)
			listenToUnread()
		}
		readQueue.add(message.Id)
		scheduleRead()
	}

	private fun scheduleRead() {
		if (readFlushRunnable != null) {
			return
		}
		val runnable = Runnable {
			readFlushRunnable = null
			sendRead()
		}
		readFlushRunnable = runnable
		val handler = this.handler
		if (handler != null) {
			handler.postDelayed(runnable, READ_FLUSH_DELAY_MILLIS)
		} else {
			runnable.run()
		}
	}

	private fun clearRead() {
		readFlushRunnable?.let { handler?.removeCallbacks(it) }
		readFlushRunnable = null
		readRequest?.cancel()
		readAttempt = 0
		readRequest = null
		readQueue.clear()
		IQLog.d(TAG, "Cleared read queue")
	}

	private fun sendRead() {
		if (auth == null) {
			return
		}
		if (readQueue.isEmpty()) {
			return
		}
		if (readRequest != null) {
			return
		}
		val messageIds: List<Long> = ArrayList(readQueue)
		readQueue.clear()
		readAttempt++

		readRequest = client?.chatsMessagesRead(messageIds, object : HttpCallback<Void> {
			override fun onResult(result: Void?) {
				execute { sentReadMessageIds(messageIds) }
			}

			override fun onException(exception: Exception) {
				execute { sendReadMessageIdsException(exception, messageIds) }
			}
		})

		IQLog.i(TAG, String.format("Sending read message ids, count=%d", messageIds.size))
	}

	private fun sendReadMessageIdsException(exception: Exception, messageIds: List<Long>) {
		if (readRequest == null) {
			return
		}
		readRequest = null

		if (auth == null) {
			IQLog.i(TAG, "Failed to send read message ids")
			return
		}
		readQueue.addAll(messageIds)
		val delaySec = Retry.delaySeconds(readAttempt)

		handler?.postDelayed({ sendRead() }, (delaySec * 1000).toLong())
		IQLog.e(
			TAG, String.format(
				"Failed to send read message ids, will retry in %d seconds, exc=%s",
				delaySec, exception
			)
		)
	}

	private fun sentReadMessageIds(messageIds: List<Long>) {
		if (readRequest == null) {
			return
		}
		readRequest = null
		readAttempt = 0
		IQLog.i(TAG, String.format("Sent read message ids, count=%d", messageIds.size))
		sendRead()
	}

	// Send
	internal fun send(text: String?, replyToMessageId: Long?): ChatMessage? {
		if (text == null) {
			return null
		}
		if (text.isEmpty()) {
			return null
		}
		if (auth == null) {
			return null
		}

		auth?.Client?.let { client ->
			val localId = nextLocalId()
			var chatId = messages?.firstOrNull { it.ClientId == auth?.Client?.Id }?.ChatId

			if (chatId == 0L){
				chatId = messages?.last()?.ChatId
			}

			val message = ChatMessage(client, localId, chatId ?: 0, text)
			message.Sending = true
			messages?.add(message)

			insertMessageToDatabase(message)

			for (listener in messageListeners) {
				execute { listener.messageSent(message) }
			}

			val form = ChatMessageForm.text(localId, text, replyToMessageId)
			sendQueue.add(form)
			form.ChatType = chatType.name.lowercase()
			IQLog.i(TAG, String.format("Enqueued an outgoing message, localId=%d", localId))
			send()

			return message
		}

		return null
	}

	fun handleVersion() {
		if (auth == null) {
			return
		}

		val localId = nextLocalId()
		val user = User()
		user.DisplayName = "Система"
		user.Online = true
		user.Id = 1
		val message = ChatMessage(user, localId)
		message.Text = SDK_VERSION
		messages?.add(message)
		for (listener in messageListeners) {
			execute {
				val l: MutableList<ChatMessage> = ArrayList()
				l.add(message)
				listener.messagesLoaded(l)
			}
		}
	}

	internal fun sendPostbackReply(chatMessageId: Long?, title: String?, botpressPayload: String?) {
		if (botpressPayload == null || title == null) {
			return
		}
		if (auth == null) {
			return
		}

		val oldMessage = messages?.firstOrNull { it.Id == chatMessageId }

		if(oldMessage != null) {
			oldMessage.SingleChoices = null

			for (listener in messageListeners) {
				execute { listener.messageUpdated(oldMessage) }
			}
		}

		auth?.Client?.let { client ->
			val localId = nextLocalId()
			var chatId = messages?.firstOrNull { it.ClientId == auth?.Client?.Id }?.ChatId

			if (chatId == 0L){
				chatId = messages?.last()?.ChatId
			}
			val message = ChatMessage(client, localId, chatId ?: 0)
			message.Sending = true
			messages?.add(message)

			for (listener in messageListeners) {
				execute { listener.messageSent(message) }
			}

			val form = ChatMessageForm.payloadReply(localId, title, botpressPayload)
			sendQueue.add(form)
			form.ChatType = chatType.name.lowercase()
			IQLog.i(TAG, String.format("Enqueued an outgoing message, localId=%d", localId))
			send()
		}
	}

	internal fun sendFile(file: File?, text: String, replyToMessageId: Long?): ChatMessage? {
		if (file == null) {
			IQLog.d("prefilledmsg", "sendFile: file == null")
			return null
		}
		if (!file.exists()) {
			IQLog.d("prefilledmsg", "sendFile: file doesn't exist")
			return null
		}
		if (auth == null) {
			IQLog.d("prefilledmsg", "sendFile: auth == null")
			return null
		}

		auth?.Client?.let { client ->
			val localId = nextLocalId()

			var chatId = messages?.firstOrNull { it.ClientId == auth?.Client?.Id }?.ChatId

			if (chatId == 0L){
				chatId = messages?.last()?.ChatId
			}

			val message = ChatMessage(client, localId, chatId ?: 0L, text, file, replyToMessageId)
			message.Sending = true
			messages?.add(message)
			insertMessageToDatabase(message)
			for (listener in messageListeners) {
				execute { listener.messageSent(message) }
			}
			IQLog.d("prefilledmsg", "start sendFile $message")
			sendFile(message, 0, false)

			return message
		}

		return null
	}

	internal fun sendFile(message: ChatMessage, sendAttempt: Int, changeErrorStatus: Boolean) {
		if (auth == null) {
			return
		}
		if (message.Cancelled) {
			return
		}
		if (message.UploadRequest != null) {
			return
		}
		val file = message.Upload
		if (file == null) {
			message.UploadExc = Exception("File is not found")
			return
		}
		if (!file.exists()) {
			message.UploadExc = Exception("File does not exist")
			return
		}
		var mimetype = ""
		val ext = MimeTypeMap.getFileExtensionFromUrl(file.absolutePath)
		if (ext != null) {
			mimetype = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: ""
		}


		if(changeErrorStatus) {
			val existing = getMessageByLocalId(message.LocalId)
			if (existing != null) {
				existing.Error = false

				insertMessageToDatabase(existing)
				for (listener in messageListeners) {
					execute { listener.messageUpdated(existing) }
				}
			}
		}

		val nextAttempt = sendAttempt + 1



		sendingFile = true
		message.Sending = true
		message.UploadExc = null
		message.UploadRequest =
			client?.filesUpload(file, mimetype, object : HttpCallback<UploadedFile> {
				override fun onResult(result: UploadedFile?) {
					execute(Runnable {
						if (message.UploadRequest == null) {
							return@Runnable
						}
						sendingFile = false
						message.Upload = null
						message.UploadExc = null
						message.UploadRequest = null
						message.UploadProgress = 100
						message.File = result
						IQLog.i(
							TAG,
							String.format("sendFile: Uploaded a file, fileId=%s", result?.Id)
						)

						val localId = if (localId > 0) localId else message.LocalId
						val form = ChatMessageForm.file(localId, message.Text, result?.Id, message.ReplyToMessageId)
						form.ChatType = chatType.name.lowercase()
						sendQueue.add(form)
						IQLog.i(
							TAG,
							String.format("Enqueued an outgoing message, localId=%d", localId)
						)
						send()
						for (listener in messageListeners) {
							execute { listener.messageUploaded(message) }
						}
					})
				}

				override fun onException(exception: Exception) {
					val shouldIgnore = exception is okhttp3.internal.http2.StreamResetException &&
							exception.message?.contains("CANCEL") == true
					if (shouldIgnore) {
						return
					}
					execute { sendFileException(exception, message, nextAttempt) }
				}
			}, object : HttpProgressCallback {
				override fun onProgress(progress: Int) {
					execute {
						if (message.UploadProgress == progress) {
							return@execute
						}
						message.UploadProgress = progress
						for (listener in messageListeners) {
							execute { listener.messageUploadProgress(message) }
						}
					}
				}
			})

		IQLog.i(
			TAG, String.format(
				"Uploading a file, messageLocalId=%d, filename=%s",
				localId, file.name
			)
		)

		for (listener in messageListeners) {
			execute { listener.messageUpdated(message) }
		}
	}

	internal fun cancelUpload(message: ChatMessage) {
		if (auth == null) {
			return
		}
		CoroutineScope(Dispatchers.IO).launch {
			messageDao?.deleteMessageByLocalId(message.LocalId)
		}
		messageDelete(message)
		message.UploadRequest?.cancel()
		message.UploadRequest = null
		message.Sending = false
		message.Cancelled = true
		sendingFile = false

		for (listener in messageListeners) {
			execute { listener.messageCancelled(message) }
		}
	}

	private fun clearSend() {
		sendRequest?.cancel()
		sendQueue.clear()
		sendRequest = null
		IQLog.d(TAG, "Cleared send queue")
	}

	private fun nextLocalId(): Long {
		var localId = Date().time
		if (localId <= this.localId) {
			localId = this.localId + 1
		}
		this.localId = localId
		return localId
	}

	private fun send() {
		if (auth == null) {
			return
		}
		if (sendQueue.isEmpty()) {
			return
		}
		if (sendRequest != null) {
			return
		}

		val form = sendQueue.removeAt(0)

		config?.chatToOpen?.let { channel ->
			sendRequest =
				client?.chatsChannelSend(channel, form, object : HttpCallback<Void> {
					override fun onResult(result: Void?) {
						execute { sent(form) }
					}

					override fun onException(exception: Exception) {
						sendRequest = null
						execute { sendException(exception, form, 1) }
					}
				})
			IQLog.i(TAG, String.format("Sending a message, localId=%d", form.LocalId))
		}
	}

	fun resend(form: ChatMessageForm, sendAttempt: Int, changeErrorStatus: Boolean) {
		if (auth == null) {
			return
		}
		if(changeErrorStatus) {
			val existing = getMessageByLocalId(form.LocalId)
			if (existing != null) {
				existing.Error = false
				existing.Sending = true

				insertMessageToDatabase(existing)
				for (listener in messageListeners) {
					execute { listener.messageUpdated(existing) }
				}
			}
		}

		val nextAttempt = sendAttempt + 1

		config?.chatToOpen?.let { channel ->
			client?.chatsChannelSend(channel, form, object : HttpCallback<Void> {
				override fun onResult(result: Void?) {
					execute {
						sent(form)
						updateAdvancedUnreadWithSentMessage(form)
					}
				}

				override fun onException(exception: Exception) {
					execute { sendException(exception, form, nextAttempt) }
				}
			})

			IQLog.i(TAG, String.format("Resending a message, localId=%d", form.LocalId))
		}
	}

	fun messageDelete(messagesToDelete: ChatMessage) {
		messages?.remove(messagesToDelete)

		CoroutineScope(Dispatchers.IO).launch {
			messageDao?.deleteMessageByLocalId(messagesToDelete.LocalId)
		}

		for (listener in messageListeners) {
			execute { listener.messageDeleted(messagesToDelete) }
		}
	}

	private fun isSendRejectedByServer(exception: Exception): Boolean {
		if (exception is HttpException) {
			return exception.code == 422
		}
		return false
	}

	private fun showSendRejectedError(exception: Exception) {
		val text = try {
			val body = exception.message?.substringAfter('\n')
			Gson().fromJson(body, ResponseError::class.java)?.Text
		} catch (e: Exception) {
			null
		}
		if (text != null && appContext != null) {
			execute {
				Toast.makeText(appContext, text, Toast.LENGTH_LONG).show()
			}
		}
		IQLog.e(TAG, String.format("Message send rejected by the server, exc=%s", exception))
	}

	private fun sendException(exception: Exception, form: ChatMessageForm, sendAttempt: Int) {
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to send a message, exc=%s", exception))
			return
		}

		if (isSendRejectedByServer(exception)) {
			showSendRejectedError(exception)
			val existing = getMessageByLocalId(form.LocalId)
			if (existing != null) {
				existing.Error = true
				existing.Sending = false
				insertMessageToDatabase(existing)
				for (listener in messageListeners) {
					execute { listener.messageUpdated(existing) }
				}
			}
			return
		}

		// Resend after 3 seconds if there are less than 3 attempts
		if(sendAttempt <= 3) {
			handler?.postDelayed({ resend(form, sendAttempt, false) }, 3000)
		}
		//Set message to error and do not resend
		else{
			val existing = getMessageByLocalId(form.LocalId)
			if (existing != null) {
				existing.Error = true
				existing.Sending = false

				insertMessageToDatabase(existing)
				for (listener in messageListeners) {
					execute { listener.messageUpdated(existing) }
				}
				return
			}
		}

		IQLog.e(
			TAG, String.format(
				"Failed to send a message, will retry in %d seconds, exc=%s",
				3, exception
			)
		)
	}









	private fun sendFileException(exception: Exception, message: ChatMessage, sendAttempt: Int) {
		if (auth == null) {
			IQLog.i(TAG, String.format("Failed to send a file message, exc=%s", exception))
			return
		}

		if (isSendRejectedByServer(exception)) {
			showSendRejectedError(exception)
			message.Error = true
			message.Sending = false
			message.UploadProgress = 0
			insertMessageToDatabase(message)
			for (listener in messageListeners) {
				execute { listener.messageUpdated(message) }
			}
			return
		}

		sendingFile = false
		message.UploadProgress = 0
		message.UploadRequest = null

		if (message.Cancelled) {
			IQLog.i(TAG, "File message upload was cancelled")
			return
		}

		// Resend after 3 seconds if there are less than 3 attempts
		if(sendAttempt <= 3) {
			handler?.postDelayed({ sendFile(message, sendAttempt, false) }, 3000)
		}
		//Set message to error and do not resend
		else{
			val existing = getMessageByLocalId(message.LocalId)
			if (existing != null) {
				existing.Error = true
				existing.Sending = false

				insertMessageToDatabase(existing)
				for (listener in messageListeners) {
					execute { listener.messageUpdated(existing) }
				}
				return
			}
		}

		IQLog.e(
			TAG, String.format(
				"Failed to send a file message, will retry in %d seconds, exc=%s",
				3, exception
			)
		)
	}








	private fun sent(form: ChatMessageForm) {
		if (sendRequest == null) {
			return
		}
		sendRequest = null
		IQLog.i(TAG, String.format("Sent a message, localId=%d", form.LocalId))
		updateAdvancedUnreadWithSentMessage(form)
		send()
	}

	private fun updateAdvancedUnreadWithSentMessage(form: ChatMessageForm) {
		if (advancedUnread == null || advancedUnreadListeners.isEmpty()) {
			return
		}
		val channelName = config?.chatToOpen ?: return
		val channel = advancedUnread?.channels
			?.find { it.name == channelName && it.chatType == form.ChatType }
		if (channel == null) {
			IQLog.d(
				TAG,
				String.format(
					"advancedUnread: channel not found for local update, name=%s, chatType=%s",
					channelName, form.ChatType
				)
			)
			return
		}

		channel.unreadCount = 0
		channel.lastMessage = LastMessage().apply {
			text = form.Text
			fileId = form.FileId
			date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSSSS Z", Locale.US).format(Date())
		}

		val copy = advancedUnread
		for (listener in advancedUnreadListeners) {
			execute { listener.advancedUnreadChanged(copy) }
		}
		IQLog.i(
			TAG,
			String.format(
				"advancedUnread updated locally, channel=%s, localId=%d",
				channelName, form.LocalId
			)
		)
	}

	// File url
	fun filesUrl(fileId: String, callback: HttpCallback<String?>) {
		if (auth == null) {
			return
		}
		if (client == null) {
			return
		}

		client?.filesUrl(fileId, callback)
	}

	// Ratings
	internal fun ratingRenderQuestion() {
		for (listener in messageListeners) {
			listener.ratingRenderQuestion()
		}
	}

	internal fun ratingsRate(ratingId: Long, value: Int) {
		if (auth == null) {
			return
		}

		client?.ratingsRate(ratingId, value, object : HttpCallback<Void> {
			override fun onResult(result: Void?) {}
			override fun onException(exception: Exception) {}
		})

		IQLog.i(TAG, String.format("Sent rating, ratingId=%d, value=%d", ratingId, value))
	}

	internal fun ratingsIgnorePoll(
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>
	) {
		if (auth == null) {
			return
		}

		client?.finishPoll(ratingId, pollId, false, callback)
	}

	internal fun ratingsSendPoll(
		answers: List<RatingPollClientAnswerInput>,
		ratingId: Long,
		pollId: Long,
		callback: HttpCallback<Void>,
	) {
		if (auth == null) {
			return
		}

		client?.sendPoll(answers, object : HttpCallback<Void> {
			override fun onResult(result: Void?) {
				client?.finishPoll(ratingId, pollId, true, callback)
			}

			override fun onException(exception: Exception) {
				callback.onException(exception)
			}
		})

		IQLog.i(
			TAG,
			String.format("Sent rating poll answers, ratingId=%d, pollId=%d", ratingId, pollId)
		)
	}

	internal fun changeSegment(
		messageId: Long,
		callback: HttpCallback<Void>,
	) {
		if (auth == null) {
			return
		}

		client?.changeSegment(messageId, object : HttpCallback<Void> {
			override fun onResult(result: Void?) {
				client?.changeSegment(messageId, callback)
			}

			override fun onException(exception: Exception) {
				callback.onException(exception)
			}
		})

		IQLog.i(
			TAG,
			String.format("Sent change segment, messageId=$messageId")
		)
	}

	// Products
	internal fun acceptOrDeclineProduct(
		messageId: Long,
		productId: Long,
		isAccept: Boolean,
		callback: HttpCallback<Void>
	) {
		if (auth == null) {
			return
		}

		val form = ProductForm(messageId, productId)
		if (isAccept) {
			client?.acceptProduct(form, callback)
		} else {
			client?.declineProduct(form, callback)
		}

		IQLog.i(
			TAG, String.format(
				"Sent product offer response, messageId=%d, productId=%d, isAccept=%b",
				messageId, productId, isAccept
			)
		)
	}

	// Typing
	internal fun sendTyping() {
		if (auth == null) {
			return
		}
		if (sendTypingRequest != null) {
			return
		}

		val body = ClientTypingForm().apply {
			ChatType = chatType.name.lowercase()
		}

		config?.chatToOpen?.let { channel ->
			sendTypingRequest =
				client?.chatsChannelTyping(channel, body, object : HttpCallback<Void> {
					override fun onResult(result: Void?) {
						IQLog.d("sendTypingRequest", "successfully sent self 'Typing...'")
					}

					override fun onException(exception: Exception) {
						IQLog.e("sendTypingRequest", exception.localizedMessage ?: exception.toString())
					}
				})

			handler?.postDelayed({ sendTypingRequest = null }, 5000)
			IQLog.i(TAG, String.format("Sending a typing message"))
		}
	}

	// Data
	private fun setMessages(messages: List<ChatMessage>) {
		this.messages = ArrayList(messages)
		for (message in messages) {
			enqueueReceived(message)
		}
	}

	private fun prependMessages(messages: List<ChatMessage>): List<ChatMessage> {
		val newMessages: MutableList<ChatMessage> = ArrayList(messages.size)
		for (message in messages) {
			if (getMessageById(message.Id) == null) {
				newMessages.add(message)
			}
		}

		this.messages?.addAll(0, newMessages)
		for (message in newMessages) {
			enqueueReceived(message)
		}

		return newMessages
	}

	private fun getMessageById(messageId: Long): ChatMessage? {
		messages?.let { messages ->
			for (message in messages) {
				if (message.Id == messageId) {
					return message
				}
			}
		}

		return null
	}

	private fun getMessageByLocalId(localId: Long): ChatMessage? {
		messages?.let { messages ->
			for (message in messages) {
				if (message.LocalId == localId) {
					return message
				}
			}
		}

		return null
	}

	private fun applyEvents(events: List<ChatEvent>) {
		for (event in events) {
			applyEvent(event)
		}
	}

	private fun applyEvent(event: ChatEvent) {
		if (event.Type == null) {
			IQLog.i(TAG, String.format("applyEvent: skipping %s", event))
			return
		}

		when (event.Type) {
			ChatEventType.MESSAGE_CREATED -> messageCreated(event)
			ChatEventType.MESSAGE_DELETED -> messageDeleted(event)
			ChatEventType.MESSAGE_RECEIVED -> messageReceived(event)
			ChatEventType.MESSAGE_READ -> messageRead(event)
			ChatEventType.RATING_IGNORED -> ratingIgnored(event)
			ChatEventType.TYPING -> messageTyping(event)
			ChatEventType.CHAT_CLOSED -> {
				systemChat = false
				chatClosed(event)
			}
			ChatEventType.CLOSE_SYSTEM_CHAT -> systemChat = false
			ChatEventType.PERSONAL_MANAGER_CHANGED -> personalManagerChanged(event)
			ChatEventType.FILE_UPDATED -> fileUpdated(event)
			ChatEventType.CHAT_SUBTITLE_CHANGED -> chatSubtitleChanged(event)
			else -> IQLog.i(TAG, String.format("applyEvent: %s", event.Type))
		}
	}

	private fun messageCreated(event: ChatEvent) {
		val message = event.Message ?: return
		if (message.My) {
			val existing = getMessageByLocalId(message.LocalId)
			if (existing != null) {
				existing.Id = message.Id
				existing.EventId = message.EventId
				existing.LocalId = message.LocalId
				existing.Payload = message.Payload
				existing.Text = message.Text
				existing.FileId = message.FileId
				existing.File = message.File
				existing.Client = message.Client
				existing.Sending = false
				existing.Received = true
				existing.Read = false
				existing.ReplyToMessageId = message.ReplyToMessageId
				IQLog.i(
					TAG, String.format(
						"Received a message confirmation, localId=%d",
						message.LocalId
					)
				)
				insertMessageToDatabase(existing)
				for (listener in messageListeners) {
					execute { listener.messageUpdated(existing) }
				}
				return
			}
		}

		// Check for duplicates
		messages?.let { messages ->
			for (msg in messages) {
				if (msg.Id == message.Id) {
					return
				}
			}
		}

		messages?.add(message)
		insertMessageToDatabase(message)
		IQLog.i(TAG, String.format("Received a new message, messageId=%d", message.Id))
		for (listener in messageListeners) {
			execute { listener.messageReceived(message) }
		}

		enqueueReceived(message)
	}

	private fun messageDeleted(event: ChatEvent) {
		val messagesToDelete = event.Messages

		if (messagesToDelete.isNullOrEmpty()) {
			return
		}

		for (chatMessageToDelete in messagesToDelete) {
			var oldMessage: ChatMessage? = null

			messages?.let {
				for (message in it) {
					if (message.Id == chatMessageToDelete.Id) {
						oldMessage = message
					}
				}
			}

			oldMessage?.let { messageToRemove ->
				messages?.remove(messageToRemove)
				IQLog.i(TAG, String.format("Deleted message, messageId=%d", messageToRemove.Id))
			}

			CoroutineScope(Dispatchers.IO).launch {
				messageDao?.deleteMessageByLocalId(chatMessageToDelete.LocalId)
			}

			for (listener in messageListeners) {
				execute { listener.messageDeleted(chatMessageToDelete) }
			}
		}
	}

	private fun messageReceived(event: ChatEvent) {
		event.MessageId?.let { messageId ->
			val message = getMessageById(messageId) ?: return

			val messageEventId = message.EventId
			if (messageEventId != null && messageEventId >= event.Id) {
				return
			}

			message.EventId = event.Id
			message.Received = true
			message.ReceivedAt = event.CreatedAt
			IQLog.i(TAG, String.format("Marked a message as received, messageId=%d", message.Id))
			for (listener in messageListeners) {
				execute { listener.messageUpdated(message) }
			}
		}
	}

	private fun messageRead(event: ChatEvent) {
		if (event.MessageId == null) {
			return
		}

		event.MessageId?.let { messageId ->
			val message = getMessageById(messageId) ?: return

			val messageEventId = message.EventId
			if (messageEventId != null && messageEventId >= event.Id) {
				return
			}

			message.EventId = event.Id
			message.Read = true
			message.ReadAt = event.CreatedAt
			if (!message.Received) {
				message.Received = true
				message.ReceivedAt = event.CreatedAt
			}
			IQLog.i(TAG, String.format("Marked a message as read, messageId=%d", message.Id))

			for (listener in messageListeners) {
				execute { listener.messageUpdated(message) }
			}
		}
	}

	private fun ratingIgnored(event: ChatEvent) {
		val message = event.Message ?: return

		val existing = getMessageByLocalId(message.LocalId)

		if (existing != null) {
			existing.Rating = message.Rating
			IQLog.i(
				TAG, String.format(
					"Received a rating confirmation, localId=%d",
					message.LocalId
				)
			)
			for (listener in messageListeners) {
				execute { listener.messageUpdated(existing) }
			}
			return
		}
	}

	private fun messageTyping(event: ChatEvent) {
		for (listener in messageListeners) {
			execute { listener.eventTyping(event) }
		}
	}

	private fun chatSubtitleChanged(event: ChatEvent) {
		event.ChatSubtitle?.let {
			chatSubtitleFlow.value = it
		}
	}

	private fun fileUpdated(event: ChatEvent) {
		event.MessageId?.let { messageId ->
			val message = getMessageById(messageId) ?: return
			val fileId = message.FileId ?: return

			coroutineScope.launch(Dispatchers.IO) {
				try {
					val interactor =
						GetConfigsInteractorImpl(NetworkModule.provideGetConfigApiService())
					val file = interactor.getFile(fileId)
					file?.let { prepareFile(it) }
					IQLog.d(TAG, "success got file: ${file?.Id}")
					message.File = file

					for (listener in messageListeners) {
						execute { listener.messageUpdated(message) }
					}
				} catch (e: Exception) {
					IQLog.e(TAG, e.message, e)
				}
			}
		}
	}

	fun prepareFile(file: UploadedFile) {
		file.Url = file.Id?.let { fileUrl(it) }
		if (file.Type == FileType.IMAGE) {
			file.ImagePreviewUrl = fileImageUrl(file.Id, FileImageSize.PREVIEW)
			file.imageUrl = fileImageUrl(file.Id, FileImageSize.ORIGINAL)
		}
	}

	private fun fileUrl(fileId: String): String {
		return String.format("%s/public/api/v1/files/get/%s", getBaseUrl(), fileId)
	}

	private fun fileImageUrl(fileId: String?, size: FileImageSize): String {
		return String.format("%s/public/api/v1/files/image/%s?size=%s", getBaseUrl(), fileId, size)
	}

	private fun insertMessageToDatabase(message: ChatMessage) {
		IQLog.i(TAG, "insertMessageToDatabase: $message}")
		CoroutineScope(Dispatchers.IO).launch {
			messageDao?.insertMessage(message.toDatabaseMessage())
			listenToUnread()
		}
	}

	private fun checkUnsendMessages(databaseMessages: List<DatabaseMessage>?, chatId: Long): List<ChatMessage> {
		val messagesToAdd: MutableList<ChatMessage> = mutableListOf()
		val messagesToSend = databaseMessages?.filter { it.id == 0L }

		messagesToSend?.forEach {
			if(chatId == it.chatId && chatId != 0L){
				if(it.sending && !it.error) {
					if (it.upload != null) {
						it.toChatMessage()?.let { chatMessage ->
							sendFile(chatMessage, 0, false)
						}
					} else {
						if (!it.text.isNullOrEmpty()) {
							val form = ChatMessageForm.text(it.localId, it.text, it.replyToMessageId)
							sendQueue.add(form)
						} else {
							CoroutineScope(Dispatchers.IO).launch {
								messageDao?.deleteMessageByLocalId(it.localId)
							}
							return@forEach
						}
					}
				}

				it.toChatMessage()?.let {
						chatMessage -> messagesToAdd.add(chatMessage)
				}
			}
		}

		handler?.postDelayed({ send() }, 1000)
		return messagesToAdd
	}
}
