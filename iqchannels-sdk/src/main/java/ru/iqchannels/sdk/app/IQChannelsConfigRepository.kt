package ru.iqchannels.sdk.app

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.iqchannels.sdk.IQLog
import ru.iqchannels.sdk.domain.models.Channel
import ru.iqchannels.sdk.domain.models.ChatType
import ru.iqchannels.sdk.schema.ChatFilesConfig

internal object IQChannelsConfigRepository {

	private const val TAG = "iqchannels"

	var config: IQChannelsConfig2? = null

	var credentials: String? = null

	private val _channels = MutableStateFlow<List<Channel>?>(null)
	val channels = _channels.asStateFlow()

	private var job: Job? = null

	var chatFilesConfig: ChatFilesConfig? = null

	internal fun applyConfig(config: IQChannelsConfig2, credentials: String) {
		this.config = config
		this.credentials = credentials

		if (config.channels.isNotEmpty()) {
			IQChannels.channels = config.channels

			if (job == null || job?.isActive == false) {
				val excHandler = CoroutineExceptionHandler { _, throwable ->
					IQLog.e("applyConfig", "Apply conf error", throwable)
				}

				val coroutineContext = SupervisorJob() + Dispatchers.IO + CoroutineName("applyConfig-worker") + excHandler
				job = CoroutineScope(coroutineContext).launch {
					val channels = mutableListOf<Channel>()
					config.channels.forEach { channel ->
						IQChannels.configureClient(
							IQChannelsConfig(
								config.address,
								config.channels,
								channel,
								disableSSLValidation = config.disableSSLValidation,
								disableScreenshots = config.disableScreenshots,
								uiOptions = config.uiOptions,
								source = config.source
							)
						)
						val clientAuth = IQChannels.login2(credentials)

						clientAuth.Client?.MultiChatsInfo?.let { multiChatsInfo ->
							if (multiChatsInfo.ChannelType == "info") {
								channels.add(
									Channel(
										id = channel,
										name = multiChatsInfo.ChannelName,
										chatType = ChatType.INFO,
										iconColor = multiChatsInfo.ChannelIconColor
									)
								)
							} else {
								if (multiChatsInfo.EnableChat) {
									channels.add(
										Channel(
											id = channel,
											name = multiChatsInfo.ChannelName,
											chatType = ChatType.REGULAR,
											iconColor = multiChatsInfo.ChannelIconColor
										)
									)
								}

								if (multiChatsInfo.EnableForPersonalManagers) {
									val pmChatKnown = multiChatsInfo.PersonalManagerChatExists ?: true
									val hasPersonalManager =
										(clientAuth.Client?.PersonalManagerId ?: 0) > 0 ||
											(clientAuth.Client?.PersonalManagerGroupId ?: 0) > 0
									if (pmChatKnown || hasPersonalManager) {
										channels.add(
											Channel(
												id = channel,
												name = multiChatsInfo.ChannelName,
												chatType = ChatType.PERSONAL_MANAGER,
												iconColor = multiChatsInfo.ChannelIconColor
											)
										)
									}
								}
							}
						}
					}

					channels.takeIf { it.isNotEmpty() }?.let {
						_channels.value = it

						val defaultChannel =
							it.firstOrNull { channel -> channel.chatType == ChatType.REGULAR }
								?: it.first()
						IQChannels.configureClient(
							IQChannelsConfig(
								config.address,
								config.channels,
								defaultChannel.id,
								disableSSLValidation = config.disableSSLValidation,
								disableScreenshots = config.disableScreenshots,
								uiOptions = config.uiOptions,
								source = config.source
							)
						)
						IQChannels.chatType = defaultChannel.chatType
						IQChannels.login(credentials)
					} ?: run {
						IQLog.e(
							TAG,
							"applyConfig: no enabled channels found, address=${config.address}"
						)
					}
				}
			}
		}
	}
}