package com.nyora.hasan72341.ai.engine

import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OcrProvider @Inject constructor() {
	private val jaRec = TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
	private val zhRec = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
	private val koRec = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
	private val enRec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

	/**
	 * Runs OCR with a Latin-first strategy. Running all four ML Kit recognizers at
	 * once is expensive and, on an English/French page, the Japanese recognizer can
	 * win with a single stray CJK glyph (the old scoring added a 5x CJK bonus).
	 *
	 * Latin is used whenever it finds meaningful text. CJK recognizers are only
	 * started when the user explicitly targets Japanese/Chinese/Korean, or when
	 * the Latin pass found almost nothing (a raw manga page).
	 */
	suspend fun runEnsembleOcr(
		image: InputImage,
		preferredLanguage: String = "AUTO",
	): TextResult = coroutineScope {
		val preferred = preferredLanguage.lowercase()
		val cjkPreferred = preferred in CJK_LANGUAGES

		if (!cjkPreferred) {
			val latin = runCatching { enRec.process(image).await() }.getOrNull()
			val latinText = latin?.text.orEmpty()
			if (latinText.count { !it.isWhitespace() } >= MIN_LATIN_CHARS) {
				return@coroutineScope TextResult(
					blocks = latin!!.textBlocks
						.map { it.toMangaBlock() }
						.filter { it.text.trim().length > 1 },
					language = "en",
				)
			}
		}

		val results = listOf(
			async { runCatching { jaRec.process(image).await() } },
			async { runCatching { zhRec.process(image).await() } },
			async { runCatching { koRec.process(image).await() } },
			async { runCatching { enRec.process(image).await() } },
		).mapNotNull { it.await().getOrNull() }

		if (results.isEmpty()) {
			return@coroutineScope TextResult(emptyList(), "en")
		}

		val best = results.maxByOrNull { calculateTextScore(it.text) } ?: results.first()
		TextResult(
			blocks = best.textBlocks
				.map { it.toMangaBlock() }
				.filter { it.text.trim().length > 1 },
			language = detectScript(best.text),
		)
	}

	private fun calculateTextScore(text: String): Int {
		if (text.isBlank()) return 0
		val nonWhitespace = text.count { !it.isWhitespace() }
		val cjkCount = text.count { it.isCjk() }
		val latinCount = text.count { it.isLetter() && !it.isCjk() }
		val cjkRatio = cjkCount.toFloat() / nonWhitespace.coerceAtLeast(1)
		val latinRatio = latinCount.toFloat() / nonWhitespace.coerceAtLeast(1)
		return (nonWhitespace * (1f + cjkRatio * 1.5f + latinRatio * 0.35f)).toInt()
	}

	private fun Char.isCjk(): Boolean {
		return code in 0x4E00..0x9FFF || code in 0x3040..0x30FF || code in 0xAC00..0xD7AF
	}

	private fun detectScript(text: String): String {
		return when {
			text.any { it.code in 0xAC00..0xD7AF } -> "ko"
			text.any { it.code in 0x3040..0x30FF } -> "ja"
			text.any { it.code in 0x4E00..0x9FFF } -> "zh"
			else -> "en"
		}
	}

	private fun Text.TextBlock.toMangaBlock() = MangaBlock(
		text = text,
		boundingBox = boundingBox ?: Rect(),
		cornerPoints = cornerPoints?.toList() ?: emptyList(),
	)

	data class TextResult(val blocks: List<MangaBlock>, val language: String)

	data class MangaBlock(
		val text: String,
		val boundingBox: Rect,
		val cornerPoints: List<android.graphics.Point>,
	)

	private companion object {
		const val MIN_LATIN_CHARS = 8

		val CJK_LANGUAGES = setOf(
			"japanese", "ja",
			"chinese", "zh", "chinese simplified", "chinese traditional",
			"korean", "ko",
		)
	}
}
