package com.nyora.hasan72341.reader.ui

import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.nyora.hasan72341.ai.data.ChatMessage
import com.nyora.hasan72341.databinding.SheetAiAssistantBinding
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Reader-side AI companion: summarize the chapter, explain the current page,
 * chat about the story, and read the answer aloud.
 */
class AiAssistantSheet(
	private val activity: ReaderActivity,
	private val viewModel: ReaderViewModel,
) : BottomSheetDialog(activity) {

	private val binding = SheetAiAssistantBinding.inflate(LayoutInflater.from(activity))
	private val history = mutableListOf<ChatMessage>()
	private var tts: TextToSpeech? = null
	private var lastAnswer: String = ""

	init {
		setContentView(binding.root)
		binding.buttonSummarize.setOnClickListener {
			runAction { viewModel.summarizeCurrentChapter() }
		}
		binding.buttonExplain.setOnClickListener {
			runAction { viewModel.explainCurrentPage() }
		}
		binding.buttonSend.setOnClickListener { sendQuestion() }
		binding.buttonSpeak.setOnClickListener { speak(lastAnswer) }
		setOnDismissListener {
			tts?.stop()
			tts?.shutdown()
			tts = null
		}
	}

	private fun runAction(action: suspend () -> Result<String>) {
		binding.progress.isVisible = true
		binding.output.text = ""
		activity.lifecycleScope.launch {
			val result = action()
			binding.progress.isVisible = false
			result.onSuccess { text ->
				lastAnswer = text
				binding.output.text = text
			}.onFailure { error ->
				binding.output.text = error.message ?: error.toString()
			}
		}
	}

	private fun sendQuestion() {
		val question = binding.input.text?.toString()?.trim().orEmpty()
		if (question.isEmpty()) {
			return
		}
		binding.input.text?.clear()
		binding.progress.isVisible = true
		val previous = history.toList()
		history += ChatMessage("user", question)
		activity.lifecycleScope.launch {
			val result = viewModel.askAi(question, previous)
			binding.progress.isVisible = false
			result.onSuccess { text ->
				lastAnswer = text
				history += ChatMessage("assistant", text)
				binding.output.text = text
			}.onFailure { error ->
				binding.output.text = error.message ?: error.toString()
			}
		}
	}

	private fun speak(text: String) {
		if (text.isBlank()) {
			return
		}
		if (tts == null) {
			tts = TextToSpeech(activity) { status ->
				if (status == TextToSpeech.SUCCESS) {
					tts?.language = Locale.getDefault()
					tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yomiko-ai")
				}
			}
		} else {
			tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yomiko-ai")
		}
	}
}
