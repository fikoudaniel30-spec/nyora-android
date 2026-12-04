package com.nyora.hasan72341.main.ui.assistant

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.nyora.hasan72341.R
import com.nyora.hasan72341.ai.data.AiRepository
import com.nyora.hasan72341.ai.data.ChatMessage
import com.nyora.hasan72341.core.nav.router
import com.nyora.hasan72341.core.prefs.AppSettings
import com.nyora.hasan72341.core.ui.BaseActivity
import com.nyora.hasan72341.databinding.SheetAssistantBinding
import com.nyora.hasan72341.reader.domain.ReaderColorFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistantEntryPoint {
	fun aiRepository(): AiRepository
	fun settings(): AppSettings
}

/**
 * The floating assistant: a small, welcoming bottom sheet with a chat, quick
 * actions (theme, contrast, backup, look at the screen) and app control.
 */
class AssistantSheet(private val activity: BaseActivity<*>) : BottomSheetDialog(activity) {

	private val binding = SheetAssistantBinding.inflate(LayoutInflater.from(activity))
	private val entryPoint = EntryPointAccessors.fromApplication(
		activity.applicationContext,
		AssistantEntryPoint::class.java,
	)
	private val aiRepository = entryPoint.aiRepository()
	private val settings = entryPoint.settings()
	private val history = mutableListOf<ChatMessage>()
	private var busy = false

	init {
		setContentView(binding.root)
		binding.buttonClose.setOnClickListener { dismiss() }
		binding.buttonSend.setOnClickListener { send() }
		binding.chipScreen.setOnClickListener { requestScreen() }
		binding.chipTheme.setOnClickListener { toggleTheme() }
		binding.chipContrast.setOnClickListener { bumpContrast() }
		binding.chipBackup.setOnClickListener { activity.requestBackup() }
		setOnShowListener {
			behavior?.apply {
				state = BottomSheetBehavior.STATE_EXPANDED
				isDraggable = true
			}
		}
		addMessage(activity.getString(R.string.assistant_hello), fromUser = false)
	}

	// --- Chat ---

	private fun send() {
		if (busy) return
		val question = binding.input.text?.toString()?.trim().orEmpty()
		if (question.isEmpty()) return
		binding.input.text?.clear()
		addMessage(question, fromUser = true)
		history += ChatMessage("user", question)
		val typing = addMessage(activity.getString(R.string.assistant_typing), fromUser = false, temporary = true)
		busy = true
		binding.buttonSend.isEnabled = false
		activity.lifecycleScope.launch {
			val messages = buildList {
				add(ChatMessage("system", SYSTEM_PROMPT))
				addAll(history)
			}
			val result = aiRepository.getCompletion(messages)
			binding.messages.removeView(typing)
			busy = false
			binding.buttonSend.isEnabled = true
			result.onSuccess(::handleAnswer)
				.onFailure { addMessage(it.message ?: it.toString(), fromUser = false) }
		}
	}

	private fun handleAnswer(text: String) {
		val action = text.lineSequence()
			.map { it.trim() }
			.firstOrNull { it.startsWith("{") && it.endsWith("}") }
		val answer = text.lineSequence()
			.filterNot { it.trim() == action }
			.joinToString("\n")
			.trim()
			.ifBlank { text }
		addMessage(answer, fromUser = false)
		history += ChatMessage("assistant", answer)
		if (action != null) {
			executeAction(action)
		}
	}

	// --- Vision ---

	private fun requestScreen() {
		if (busy) return
		if (ScreenCaptureService.isReady()) {
			captureAndAsk()
		} else {
			activity.requestScreenCapture(this)
		}
	}

	fun onScreenCaptureResult(resultCode: Int, data: Intent?) {
		if (resultCode != android.app.Activity.RESULT_OK || data == null) {
			addMessage(activity.getString(R.string.assistant_capture_failed), fromUser = false)
			return
		}
		ScreenCaptureService.start(activity, resultCode, data)
		activity.lifecycleScope.launch {
			delay(700)
			captureAndAsk()
		}
	}

	private fun captureAndAsk() {
		val bitmap = ScreenCaptureService.instance?.capture()
		if (bitmap == null) {
			addMessage(activity.getString(R.string.assistant_capture_failed), fromUser = false)
			return
		}
		val question = binding.input.text?.toString()?.trim().orEmpty()
			.ifBlank { activity.getString(R.string.assistant_screen_default_prompt) }
		binding.input.text?.clear()
		addMessage(question, fromUser = true)
		val typing = addMessage(activity.getString(R.string.assistant_capturing), fromUser = false, temporary = true)
		busy = true
		binding.buttonSend.isEnabled = false
		activity.lifecycleScope.launch {
			val jpeg = compress(bitmap)
			bitmap.recycle()
			val result = aiRepository.getVisionCompletion(
				prompt = question,
				imageBase64 = jpeg,
				history = history.toList(),
				system = SYSTEM_PROMPT,
			)
			binding.messages.removeView(typing)
			busy = false
			binding.buttonSend.isEnabled = true
			result.onSuccess(::handleAnswer)
				.onFailure {
					addMessage(
						activity.getString(R.string.assistant_vision_failed, it.message ?: it.toString()),
						fromUser = false,
					)
				}
		}
	}

