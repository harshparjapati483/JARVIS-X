package com.jarvisx.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class AIClient {
    private val http = OkHttpClient.Builder()
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun respond(apiKey: String, request: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val body = request.toString().toRequestBody("application/json".toMediaType())
        val httpRequest = Request.Builder()
            .url("https://api.openai.com/v1/responses")
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()
        http.newCall(httpRequest).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    JSONObject(payload).optJSONObject("error")?.optString("message")
                }.getOrNull()
                throw IOException(message?.takeIf(String::isNotBlank) ?: "OpenAI request failed (${response.code}).")
            }
            JSONObject(payload)
        }
    }

    fun extractText(response: JSONObject): String {
        val output = response.optJSONArray("output") ?: JSONArray()
        return buildString {
            for (index in 0 until output.length()) {
                val item = output.optJSONObject(index) ?: continue
                if (item.optString("type") != "message") continue
                val content = item.optJSONArray("content") ?: continue
                for (partIndex in 0 until content.length()) {
                    val part = content.optJSONObject(partIndex) ?: continue
                    if (part.optString("type") == "output_text") {
                        append(part.optString("text"))
                    }
                }
            }
        }.trim()
    }

    fun functionCalls(response: JSONObject): List<JSONObject> {
        val output = response.optJSONArray("output") ?: return emptyList()
        return (0 until output.length()).mapNotNull { output.optJSONObject(it) }
            .filter { it.optString("type") == "function_call" }
    }
}
