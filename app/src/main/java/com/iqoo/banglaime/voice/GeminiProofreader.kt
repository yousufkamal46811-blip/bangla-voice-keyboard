package com.iqoo.banglaime.voice

import com.iqoo.banglaime.prefs.KeyboardPreferences
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object GeminiProofreader {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 16_000
    private const val TEST_CONNECT_TIMEOUT_MS = 10_000
    private const val TEST_READ_TIMEOUT_MS = 15_000
    private const val DEFAULT_MAX_OUTPUT_TOKENS = 4096
    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    data class GeminiResponse(
        val text: String,
        val modelUsed: String,
    )

    class GeminiApiException(
        val httpCode: Int?,
        val shortReason: String,
        val detailMessage: String,
    ) : IllegalStateException(detailMessage)

    private val COMMON_STT_FIXES: List<Pair<Regex, String>> = listOf(
        Regex("\\s+([।,?!;:])") to "$1",
        Regex("য\u09BC") to "য়",
        Regex("ড\u09BC") to "ড়",
        Regex("ঢ\u09BC") to "ঢ়",
        Regex("(?<=\\S)\\s{2,}(?=\\S)") to " ",
        Regex("কর\\s+ছেন") to "করছেন",
        Regex("কর\\s+ছি") to "করছি",
        Regex("কর\\s+তে") to "করতে",
        Regex("হ\\s+য়েছে") to "হয়েছে",
        Regex("হ\\s+চ্ছে") to "হচ্ছে",
        Regex("যা\\s+চ্ছি") to "যাচ্ছি",
        Regex("যা\\s+চ্ছে") to "যাচ্ছে",
        Regex("বল\\s+ছেন") to "বলছেন",
        Regex("দি\\s+য়েছে") to "দিয়েছে",
        Regex("নি\\s+য়ে") to "নিয়ে",
        Regex("পা\\s+রব") to "পারব",
    )

    fun normalizeBanglaVoiceText(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""
        for ((pattern, replacement) in COMMON_STT_FIXES) {
            text = pattern.replace(text, replacement)
        }
        return text.trim()
    }

    suspend fun proofread(text: String, prefs: KeyboardPreferences): Result<String> {
        val cleanedInput = normalizeBanglaVoiceText(text)
        if (cleanedInput.isEmpty()) {
            return Result.success("")
        }
        val apiKey = KeyboardPreferences.sanitizeGeminiApiKey(prefs.geminiApiKey)
        if (apiKey.isEmpty()) {
            return Result.failure(
                GeminiApiException(
                    httpCode = null,
                    shortReason = "API Key নেই",
                    detailMessage = "Gemini API key is not configured",
                ),
            )
        }

        val prompt = buildString {
            append("You are an expert Bangla and English proofreader for a mobile keyboard. ")
            append("Fix ONLY spelling mistakes, Bangla juktoborno errors, colloquial phonetic typos, and punctuation. ")
            append("Keep the exact original meaning, language mix, and tone. ")
            append("Do NOT translate, do NOT add explanations, do NOT wrap in quotes or markdown. ")
            append("Output ONLY the corrected text.\n\n")
            append("Input:\n")
            append(cleanedInput)
        }

        val parts = JSONArray().put(JSONObject().apply { put("text", prompt) })

        return withContext(Dispatchers.IO) {
            runCatching {
                val result = callGenerateContentWithFallback(
                    preferredModel = prefs.geminiModel,
                    apiKey = apiKey,
                    parts = parts,
                    connectTimeoutMs = CONNECT_TIMEOUT_MS,
                    readTimeoutMs = READ_TIMEOUT_MS,
                )
                if (result.modelUsed != prefs.geminiModel) {
                    prefs.geminiModel = result.modelUsed
                }
                result.text
            }
        }
    }

    suspend fun testApiConnection(
        apiKeyRaw: String,
        preferredModelRaw: String,
    ): Result<String> {
        val apiKey = KeyboardPreferences.sanitizeGeminiApiKey(apiKeyRaw)
        if (apiKey.isEmpty()) {
            return Result.failure(
                GeminiApiException(
                    httpCode = null,
                    shortReason = "API Key খালি",
                    detailMessage = "Gemini API Key খালি আছে। আগে একটি সঠিক API Key দিন।",
                ),
            )
        }
        val parts = JSONArray().put(
            JSONObject().apply {
                put("text", "Reply with ONLY the word OK.")
            },
        )
        return withContext(Dispatchers.IO) {
            runCatching {
                val res = callGenerateContentWithFallback(
                    preferredModel = preferredModelRaw,
                    apiKey = apiKey,
                    parts = parts,
                    connectTimeoutMs = TEST_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = TEST_READ_TIMEOUT_MS,
                )
                res.modelUsed
            }
        }
    }

    internal fun callGenerateContentWithFallback(
        preferredModel: String,
        apiKey: String,
        parts: JSONArray,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxOutputTokens: Int = DEFAULT_MAX_OUTPUT_TOKENS,
    ): GeminiResponse {
        val cleanKey = KeyboardPreferences.sanitizeGeminiApiKey(apiKey)
        if (cleanKey.isEmpty()) {
            throw GeminiApiException(
                httpCode = null,
                shortReason = "API Key নেই",
                detailMessage = "Gemini API key missing",
            )
        }

        val modelsToTry = KeyboardPreferences.fallbackGeminiModels(preferredModel)
        var lastError: GeminiApiException? = null

        for (model in modelsToTry) {
            try {
                val responseBody = executeSingleModelRequest(
                    model = model,
                    apiKey = cleanKey,
                    parts = parts,
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    maxOutputTokens = maxOutputTokens,
                )
                val parsedText = extractCandidateTextOrThrow(responseBody)
                return GeminiResponse(text = parsedText, modelUsed = model)
            } catch (e: GeminiApiException) {
                lastError = e
                // Fail fast on invalid/unauthorized key or offline network
                if (e.httpCode == 401 || e.httpCode == 403 || e.shortReason == "নেটওয়ার্ক নেই") {
                    throw e
                }
                // On 404/400/429/5xx/empty model response, try the next fallback model
            }
        }

        throw lastError ?: GeminiApiException(
            httpCode = null,
            shortReason = "Gemini ব্যর্থ",
            detailMessage = "All Gemini fallback models failed",
        )
    }

    private fun executeSingleModelRequest(
        model: String,
        apiKey: String,
        parts: JSONArray,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxOutputTokens: Int = DEFAULT_MAX_OUTPUT_TOKENS,
    ): String {
        val cleanModel = KeyboardPreferences.sanitizeGeminiModel(model)
        val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
        val endpoint = "$GEMINI_BASE_URL/$cleanModel:generateContent?key=$encodedKey"

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            useCaches = false
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        val genConfig = JSONObject().apply {
            put("temperature", 0.1)
            put("maxOutputTokens", maxOutputTokens)
        }

        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    },
                ),
            )
            put("generationConfig", genConfig)
        }

        try {
            connection.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                val apiMsg = extractApiErrorMessage(body)
                val short = when (code) {
                    400 -> "HTTP 400"
                    401, 403 -> "HTTP $code (Key ত্রুটি)"
                    404 -> "HTTP 404 (মডেল নেই)"
                    429 -> "HTTP 429 (লিমিট শেষ)"
                    else -> "HTTP $code"
                }
                val detail = if (apiMsg.isNotBlank()) "HTTP $code ($cleanModel): $apiMsg" else "HTTP $code ($cleanModel)"
                throw GeminiApiException(httpCode = code, shortReason = short, detailMessage = detail)
            }
            return body
        } catch (e: GeminiApiException) {
            throw e
        } catch (_: SocketTimeoutException) {
            throw GeminiApiException(
                httpCode = null,
                shortReason = "Timeout",
                detailMessage = "Request timed out ($cleanModel)",
            )
        } catch (_: UnknownHostException) {
            throw GeminiApiException(
                httpCode = null,
                shortReason = "নেটওয়ার্ক নেই",
                detailMessage = "No internet connection",
            )
        } catch (e: Exception) {
            val msg = e.localizedMessage?.take(60).orEmpty()
            throw GeminiApiException(
                httpCode = null,
                shortReason = "সংযোগ ত্রুটি",
                detailMessage = if (msg.isNotBlank()) msg else "Network error",
            )
        } finally {
            connection.disconnect()
        }
    }

    internal fun extractCandidateText(jsonBody: String): String {
        return runCatching { extractCandidateTextOrThrow(jsonBody) }.getOrDefault("")
    }

    internal fun extractCandidateTextOrThrow(jsonBody: String): String {
        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            throw GeminiApiException(
                httpCode = null,
                shortReason = "ভুল JSON",
                detailMessage = "Invalid JSON response from Gemini",
            )
        }

        val apiErr = extractApiErrorMessage(jsonBody)
        if (apiErr.isNotBlank()) {
            throw GeminiApiException(
                httpCode = null,
                shortReason = apiErr.take(28),
                detailMessage = apiErr,
            )
        }

        val candidates = root.optJSONArray("candidates")
        val first = candidates?.optJSONObject(0)
        val parts = first?.optJSONObject("content")?.optJSONArray("parts")

        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val partText = part.optString("text", "")
                if (partText.isNotEmpty()) sb.append(partText)
            }
        }

        val cleaned = sb.toString()
            .trim()
            .removePrefix("\"")
            .removeSuffix("\"")
            .trim()

        if (cleaned.isNotEmpty()) return cleaned

        val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason", "").orEmpty()
        val finishReason = first?.optString("finishReason", "").orEmpty()
        val diagnostic = when {
            blockReason.isNotBlank() -> "Blocked: $blockReason"
            finishReason.isNotBlank() && finishReason != "STOP" -> "Empty ($finishReason)"
            else -> "খালি উত্তর"
        }
        throw GeminiApiException(
            httpCode = null,
            shortReason = diagnostic,
            detailMessage = "Gemini returned empty text: $diagnostic",
        )
    }

    private fun extractApiErrorMessage(jsonBody: String): String {
        if (jsonBody.isBlank()) return ""
        return runCatching {
            val errObj = JSONObject(jsonBody).optJSONObject("error") ?: return@runCatching ""
            errObj.optString("message", "").trim()
        }.getOrDefault("")
    }

    internal fun formatShortUiError(error: Throwable?): String {
        return when (error) {
            is GeminiApiException -> "⚠️ ${error.shortReason}"
            is SocketTimeoutException -> "⚠️ Timeout"
            is UnknownHostException -> "⚠️ নেটওয়ার্ক নেই"
            else -> {
                val msg = error?.localizedMessage?.trim().orEmpty()
                if (msg.isNotEmpty()) "⚠️ ${msg.take(32)}" else "⚠️ AI ত্রুটি"
            }
        }
    }
}
