package ru.iqchannels.sdk.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.iqchannels.sdk.R
import ru.iqchannels.sdk.app.SecureDialogController
import ru.iqchannels.sdk.download.FileDownloader
import ru.iqchannels.sdk.localization.IQChannelsLanguage
import ru.iqchannels.sdk.ui.Colors.textColor
import java.io.File

class FileActionsChooseFragment : BottomSheetDialogFragment() {

	companion object {
		private const val ARG_URL = "FileActionsChooseFragment#argUrl"
		private const val ARG_FILE_NAME = "FileActionsChooseFragment#argFileName"
		private const val REQUEST_STORAGE_PERMISSION = 1
		const val REQUEST_KEY = "FileActionsChooseFragment#requestKey"
		const val KEY_DOWNLOAD_ID = "FileActionsChooseFragment#downloadId"
		const val KEY_FILE_NAME = "FileActionsChooseFragment#resultFileName"

		fun newInstance(url: String, fileName: String): FileActionsChooseFragment {
			val fragment = FileActionsChooseFragment()
			val args = Bundle()
			args.putString(ARG_URL, url)
			args.putString(ARG_FILE_NAME, fileName)
			fragment.arguments = args

			return fragment
		}
	}

	override fun getTheme(): Int {
		return R.style.Theme_BottomNavBar
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	): View? {
		super.onCreateView(inflater, container, savedInstanceState)
		return inflater.inflate(R.layout.fragment_file_actions_choose, container, false)
	}

	@RequiresApi(Build.VERSION_CODES.Q)
	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		dialog?.window?.let { SecureDialogController.apply(it) }

		val tvOpenFile = view.findViewById<TextView>(R.id.tv_open_file)
		tvOpenFile?.text = "Open file"
		val tvSaveFile = view.findViewById<TextView>(R.id.tv_save_file)
		tvSaveFile?.text = "Save file"
		val url = requireArguments().getString(ARG_URL)
		val fileName = requireArguments().getString(ARG_FILE_NAME)
		tvOpenFile.setTextColor(textColor())
		tvSaveFile.setTextColor(textColor())

		tvOpenFile.setOnClickListener {
			openFile(url, fileName)
			dismiss()
		}

		tvSaveFile.setOnClickListener {
			if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
				if (ContextCompat.checkSelfPermission(
						requireContext(),
						Manifest.permission.WRITE_EXTERNAL_STORAGE
					)
					== PackageManager.PERMISSION_GRANTED
				) {
					downloadAndFinish(context, url, fileName)
				} else {
					ActivityCompat.requestPermissions(
						requireActivity(), arrayOf(
							Manifest.permission.WRITE_EXTERNAL_STORAGE
						), REQUEST_STORAGE_PERMISSION
					)
				}
			} else {
				downloadAndFinish(context, url, fileName)
			}
		}
	}

	private fun openFile(url: String?, fileName: String?) {
		if (url == null || fileName == null) {
			return
		}
		val context = context ?: return

		CoroutineScope(Dispatchers.IO).launch {
			val errorMessage = IQChannelsLanguage.iqChannelsLanguage.fileSavedError
			val content = FileDownloader.downloadFile(url)
			val file = content?.let { FileDownloader.writePreviewFile(context, fileName, it) }

			withContext(Dispatchers.Main) {
				if (file == null) {
					Toast.makeText(context, errorMessage, Toast.LENGTH_LONG).show()
				} else {
					showFilePreview(context, file)
				}
			}
		}
	}

	private fun showFilePreview(context: Context, file: File) {
		val authority = String.format("%s.iqchannels.fileprovider", context.packageName)
		val uri = FileProvider.getUriForFile(context, authority, file)
		val intent = Intent(Intent.ACTION_VIEW).apply {
			setDataAndType(uri, fileMimeType(file.name))
			addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}

		try {
			context.startActivity(intent)
		} catch (e: ActivityNotFoundException) {
			Toast.makeText(context, IQChannelsLanguage.iqChannelsLanguage.fileSavedError, Toast.LENGTH_LONG).show()
		}
	}

	private fun fileMimeType(fileName: String): String {
		val extension = fileName.substringAfterLast('.', "")
		if (extension.isEmpty()) {
			return "application/octet-stream"
		}

		val mimeType = MimeTypeMap.getSingleton()
			.getMimeTypeFromExtension(extension.lowercase())
		return mimeType ?: "application/octet-stream"
	}

	@RequiresApi(Build.VERSION_CODES.Q)
	override fun onRequestPermissionsResult(
		requestCode: Int,
		permissions: Array<String>,
		grantResults: IntArray
	) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (requestCode == REQUEST_STORAGE_PERMISSION) {
			if (grantResults[0] == PackageManager.PERMISSION_GRANTED) {
				val url = requireArguments().getString(ARG_URL)
				val fileName = requireArguments().getString(ARG_FILE_NAME)
				downloadAndFinish(requireActivity(), url, fileName)
			}
		}
	}

	@RequiresApi(Build.VERSION_CODES.Q)
	fun downloadAndFinish(context: Context?, url: String?, fileName: String?) {
		val successMessage = IQChannelsLanguage.iqChannelsLanguage.fileSavedText
		val errorMessage = IQChannelsLanguage.iqChannelsLanguage.fileSavedError

		CoroutineScope(Dispatchers.IO).launch {
			val fileContent = url?.let { FileDownloader.downloadFile(it) }
			if (fileContent != null && fileName != null) {
				FileDownloader.saveFileToDownloads(context, fileName, fileContent)
				withContext(Dispatchers.Main) {
					Toast.makeText(context, successMessage, Toast.LENGTH_LONG).show()
				}
			} else {
				withContext(Dispatchers.Main) {
					Toast.makeText(context, errorMessage, Toast.LENGTH_LONG).show()
				}
			}
		}
		dismiss()
	}
}