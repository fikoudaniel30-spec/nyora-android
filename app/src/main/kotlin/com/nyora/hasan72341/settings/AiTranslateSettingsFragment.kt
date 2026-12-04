package com.nyora.hasan72341.settings

import android.os.Bundle
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import com.nyora.hasan72341.R
import com.nyora.hasan72341.ai.data.AiRepository
import com.nyora.hasan72341.ai.data.ChatMessage
import com.nyora.hasan72341.core.prefs.AppSettings
import com.nyora.hasan72341.core.ui.BasePreferenceFragment
import com.nyora.hasan72341.core.util.ext.viewLifecycleScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AiTranslateSettingsFragment : BasePreferenceFragment(R.string.ai_settings_title) {

	@Inject
	lateinit var aiRepository: AiRepository

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		addPreferencesFromResource(R.xml.pref_ai_translate)
		findPreference<SwitchPreferenceCompat>(AppSettings.KEY_FLOATING_ASSISTANT)?.onPreferenceChangeListener =
			Preference.OnPreferenceChangeListener { _, newValue ->
				settings.isFloatingAssistantEnabled = newValue == true
				Toast.makeText(
					requireContext(),
					R.string.floating_assistant_toggle_hint,
					Toast.LENGTH_SHORT,
				).show()
				true
			}
	}

	override fun onPreferenceTreeClick(preference: Preference): Boolean {
		return when (preference.key) {
			KEY_TEST_CONNECTION -> {
				testConnection()
				true
			}
			else -> super.onPreferenceTreeClick(preference)
		}
	}

	private fun testConnection() {
		viewLifecycleScope.launch {
			val result = aiRepository.getCompletion(
				listOf(ChatMessage("user", "Reply with exactly: OK")),
			)
			if (!isAdded) {
				return@launch
			}
			val root = view ?: return@launch
			val message = result.fold(
				onSuccess = { getString(R.string.ai_test_success) },
				onFailure = { getString(R.string.ai_test_failure, it.message ?: it.toString()) },
			)
			Snackbar.make(root, message, Snackbar.LENGTH_LONG).show()
		}
	}

	private companion object {
		const val KEY_TEST_CONNECTION = "ai_test_connection"
	}
}
