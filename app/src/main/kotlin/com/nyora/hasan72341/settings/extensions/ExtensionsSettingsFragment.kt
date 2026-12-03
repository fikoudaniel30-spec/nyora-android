package com.nyora.hasan72341.settings.extensions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import com.nyora.hasan72341.BuildConfig
import com.nyora.hasan72341.R
import com.nyora.hasan72341.core.ui.BasePreferenceFragment
import com.nyora.hasan72341.core.util.ext.viewLifecycleScope
import com.nyora.hasan72341.mihon.MihonExtensionManager
import com.nyora.hasan72341.mihon.extensions.install.ExtensionInstallService
import com.nyora.hasan72341.mihon.extensions.repo.ExternalExtensionRepo
import com.nyora.hasan72341.mihon.extensions.repo.ExternalExtensionRepoRepository
import com.nyora.hasan72341.mihon.extensions.repo.ExternalExtensionRepoRepository.AddRepoResult
import com.nyora.hasan72341.mihon.extensions.repo.ExternalExtensionType
import com.nyora.hasan72341.mihon.extensions.repo.RepoAvailableExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * Extension repositories, exactly like Tachiyomi/Mihon, Aniyomi/Dantotsu:
 * add an index URL, browse what it publishes, install, and rescan.
 */
@AndroidEntryPoint
class ExtensionsSettingsFragment : BasePreferenceFragment(R.string.extensions) {

	@Inject
	lateinit var repoRepository: ExternalExtensionRepoRepository

	@Inject
	lateinit var installService: ExtensionInstallService

	@Inject
	lateinit var extensionManager: MihonExtensionManager

