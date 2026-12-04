package com.nyora.hasan72341.ai.data

import com.nyora.hasan72341.core.network.BaseHttpClient
import com.nyora.hasan72341.core.prefs.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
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
			val model = settings.aiModel
			val response = postCompletion(model, messages, useJsonMode)
			val body = response.body?.string()
			if (!response.isSuccessful) {
				throw IOException(
					"HTTP ${response.code}: ${body?.take(300).orEmpty()} " +
						"(endpoint: ${completionUrl()}, model: $model)",
				)
			}
			if (body.isNullOrBlank()) {
				throw IOException("Empty response")
			}
			val chatResponse = json.decodeFromString<ChatResponse>(body)
			chatResponse.choices.firstOrNull()?.message?.content ?: throw IOException("No completion found")
		}
	}

	/** The chat-completions URL, tolerating a base URL or a full URL pasted by the user. */
	private fun completionUrl(): String {
		val base = settings.aiEndpoint.trim().trimEnd('/')
		return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
	}

	/** The API root, for /models. */
	fun modelsUrl(): String {
		val base = settings.aiEndpoint.trim().trimEnd('/')
			.removeSuffix("/chat/completions")
		return if (base.endsWith("/models")) base else "$base/models"
	}

	/** The models advertised by the configured endpoint, for the settings picker. */
	suspend fun fetchModels(): List<String> = runCatching {
		val request = Request.Builder()
			.url(modelsUrl())
			.header("Authorization", "Bearer ${settings.aiApiKey}")
			.get()
			.build()
		val response = okHttp.newCall(request).await()
		if (!response.isSuccessful) {
			return@runCatching emptyList()
		}
		val body = response.body?.string() ?: return@runCatching emptyList()
		val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: return@runCatching emptyList()
		data.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.content }
	}.getOrDefault(emptyList())

	private suspend fun postCompletion(
		model: String,
		messages: List<ChatMessage>,
		useJsonMode: Boolean,
	): Response {
		val requestBody = ChatRequest(
			model = model,
			messages = messages,
			response_format = if (useJsonMode) ResponseFormat("json_object") else null,
		)
		val request = Request.Builder()
			.url(completionUrl())
			.header("Authorization", "Bearer ${settings.aiApiKey}")
			.post(json.encodeToString(requestBody).toRequestBody("application/json".toMediaType()))
			.build()
		return okHttp.newCall(request).await()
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
