package com.nyora.hasan72341.ai

import com.nyora.hasan72341.ai.data.AiRepository
import com.nyora.hasan72341.ai.data.ChatMessage
import com.nyora.hasan72341.core.prefs.AppSettings
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-level AI actions exposed by Yomiko's reader.
 *
 * All calls go through [AiRepository], so they work with any OpenAI-compatible
 * endpoint (OpenAI, OpenRouter, Gemini's OpenAI-compatible API, Ollama, LM Studio,
 * vLLM, Groq, ...). The chapter context comes from [MangaTranslator], which keeps
 * the OCR'd and translated dialogue blocks in memory.
 */
@Singleton
class AiAssistant @Inject constructor(
	private val aiRepository: AiRepository,
	private val translator: MangaTranslator,
	private val settings: AppSettings,
) {

	private fun chapterContext(chapterId: Long): String {
		return translator.getChapterDialogues(chapterId).joinToString("\n") { block ->
			"${block.id}: ${block.original} => ${block.mt_draft}"
		}
	}

	private fun pageContext(chapterId: Long, pageIndex: Int): String {
		return translator.getChapterDialogues(chapterId)
			.filter { it.id.startsWith("p${pageIndex}_") }
			.joinToString("\n") { block ->
				"${block.id}: ${block.original} => ${block.mt_draft}"
			}
	}

	suspend fun summarizeChapter(chapterId: Long): Result<String> = runCatching {
		val context = chapterContext(chapterId)
		require(context.isNotBlank()) { NO_CONTEXT }
		aiRepository.getCompletion(
			listOf(
				ChatMessage("system", SYSTEM_PROMPT),
				ChatMessage(
					"user",
					"Summarize this manga chapter in ${settings.aiTargetLang}. " +
						"Cover the plot, the characters, the tone, and the cliffhanger. " +
						"Be concise but useful.\n\n$context",
				),
			),
		).getOrThrow()
	}

	suspend fun explainPage(chapterId: Long, pageIndex: Int): Result<String> = runCatching {
		val context = pageContext(chapterId, pageIndex)
		require(context.isNotBlank()) { NO_CONTEXT }
		aiRepository.getCompletion(
			listOf(
				ChatMessage("system", SYSTEM_PROMPT),
				ChatMessage(
					"user",
					"Explain this manga page in ${settings.aiTargetLang}. " +
						"Describe what happens, who speaks, the emotional tone, and any " +
						"cultural or visual reference the reader might miss.\n\n$context",
				),
			),
		).getOrThrow()
	}

	suspend fun chat(
		chapterId: Long,
		question: String,
		history: List<ChatMessage>,
	): Result<String> = runCatching {
		val context = chapterContext(chapterId)
		val messages = buildList {
			add(ChatMessage("system", SYSTEM_PROMPT))
			if (context.isNotBlank()) {
				add(ChatMessage("system", "Chapter context:\n$context"))
			}
			addAll(history)
			add(ChatMessage("user", question))
		}
		aiRepository.getCompletion(messages).getOrThrow()
	}

	private companion object {
		const val NO_CONTEXT =
			"No text detected yet. Translate a page first so the AI has context."

		const val SYSTEM_PROMPT =
			"You are Yomiko, a precise and enthusiastic manga, manhwa and comic reading " +
				"companion. Answer in the language the user asks for. Never invent plot " +
				"points that are not in the provided context; if the context is " +
				"insufficient, say so clearly."
	}
}