	private fun compress(bitmap: Bitmap): String {
		val max = 1280
		val scale = minOf(1f, max.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
		val scaled = if (scale < 1f) {
			Bitmap.createScaledBitmap(
				bitmap,
				(bitmap.width * scale).toInt().coerceAtLeast(1),
				(bitmap.height * scale).toInt().coerceAtLeast(1),
				true,
			)
		} else {
			bitmap
		}
		val out = ByteArrayOutputStream()
		scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
		if (scaled !== bitmap) {
			scaled.recycle()
		}
		return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
	}

	// --- App actions ---

	private fun executeAction(json: String) {
		try {
			val obj = JSONObject(json)
			when (obj.optString("action")) {
				"set_theme" -> setTheme(obj.optString("value", "dark"))
				"set_contrast" -> setContrast(obj.optDouble("value", 0.0).toFloat())
				"open_settings" -> {
					activity.router.openSettings()
					dismiss()
				}

				"backup" -> activity.requestBackup()
				"close" -> dismiss()
			}
		} catch (_: Exception) {
			// A malformed action line must never crash the chat.
		}
	}

	private fun toggleTheme() {
		val night = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
			Configuration.UI_MODE_NIGHT_YES
		setTheme(if (night) "light" else "dark")
	}

	private fun setTheme(value: String) {
		val mode = when (value) {
			"light" -> AppCompatDelegate.MODE_NIGHT_NO
			"dark" -> AppCompatDelegate.MODE_NIGHT_YES
			else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
		}
		settings.setTheme(mode)
		AppCompatDelegate.setDefaultNightMode(mode)
		toast(R.string.assistant_theme_changed)
	}

	private fun bumpContrast() {
		val current = settings.readerColorFilter ?: ReaderColorFilter(0f, 0f, false, false, false)
		setContrast((current.contrast + 0.2f).coerceAtMost(1f))
	}

	private fun setContrast(value: Float) {
		val current = settings.readerColorFilter ?: ReaderColorFilter(0f, 0f, false, false, false)
		settings.readerColorFilter = current.copy(contrast = value.coerceIn(-0.5f, 1f))
		toast(R.string.assistant_contrast_changed)
	}

	// --- UI helpers ---

	private fun addMessage(text: String, fromUser: Boolean, temporary: Boolean = false): TextView {
		val view = TextView(activity).apply {
			this.text = text
			setTextIsSelectable(!temporary)
			setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
			setTextColor(
				themeColor(
					if (fromUser) {
						com.google.android.material.R.attr.colorOnPrimaryContainer
					} else {
						com.google.android.material.R.attr.colorOnSurface
					},
				),
			)
			val pad = dp(12)
			setPadding(pad, dp(9), pad, dp(9))
			setBackgroundResource(
				if (fromUser) R.drawable.bg_assistant_message_user else R.drawable.bg_assistant_message_model,
			)
			maxWidth = (activity.resources.displayMetrics.widthPixels * 0.78f).toInt()
		}
		val params = LinearLayout.LayoutParams(
			LinearLayout.LayoutParams.WRAP_CONTENT,
			LinearLayout.LayoutParams.WRAP_CONTENT,
		).apply {
			gravity = if (fromUser) Gravity.END else Gravity.START
			topMargin = dp(6)
		}
		binding.messages.addView(view, params)
		binding.scroll.post { binding.scroll.fullScroll(View.FOCUS_DOWN) }
		return view
	}

	private fun themeColor(attr: Int): Int {
		val value = TypedValue()
		activity.theme.resolveAttribute(attr, value, true)
		return value.data
	}

	private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

	private fun toast(resId: Int) {
		Toast.makeText(activity, resId, Toast.LENGTH_SHORT).show()
	}

	private companion object {
		const val SYSTEM_PROMPT =
			"Tu es Yomiko, l'assistant de l'application de lecture de mangas Yomiko. " +
				"Réponds en français, de façon chaleureuse et concise. " +
				"Tu peux exécuter des actions dans l'application. Pour cela, ajoute exactement une ligne JSON :\n" +
				"{\"action\":\"set_theme\",\"value\":\"dark\"} (light, dark ou system)\n" +
				"{\"action\":\"set_contrast\",\"value\":0.4} (entre -0.5 et 1.0)\n" +
				"{\"action\":\"open_settings\"}\n" +
				"{\"action\":\"backup\"}\n" +
				"{\"action\":\"close\"}\n" +
				"N'inclus la ligne JSON que si l'utilisateur demande cette action. " +
				"Si l'utilisateur te montre son écran, décris ce que tu vois et aide-le concrètement."
	}
}
