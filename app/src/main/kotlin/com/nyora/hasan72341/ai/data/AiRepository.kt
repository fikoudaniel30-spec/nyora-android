package com.nyora.hasan72341.ai.data

import com.nyora.hasan72341.core.network.BaseHttpClient
import com.nyora.hasan72341.core.prefs.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.nyora.hasan72341.tachiyomi.network.await
import com.nyora.hasan72341.mihon.parsers.util.runCatchingCancellable
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiRepository @Inject constructor(
	private val settings: AppSettings,
	@BaseHttpClient private val okHttp: OkHttpClient,
) {
	private val json = Json {
		ignoreUnknownKeys = true
		explicitNulls = false
	}

	suspend fun getCompletion(messages: List<ChatMessage>, useJsonMode: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val requestBody = ChatRequest(
				model = settings.aiModel,
				messages = messages,
				response_format = if (useJsonMode) ResponseFormat("json_object") else null
			)

			val endpoint = settings.aiEndpoint.removeSuffix("/")
			val request = Request.Builder()
				.url("$endpoint/chat/completions")
				.header("Authorization", "Bearer ${settings.aiApiKey}")
				.post(json.encodeToString(requestBody).toRequestBody("application/json".toMediaType()))
				.build()

			val response = okHttp.newCall(request).await()
			if (!response.isSuccessful) {
				throw IOException("Unexpected response code: ${response.code} ${response.message}")
			}
			val body = response.body?.string() ?: throw IOException("Empty response")
			val chatResponse = json.decodeFromString<ChatResponse>(body)
			chatResponse.choices.firstOrNull()?.message?.content ?: throw IOException("No completion found")
		}
	}

	/**
	 * Sends a screenshot to a vision-capable model. Any OpenAI-compatible
	 * endpoint that accepts `image_url` parts works (GPT-4o, Gemini,
	 * OpenRouter vision models, local vLLM/Ollama vision models).
	 */
	suspend fun getVisionCompletion(
		prompt: String,
		imageBase64: String,
		history: List<ChatMessage> = emptyList(),
		system: String? = null,
	): Result<String> = withContext(Dispatchers.IO) {
		runCatchingCancellable {
			val content = buildList {
				if (prompt.isNotBlank()) {
					add(VisionPart(type = "text", text = prompt))
				}
				add(
					VisionPart(
						type = "image_url",
						imageUrl = VisionImageUrl("data:image/jpeg;base64,$imageBase64"),
					),
				)
			}
			val messages = buildList {
				if (!system.isNullOrBlank()) {
					add(VisionMessage("system", listOf(VisionPart(type = "text", text = system))))
				}
				history.forEach { message ->
					add(VisionMessage(message.role, listOf(VisionPart(type = "text", text = message.content))))
				}
				add(VisionMessage("user", content))
			}
			val requestBody = VisionRequest(model = settings.aiModel, messages = messages)
			val endpoint = settings.aiEndpoint.removeSuffix("/")
			val request = Request.Builder()
				.url("$endpoint/chat/completions")
				.header("Authorization", "Bearer ${settings.aiApiKey}")
				.post(json.encodeToString(requestBody).toRequestBody("application/json".toMediaType()))
				.build()
			val response = okHttp.newCall(request).await()
			if (!response.isSuccessful) {
				throw IOException("Unexpected response code: ${response.code} ${response.message}")
			}
			val body = response.body?.string() ?: throw IOException("Empty response")
			val chatResponse = json.decodeFromString<ChatResponse>(body)
			chatResponse.choices.firstOrNull()?.message?.content ?: throw IOException("No completion found")
		}
	}
}
