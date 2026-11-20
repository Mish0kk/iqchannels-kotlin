package ru.iqchannels.sdk.ui.channels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.iqchannels.sdk.app.AdvancedUnread
import ru.iqchannels.sdk.app.AdvancedUnreadListener
import ru.iqchannels.sdk.app.Cancellable
import ru.iqchannels.sdk.analytics.AnalyticsEvent
import ru.iqchannels.sdk.analytics.AnalyticsEventType
import ru.iqchannels.sdk.app.IQChannels
import ru.iqchannels.sdk.app.IQChannelsConfig
import ru.iqchannels.sdk.app.UIOptions
import ru.iqchannels.sdk.app.IQChannelsConfigRepository
import ru.iqchannels.sdk.app.IQChannelsListener
import ru.iqchannels.sdk.domain.models.Channel
import ru.iqchannels.sdk.schema.ClientAuth

class ChannelsViewModel : ViewModel() {

	private val _channels = MutableStateFlow<List<Channel>>(emptyList())
	val channels = _channels.asStateFlow()

	private val _advancedUnread = MutableStateFlow<AdvancedUnread?>(null)
	val advancedUnread = _advancedUnread.asStateFlow()

	private val _events = MutableSharedFlow<Event>()
	val events = _events.asSharedFlow()

	private var advancedUnreadCancellable: Cancellable? = null
	private var channelsListenerCancellable: Cancellable? = null
	private var pendingChannelEnter: Channel? = null
	private var pendingScreenView = false

	init {
		viewModelScope.launch {
			IQChannelsConfigRepository.channels.collect { list ->
				if (list != null) {
					_channels.value = list
					onAnalyticsStateMaybeChanged()
				}
			}
		}

		advancedUnreadCancellable = IQChannels.addAdvancedUnreadListener(
			object : AdvancedUnreadListener {
				override fun advancedUnreadChanged(unread: AdvancedUnread?) {
					_advancedUnread.value = unread?.let {
						AdvancedUnread().apply { channels = it.channels }
					}
				}

				override fun advancedUnreadException(e: Exception) {}
			}
		)

		channelsListenerCancellable = IQChannels.addListener(object : IQChannelsListener {
			override fun authenticating() {}

			override fun authComplete(auth: ClientAuth) {
				val channel = pendingChannelEnter
				if (channel != null) {
					pendingChannelEnter = null
					IQChannels.analytics.trackChannelEnterOnce(
						AnalyticsEvent.channelEnterPayload(
							name = channel.name,
							chatType = channel.chatType,
							channelId = auth.Client?.ChannelId,
							unreadInChannel = AnalyticsEvent.unreadInChannel(channel, advancedUnread.value)
						)
					)
				}
				onAnalyticsStateMaybeChanged()
			}

			override fun authFailed(e: Exception, attempt: Int) {}
		})
	}

	override fun onCleared() {
		advancedUnreadCancellable?.cancel()
		advancedUnreadCancellable = null
		channelsListenerCancellable?.cancel()
		channelsListenerCancellable = null
		super.onCleared()
	}

	fun onViewCreated() {
		if (channels.value.size == 1) {
			openChat(channels.value.first(), true)
		}
	}

	fun onChannelClick(channel: Channel) {
		openChat(channel)
	}

	fun onFragmentResume() {
		if (!trackScreenViewIfNeeded()) {
			pendingScreenView = true
		}
	}

	private fun openChat(channel: Channel, clearStack: Boolean = false) = viewModelScope.launch {
		IQChannels.configureClient(
			IQChannelsConfig(
				address = IQChannelsConfigRepository.config?.address,
				channels =  IQChannelsConfigRepository.config?.channels,
				chatToOpen = channel.id,
				disableSSLValidation = IQChannelsConfigRepository.config?.disableSSLValidation ?: false,
								disableScreenshots = IQChannelsConfigRepository.config?.disableScreenshots ?: false,
				uiOptions = IQChannelsConfigRepository.config?.uiOptions ?: UIOptions()
			)
		)
		IQChannels.chatType = channel.chatType
		IQChannelsConfigRepository.credentials?.let { IQChannels.login(it) }
		pendingChannelEnter = channel
		_events.emit(Navigate2Chat(channel, clearStack))
	}

	private fun onAnalyticsStateMaybeChanged() {
		if (pendingScreenView && trackScreenViewIfNeeded()) {
			pendingScreenView = false
		}
	}

	private fun trackScreenViewIfNeeded(): Boolean {
		val channels = _channels.value
		if (channels.isEmpty()) {
			return false
		}
		if (!IQChannels.analytics.allows(AnalyticsEventType.SCREEN_VIEW)) {
			return false
		}
		IQChannels.analytics.track(
			AnalyticsEventType.SCREEN_VIEW,
			AnalyticsEvent.screenViewPayload(
				channelCount = channels.size,
				unreadTotal = AnalyticsEvent.unreadTotal(channels, advancedUnread.value)
			)
		)
		return true
	}

	sealed class Event

	data class Navigate2Chat(val channel: Channel, val clearStack: Boolean) : Event()
}