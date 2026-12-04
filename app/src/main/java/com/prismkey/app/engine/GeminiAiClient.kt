package com.prismkey.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiAiClient {

    suspend fun translate(text: String, enToMm: Boolean, apiKey: String): Result<String> {
        if (apiKey.isBlank()) {
            return Result.failure(Exception("API Key မထည့်ရသေးပါ (PrismKey App တွင် ထည့်ပါ)"))
        }
        val direction = if (enToMm) "English to natural Burmese (Unicode)" else "Burmese to natural English"
        val prompt = "Translate the following text from $direction. Return ONLY the translated text without quotes or explanations:\n$text"
        return callGemini(prompt, apiKey)
    }

    suspend fun rewrite(text: String, style: String, apiKey: String): Result<String> {
        if (apiKey.isBlank()) {
            return Result.failure(Exception("API Key မထည့်ရသေးပါ (PrismKey App တွင် ထည့်ပါ)"))
        }
        val prompt = "Rewrite the following text in a $style tone (keep the same language: if Burmese reply in Burmese Unicode, if English reply in English). Return ONLY the rewritten text:\n$text"
        return callGemini(prompt, apiKey)
    }

    private suspend fun callGemini(prompt: String, apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connectTimeout = 10000
                readTimeout = 15000
                doOutput = true
            }

            val payload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }

            if (code !in 200..299) {
                return@withContext Result.failure(Exception("API Error ($code)"))
            }

            val json = JSONObject(responseText)
            val resultText = json
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()

            Result.success(resultText)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
