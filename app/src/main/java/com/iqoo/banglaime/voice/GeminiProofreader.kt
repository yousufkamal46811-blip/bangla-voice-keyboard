package com.iqoo.banglaime.voice

import com.iqoo.banglaime.prefs.KeyboardPreferences
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object GeminiProofreader {

    private const val TIMEOUT_MS = 4_000
    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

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
        val apiKey = prefs.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return Result.failure(IllegalStateException("Gemini API key is not configured"))
        }
        val model = prefs.geminiModel.trim().ifEmpty { KeyboardPreferences.DEFAULT_GEMINI_MODEL }

        return withContext(Dispatchers.IO) {
            runCatching {
                val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
                val endpoint = "$GEMINI_BASE_URL/$model:generateContent?key=$encodedKey"
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    doInput = true
                    useCaches = false
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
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

                val payload = JSONObject().apply {
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().apply {
                                put("role", "user")
                                put(
                                    "parts",
                                    JSONArray().put(
                                        JSONObject().apply { put("text", prompt) },
                                    ),
                                )
                            },
                        ),
                    )
                    put(
                        "generationConfig",
                        JSONObject().apply {
                            put("temperature", 0.1)
                            put("maxOutputTokens", 512)
                        },
                    )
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
                        throw IllegalStateException("Gemini HTTP $code")
                    }

                    val parsed = extractCandidateText(body)
                    if (parsed.isBlank()) cleanedInput else parsed
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    internal fun extractCandidateText(jsonBody: String): String {
        val root = JSONObject(jsonBody)
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val partText = parts.optJSONObject(i)?.optString("text", "").orEmpty()
            if (partText.isNotEmpty()) sb.append(partText)
        }
        return sb.toString()
            .trim()
            .removePrefix("\"")
            .removeSuffix("\"")
            .trim()
    }
}
