package com.nyora.hasan72341.main.ui.assistant

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import com.nyora.hasan72341.R
import com.nyora.hasan72341.ai.data.AiRepository
import com.nyora.hasan72341.ai.data.ChatMessage
import com.nyora.hasan72341.core.nav.router
import com.nyora.hasan72341.core.prefs.AppSettings
import com.nyora.hasan72341.databinding.ActivityAssistantChatBinding
import com.nyora.hasan72341.reader.domain.ReaderColorFilter
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

/**
 * Small chat UI opened by the floating "✦" bubble. It can answer questions and
 * execute a few app actions requested in natural language (theme, reader
 * contrast, settings, backup).
 */
@AndroidEntryPoint
class AssistantChatActivity : AppCompatActivity() {

	@Inject
	lateinit var aiRepository: AiRepository

	@Inject
	lateinit var settings: AppSettings

	private lateinit var binding: ActivityAssistantChatBinding
	private val history = mutableListOf<ChatMessage>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		binding = ActivityAssistantChatBinding.inflate(layoutInflater)
		setContentView(binding.root)
		binding.buttonSend.setOnClickListener { send() }
		binding.buttonClose.setOnClickListener { finish() }
		binding.output.text = getString(R.string.assistant_welcome)
	}

	private fun send() {
		val question = binding.input.text?.toString()?.trim().orEmpty()
		if (question.isEmpty()) {
			return
		}
		binding.input.text?.clear()
		binding.output.text = getString(R.string.ai_thinking)
		history += ChatMessage("user", question)
		lifecycleScope.launch {
			val result = runCatching {
				aiRepository.getCompletion(
					listOf(ChatMessage("system", systemPrompt())) + history,
				).getOrThrow()
			}
			result.onSuccess { text ->
				val action = text.lines().firstOrNull { it.trim().startsWith("{") }
				val answer = text.lines()
					.filterNot { it.trim().startsWith("{") }
					.joinToString("\n")
					.trim()
					.ifBlank { text }
				binding.output.text = answer
				history += ChatMessage("assistant", answer)
				if (action != null) {
					executeAction(action.trim())
				}
			}.onFailure { error ->
				binding.output.text = error.message ?: error.toString()
			}
		}
	}

	private fun systemPrompt(): String = """
		You are Yomiko, the app's floating assistant. Answer in French.
		You can perform app actions. To do one, include exactly one line containing a JSON object:
		{"action":"set_theme","value":"dark"} (light, dark or system)
		{"action":"set_contrast","value":0.4} (between -0.5 and 1.0)
		{"action":"open_settings"}
		{"action":"backup"}
		{"action":"close"}
		Only include the JSON line when the user asks for that action. Otherwise answer normally and helpfully.
		Current theme: ${settings.theme}. Current reader contrast: ${settings.readerColorFilter?.contrast ?: 0f}.
	""".trimIndent()

	private fun executeAction(json: String) {
		try {
			val obj = JSONObject(json)
			when (obj.optString("action")) {
				"set_theme" -> {
					val mode = when (obj.optString("value", "dark")) {
						"light" -> AppCompatDelegate.MODE_NIGHT_NO
						"dark" -> AppCompatDelegate.MODE_NIGHT_YES
						else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
					}
					settings.setTheme(mode)
					AppCompatDelegate.setDefaultNightMode(mode)
					Toast.makeText(this, R.string.assistant_theme_changed, Toast.LENGTH_SHORT).show()
				}

				"set_contrast" -> {
					val value = obj.optDouble("value", 0.0).toFloat().coerceIn(-0.5f, 1f)
					val current = settings.readerColorFilter
						?: ReaderColorFilter(0f, 0f, false, false, false)
					settings.readerColorFilter = current.copy(contrast = value)
					Toast.makeText(
						this,
						R.string.assistant_contrast_changed,
						Toast.LENGTH_SHORT,
					).show()
				}

				"open_settings", "backup" -> {
					router.openSettings()
					finish()
				}

				"close" -> finish()
			}
		} catch (_: Exception) {
			// The model may include extra prose around the JSON. Ignoring the
			// malformed action is safer than crashing the chat.
		}
	}
}