	private val installApk = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri != null) {
			installFromUri(uri)
		}
	}

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		addPreferencesFromResource(R.xml.pref_extensions)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewLifecycleScope.launch {
			extensionManager.installedExtensions.collect { extensions ->
				val count = extensions.size
				findPreference<Preference>("extensions_installed")?.summary =
					resources.getQuantityString(R.plurals.items, count, count)
			}
		}
		viewLifecycleScope.launch {
			val repos = repoRepository.getByType(ExternalExtensionType.MIHON) +
				repoRepository.getByType(ExternalExtensionType.ANIYOMI)
			findPreference<Preference>("extensions_add_repo")?.summary =
				resources.getQuantityString(R.plurals.items, repos.size, repos.size)
		}
	}

	override fun onPreferenceTreeClick(preference: Preference): Boolean = when (preference.key) {
		"extensions_installed" -> {
			showInstalled()
			true
		}

		"extensions_add_repo" -> {
			chooseType { type -> showRepoUrlDialog(type) }
			true
		}

		"extensions_browse" -> {
			chooseType { type -> loadAvailable(type) }
			true
		}

		"extensions_install_apk" -> {
			installApk.launch(
				arrayOf("application/vnd.android.package-archive", "application/octet-stream"),
			)
			true
		}

		"extensions_rescan" -> {
			rescan()
			true
		}

		"extensions_unknown_sources" -> {
			openUnknownSources()
			true
		}

		else -> super.onPreferenceTreeClick(preference)
	}

	private fun chooseType(onSelected: (ExternalExtensionType) -> Unit) {
		val labels = arrayOf(
			getString(R.string.extensions_type_mihon),
			getString(R.string.extensions_type_aniyomi),
		)
		MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.extensions_repo_type)
			.setItems(labels) { _, which ->
				onSelected(
					if (which == 0) ExternalExtensionType.MIHON else ExternalExtensionType.ANIYOMI,
				)
			}
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun showInstalled() {
		val installed = extensionManager.installedExtensions.value
		if (installed.isEmpty()) {
			snack(R.string.extensions_none_installed)
			return
		}
		val items = installed.map {
			"${it.appName} ${it.versionName} · ${it.sources.size} sources"
		}.toTypedArray()
		MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.extensions_installed)
			.setItems(items) { _, _ -> }
			.setPositiveButton(android.R.string.ok, null)
			.show()
	}

	private fun showRepoUrlDialog(type: ExternalExtensionType) {
		val input = EditText(requireContext()).apply {
			hint = getString(R.string.extensions_repo_url_hint)
			setSingleLine()
		}
		val container = FrameLayout(requireContext()).apply {
			setPadding(48, 24, 48, 0)
			addView(input)
		}
		MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.extensions_add_repo)
			.setView(container)
			.setPositiveButton(android.R.string.ok) { _, _ ->
				val url = input.text?.toString()?.trim().orEmpty()
				if (url.isNotBlank()) {
					addRepo(type, url)
				}
			}
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun addRepo(type: ExternalExtensionType, url: String) {
		viewLifecycleScope.launch {
			val result = repoRepository.addRepo(type, url)
			val message = when (result) {
				is AddRepoResult.Success ->
					getString(R.string.extensions_repo_added, result.repo.name)

				is AddRepoResult.DuplicateFingerprint ->
					getString(R.string.extensions_repo_exists)

				is AddRepoResult.FetchFailed ->
					getString(
						R.string.extensions_repo_failed,
						result.error.message ?: result.error.toString(),
					)

				AddRepoResult.InvalidUrl -> getString(R.string.extensions_repo_invalid)
				AddRepoResult.RepoAlreadyExists -> getString(R.string.extensions_repo_exists)
			}
			snack(message)
		}
	}

	private fun loadAvailable(type: ExternalExtensionType) {
		viewLifecycleScope.launch {
			val available = runCatching { repoRepository.getAvailableExtensions(type) }
				.getOrElse { emptyList() }
			if (available.isEmpty()) {
				snack(R.string.extensions_no_available)
				return@launch
			}
			val shown = available.take(250)
			val items = shown.map { "${it.name} (${it.lang}) — ${it.versionName}" }.toTypedArray()
			MaterialAlertDialogBuilder(requireContext())
				.setTitle(R.string.extensions_browse)
				.setItems(items) { _, index -> installExtension(shown[index]) }
				.setNegativeButton(android.R.string.cancel, null)
				.show()
		}
	}

	private fun installExtension(extension: RepoAvailableExtension) {
		val ctx = context ?: return
		if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
			!ctx.packageManager.canRequestPackageInstalls()
		) {
			snack(R.string.extensions_allow_unknown_first)
			openUnknownSources()
			return
		}
		val progress = Snackbar.make(
			requireView(),
			R.string.extensions_downloading,
			Snackbar.LENGTH_INDEFINITE,
		)
		progress.show()
		viewLifecycleScope.launch {
			val result = runCatching { installService.createInstallIntent(extension) }
			progress.dismiss()
			result.onSuccess { intent ->
				if (intent == null) {
					snack(R.string.extensions_install_failed)
				} else {
					runCatching { startActivity(intent) }
						.onFailure {
							snack(it.message ?: getString(R.string.extensions_install_failed))
						}
				}
			}.onFailure { error ->
				snack(error.message ?: getString(R.string.extensions_install_failed))
			}
		}
	}

	private fun installFromUri(uri: Uri) {
		val ctx: Context = context ?: return
		viewLifecycleScope.launch {
			val file = withContext(Dispatchers.IO) {
				val dir = File(ctx.cacheDir, "extension-installs").apply { mkdirs() }
				val output = File(dir, "extension-${System.currentTimeMillis()}.apk")
				ctx.contentResolver.openInputStream(uri)?.use { input ->
					output.outputStream().use { stream -> input.copyTo(stream) }
				}
				output
			}
			val apkUri = FileProvider.getUriForFile(ctx, "${BuildConfig.APPLICATION_ID}.files", file)
			val intent = Intent(Intent.ACTION_VIEW).apply {
				setDataAndType(apkUri, "application/vnd.android.package-archive")
				addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
				addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
			}
			runCatching { ctx.startActivity(intent) }
				.onFailure { snack(R.string.extensions_install_failed) }
		}
	}

	private fun rescan() {
		viewLifecycleScope.launch {
			extensionManager.loadExtensions()
			snack(R.string.extensions_rescan_done)
		}
	}

	private fun openUnknownSources() {
		val intent = Intent(
			Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
			Uri.parse("package:${requireContext().packageName}"),
		)
		runCatching { startActivity(intent) }
			.onFailure { snack(R.string.extensions_unknown_sources_failed) }
	}

	private fun snack(@StringRes resId: Int) {
		snack(getString(resId))
	}

	private fun snack(message: String) {
		val root = view ?: return
		Snackbar.make(root, message, Snackbar.LENGTH_LONG).show()
	}
}
