package ru.iqchannels.sdk.download

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.iqchannels.sdk.app.IQChannels
import java.io.File

object FileDownloader {

	@RequiresApi(Build.VERSION_CODES.Q)
	fun saveFileToDownloads(context: Context?, fileName: String, fileContent: ByteArray) {
		val contentResolver = context?.contentResolver
		val contentValues = ContentValues().apply {
			put(MediaStore.Downloads.DISPLAY_NAME, fileName)
			put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
		}

		val uri = contentResolver?.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
		uri?.let {
			contentResolver.openOutputStream(it)?.use { outputStream ->
				outputStream.write(fileContent)
			}
		}
	}

	fun downloadFile(url: String): ByteArray? {
		val client = OkHttpClient.Builder()
			.apply {
				if (IQChannels.sslBypassEnabled) {
					sslSocketFactory(IQChannels.sslBypassContext.socketFactory, IQChannels.trustAllManager)
					hostnameVerifier { _, _ -> true }
				}
			}
			.build()
		val builder = Request.Builder().url(url)
		IQChannels.getCurrentToken()?.let { token ->
			builder.addHeader("Cookie", "client-session=$token")
		}
		val request = builder.build()

		return try {
			client.newCall(request).execute().use { response ->
				if (response.isSuccessful) {
					response.body?.bytes()
				} else {
					null
				}
			}
		} catch (e: Exception) {
			e.printStackTrace()
			null
		}
	}

	fun writePreviewFile(context: Context, fileName: String, fileContent: ByteArray): File? {
		val dir = File(context.cacheDir, "files")
		if (!dir.exists() && !dir.mkdirs()) {
			return null
		}

		val safeName = fileName.replace(Regex("[/\\\\]"), "_")
		val file = File(dir, safeName)
		return try {
			file.writeBytes(fileContent)
			file
		} catch (e: Exception) {
			e.printStackTrace()
			null
		}
	}
}