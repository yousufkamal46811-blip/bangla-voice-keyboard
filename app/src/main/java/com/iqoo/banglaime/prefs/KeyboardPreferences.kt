package com.iqoo.banglaime.prefs

import android.content.Context
import android.content.SharedPreferences

class KeyboardPreferences(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    init {
        // Permanently purge any legacy key-sound and old haptic preference keys so defaults apply cleanly
        if (prefs.contains(LEGACY_KEY_SOUND_ENABLED) ||
            prefs.contains(LEGACY_KEY_SOUND_ENABLED_V2) ||
            prefs.contains(LEGACY_KEY_HAPTIC_ENABLED)
        ) {
            prefs.edit()
                .remove(LEGACY_KEY_SOUND_ENABLED)
                .remove(LEGACY_KEY_SOUND_ENABLED_V2)
                .remove(LEGACY_KEY_HAPTIC_ENABLED)
                .apply()
        }
    }

    var typingMode: String
        get() {
            val saved = prefs.getString(KEY_TYPING_MODE, null)
            if (saved != null && saved in VALID_TYPING_MODES) return saved
            return if (prefs.getBoolean(KEY_IS_BANGLA_MODE, true)) MODE_AVRO else MODE_ENGLISH
        }
        set(value) {
            val normalized = if (value in VALID_TYPING_MODES) value else MODE_AVRO
            prefs.edit()
                .putString(KEY_TYPING_MODE, normalized)
                .putBoolean(KEY_IS_BANGLA_MODE, normalized != MODE_ENGLISH)
                .apply()
        }

    var isBanglaMode: Boolean
        get() = typingMode != MODE_ENGLISH
        set(value) {
            val targetMode = if (value) {
                if (typingMode == MODE_BANGLA_DIRECT) MODE_BANGLA_DIRECT else MODE_AVRO
            } else {
                MODE_ENGLISH
            }
            prefs.edit()
                .putString(KEY_TYPING_MODE, targetMode)
                .putBoolean(KEY_IS_BANGLA_MODE, value)
                .apply()
        }

    fun cycleTypingMode(forward: Boolean = true): String {
        val idx = TYPING_MODE_ORDER.indexOf(typingMode).coerceAtLeast(0)
        val nextIdx = if (forward) {
            (idx + 1) % TYPING_MODE_ORDER.size
        } else {
            (idx - 1 + TYPING_MODE_ORDER.size) % TYPING_MODE_ORDER.size
        }
        val next = TYPING_MODE_ORDER[nextIdx]
        typingMode = next
        return next
    }

    var spacebarSwipeAction: String
        get() = SWIPE_MODE_SWITCH
        set(value) {
            // Spacebar horizontal swipe is dedicated exclusively to language/mode switching
            prefs.edit().putString(KEY_SPACEBAR_SWIPE_ACTION, SWIPE_MODE_SWITCH).apply()
        }

    var portraitHeightDp: Int
        get() = prefs.getInt(KEY_PORTRAIT_HEIGHT_DP, DEFAULT_PORTRAIT_HEIGHT_DP)
            .coerceIn(MIN_PORTRAIT_HEIGHT_DP, MAX_PORTRAIT_HEIGHT_DP)
        set(value) = prefs.edit()
            .putInt(
                KEY_PORTRAIT_HEIGHT_DP,
                value.coerceIn(MIN_PORTRAIT_HEIGHT_DP, MAX_PORTRAIT_HEIGHT_DP),
            )
            .apply()

    var landscapeHeightDp: Int
        get() = prefs.getInt(KEY_LANDSCAPE_HEIGHT_DP, DEFAULT_LANDSCAPE_HEIGHT_DP)
            .coerceIn(MIN_LANDSCAPE_HEIGHT_DP, MAX_LANDSCAPE_HEIGHT_DP)
        set(value) = prefs.edit()
            .putInt(
                KEY_LANDSCAPE_HEIGHT_DP,
                value.coerceIn(MIN_LANDSCAPE_HEIGHT_DP, MAX_LANDSCAPE_HEIGHT_DP),
            )
            .apply()

    var keyboardWidthPercent: Int
        get() = prefs.getInt(KEY_WIDTH_PERCENT, DEFAULT_WIDTH_PERCENT)
            .coerceIn(MIN_WIDTH_PERCENT, MAX_WIDTH_PERCENT)
        set(value) = prefs.edit()
            .putInt(KEY_WIDTH_PERCENT, value.coerceIn(MIN_WIDTH_PERCENT, MAX_WIDTH_PERCENT))
            .apply()

    var keyboardAlignment: String
        get() = prefs.getString(KEY_ALIGNMENT, ALIGN_CENTER)
            ?.takeIf { it in VALID_ALIGNMENTS } ?: ALIGN_CENTER
        set(value) {
            val normalized = if (value in VALID_ALIGNMENTS) value else ALIGN_CENTER
            prefs.edit().putString(KEY_ALIGNMENT, normalized).apply()
        }

    var bottomOffsetDp: Int
        get() = prefs.getInt(KEY_BOTTOM_OFFSET_DP, DEFAULT_BOTTOM_OFFSET_DP)
            .coerceIn(MIN_BOTTOM_OFFSET_DP, MAX_BOTTOM_OFFSET_DP)
        set(value) = prefs.edit()
            .putInt(KEY_BOTTOM_OFFSET_DP, value.coerceIn(MIN_BOTTOM_OFFSET_DP, MAX_BOTTOM_OFFSET_DP))
            .apply()

    var keyFontScalePercent: Int
        get() = prefs.getInt(KEY_FONT_SCALE_PERCENT, DEFAULT_FONT_SCALE_PERCENT)
            .coerceIn(MIN_FONT_SCALE_PERCENT, MAX_FONT_SCALE_PERCENT)
        set(value) = prefs.edit()
            .putInt(KEY_FONT_SCALE_PERCENT, value.coerceIn(MIN_FONT_SCALE_PERCENT, MAX_FONT_SCALE_PERCENT))
            .apply()

    var boldKeyLabels: Boolean
        get() = prefs.getBoolean(KEY_BOLD_LABELS, false)
        set(value) = prefs.edit().putBoolean(KEY_BOLD_LABELS, value).apply()

    var showNumberRow: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NUMBER_ROW, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_NUMBER_ROW, value).apply()

    var hapticFeedbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, value).apply()

    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, THEME_DARK) ?: THEME_DARK
        set(value) {
            val normalized = if (value in VALID_THEMES) value else THEME_DARK
            prefs.edit().putString(KEY_THEME_MODE, normalized).apply()
        }

    var clipboardTtlMinutes: Int
        get() = prefs.getInt(KEY_CLIPBOARD_TTL_MINUTES, DEFAULT_CLIPBOARD_TTL_MINUTES)
            .coerceIn(MIN_CLIPBOARD_TTL_MINUTES, MAX_CLIPBOARD_TTL_MINUTES)
        set(value) = prefs.edit()
            .putInt(
                KEY_CLIPBOARD_TTL_MINUTES,
                value.coerceIn(MIN_CLIPBOARD_TTL_MINUTES, MAX_CLIPBOARD_TTL_MINUTES),
            )
            .apply()

    var sttProvider: String
        get() {
            val saved = prefs.getString(KEY_STT_PROVIDER, null)
            if (saved != null) return normalizeProvider(saved)
            return if (geminiApiKey.isNotBlank()) PROVIDER_GEMINI else PROVIDER_WHISPER
        }
        set(value) {
            prefs.edit().putString(KEY_STT_PROVIDER, normalizeProvider(value)).apply()
        }

    var sttApiKey: String
        get() = prefs.getString(KEY_STT_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_STT_API_KEY, value.trim()).apply()

    var whisperEndpoint: String
        get() = prefs.getString(KEY_WHISPER_ENDPOINT, DEFAULT_WHISPER_ENDPOINT)
            ?: DEFAULT_WHISPER_ENDPOINT
        set(value) {
            val cleaned = value.trim().ifEmpty { DEFAULT_WHISPER_ENDPOINT }
            prefs.edit().putString(KEY_WHISPER_ENDPOINT, cleaned).apply()
        }

    var whisperModel: String
        get() = prefs.getString(KEY_WHISPER_MODEL, DEFAULT_WHISPER_MODEL) ?: DEFAULT_WHISPER_MODEL
        set(value) {
            val cleaned = value.trim().ifEmpty { DEFAULT_WHISPER_MODEL }
            prefs.edit().putString(KEY_WHISPER_MODEL, cleaned).apply()
        }

    var preferBuiltInMic: Boolean
        get() = prefs.getBoolean(KEY_PREFER_BUILT_IN_MIC, true)
        set(value) = prefs.edit().putBoolean(KEY_PREFER_BUILT_IN_MIC, value).apply()

    var geminiApiKey: String
        get() = sanitizeGeminiApiKey(prefs.getString(KEY_GEMINI_API_KEY, "") ?: "")
        set(value) = prefs.edit().putString(KEY_GEMINI_API_KEY, sanitizeGeminiApiKey(value)).apply()

    var geminiModel: String
        get() = sanitizeGeminiModel(prefs.getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL) ?: DEFAULT_GEMINI_MODEL)
        set(value) {
            val cleaned = sanitizeGeminiModel(value)
            prefs.edit().putString(KEY_GEMINI_MODEL, cleaned).apply()
        }

    var autoProofreadVoice: Boolean
        get() = prefs.getBoolean(KEY_AUTO_PROOFREAD_VOICE, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_PROOFREAD_VOICE, value).apply()

    var voiceAutoStopSeconds: Int
        get() = prefs.getInt(KEY_VOICE_AUTO_STOP_SECONDS, DEFAULT_VOICE_AUTO_STOP_SECONDS)
            .coerceIn(MIN_VOICE_AUTO_STOP_SECONDS, MAX_VOICE_AUTO_STOP_SECONDS)
        set(value) = prefs.edit()
            .putInt(
                KEY_VOICE_AUTO_STOP_SECONDS,
                value.coerceIn(MIN_VOICE_AUTO_STOP_SECONDS, MAX_VOICE_AUTO_STOP_SECONDS),
            )
            .apply()

    fun getRecentEmojis(): List<String> {
        val raw = prefs.getString(KEY_RECENT_EMOJIS, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("\u001F").filter { it.isNotBlank() }
    }

    fun recordRecentEmoji(emoji: String) {
        if (emoji.isBlank()) return
        val updated = buildList {
            add(emoji)
            getRecentEmojis().forEach { existing ->
                if (existing != emoji && size < MAX_RECENT_EMOJIS) {
                    add(existing)
                }
            }
        }
        prefs.edit().putString(KEY_RECENT_EMOJIS, updated.joinToString("\u001F")).apply()
    }

    fun resetLayoutDefaults() {
        prefs.edit()
            .putInt(KEY_PORTRAIT_HEIGHT_DP, DEFAULT_PORTRAIT_HEIGHT_DP)
            .putInt(KEY_LANDSCAPE_HEIGHT_DP, DEFAULT_LANDSCAPE_HEIGHT_DP)
            .putInt(KEY_WIDTH_PERCENT, DEFAULT_WIDTH_PERCENT)
            .putString(KEY_ALIGNMENT, ALIGN_CENTER)
            .putInt(KEY_BOTTOM_OFFSET_DP, DEFAULT_BOTTOM_OFFSET_DP)
            .putInt(KEY_FONT_SCALE_PERCENT, DEFAULT_FONT_SCALE_PERCENT)
            .putBoolean(KEY_BOLD_LABELS, false)
            .putBoolean(KEY_SHOW_NUMBER_ROW, false)
            .putBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, false)
            .remove(LEGACY_KEY_SOUND_ENABLED)
            .remove(LEGACY_KEY_SOUND_ENABLED_V2)
            .remove(LEGACY_KEY_HAPTIC_ENABLED)
            .putString(KEY_THEME_MODE, THEME_DARK)
            .putString(KEY_SPACEBAR_SWIPE_ACTION, SWIPE_MODE_SWITCH)
            .putBoolean(KEY_AUTO_PROOFREAD_VOICE, true)
            .putInt(KEY_VOICE_AUTO_STOP_SECONDS, DEFAULT_VOICE_AUTO_STOP_SECONDS)
            .apply()
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        const val PREFS_NAME = "iqoo_bangla_ime_prefs"

        const val KEY_TYPING_MODE = "typing_mode"
        const val KEY_IS_BANGLA_MODE = "is_bangla_mode"
        const val KEY_SPACEBAR_SWIPE_ACTION = "spacebar_swipe_action"
        const val KEY_PORTRAIT_HEIGHT_DP = "portrait_height_dp"
        const val KEY_LANDSCAPE_HEIGHT_DP = "landscape_height_dp"
        const val KEY_WIDTH_PERCENT = "keyboard_width_percent"
        const val KEY_ALIGNMENT = "keyboard_alignment"
        const val KEY_BOTTOM_OFFSET_DP = "bottom_offset_dp"
        const val KEY_FONT_SCALE_PERCENT = "key_font_scale_percent"
        const val KEY_BOLD_LABELS = "bold_key_labels"
        const val KEY_SHOW_NUMBER_ROW = "show_number_row"
        const val KEY_HAPTIC_FEEDBACK_ENABLED = "key_haptic_enabled_v3"
        private const val LEGACY_KEY_HAPTIC_ENABLED = "haptic_feedback_enabled"
        private const val LEGACY_KEY_SOUND_ENABLED = "key_sound_enabled"
        private const val LEGACY_KEY_SOUND_ENABLED_V2 = "key_sound_enabled_v2"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_CLIPBOARD_TTL_MINUTES = "clipboard_ttl_minutes"
        const val KEY_STT_PROVIDER = "stt_provider"
        const val KEY_STT_API_KEY = "stt_api_key"
        const val KEY_WHISPER_ENDPOINT = "whisper_endpoint"
        const val KEY_WHISPER_MODEL = "whisper_model"
        const val KEY_PREFER_BUILT_IN_MIC = "prefer_built_in_mic"
        const val KEY_GEMINI_API_KEY = "gemini_api_key"
        const val KEY_GEMINI_MODEL = "gemini_model"
        const val KEY_AUTO_PROOFREAD_VOICE = "auto_proofread_voice"
        const val KEY_VOICE_AUTO_STOP_SECONDS = "voice_auto_stop_seconds"
        const val KEY_RECENT_EMOJIS = "recent_emojis"

        const val MODE_AVRO = "AVRO"
        const val MODE_BANGLA_DIRECT = "BANGLA_DIRECT"
        const val MODE_ENGLISH = "ENGLISH"
        val TYPING_MODE_ORDER = listOf(MODE_AVRO, MODE_BANGLA_DIRECT, MODE_ENGLISH)
        val VALID_TYPING_MODES = TYPING_MODE_ORDER.toSet()

        const val SWIPE_MODE_SWITCH = "MODE_SWITCH"
        const val SWIPE_CURSOR_SLIDE = "CURSOR_SLIDE"
        val VALID_SWIPE_ACTIONS = setOf(SWIPE_MODE_SWITCH, SWIPE_CURSOR_SLIDE)

        const val ALIGN_LEFT = "LEFT"
        const val ALIGN_CENTER = "CENTER"
        const val ALIGN_RIGHT = "RIGHT"
        val VALID_ALIGNMENTS = setOf(ALIGN_LEFT, ALIGN_CENTER, ALIGN_RIGHT)

        const val DEFAULT_PORTRAIT_HEIGHT_DP = 252
        const val MIN_PORTRAIT_HEIGHT_DP = 185
        const val MAX_PORTRAIT_HEIGHT_DP = 340

        const val DEFAULT_LANDSCAPE_HEIGHT_DP = 176
        const val MIN_LANDSCAPE_HEIGHT_DP = 130
        const val MAX_LANDSCAPE_HEIGHT_DP = 240

        const val DEFAULT_WIDTH_PERCENT = 100
        const val MIN_WIDTH_PERCENT = 75
        const val MAX_WIDTH_PERCENT = 100

        const val DEFAULT_BOTTOM_OFFSET_DP = 0
        const val MIN_BOTTOM_OFFSET_DP = 0
        const val MAX_BOTTOM_OFFSET_DP = 56

        const val DEFAULT_FONT_SCALE_PERCENT = 100
        const val MIN_FONT_SCALE_PERCENT = 80
        const val MAX_FONT_SCALE_PERCENT = 145

        // Default 6.5 hours (390 minutes = 23_400_000 ms) unpinned TTL
        const val DEFAULT_CLIPBOARD_TTL_MINUTES = 390
        const val DEFAULT_CLIPBOARD_TTL_MS = 23_400_000L
        const val MIN_CLIPBOARD_TTL_MINUTES = 15
        const val MAX_CLIPBOARD_TTL_MINUTES = 10080

        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
        const val THEME_AMOLED = "amoled"
        val VALID_THEMES = setOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK, THEME_AMOLED)

        const val PROVIDER_GEMINI = "GEMINI"
        const val PROVIDER_ANDROID = "android"
        const val PROVIDER_WHISPER = "whisper"
        const val PROVIDER_GOOGLE_STT = "google_stt"
        val VALID_PROVIDERS = setOf(PROVIDER_GEMINI, PROVIDER_ANDROID, PROVIDER_WHISPER, PROVIDER_GOOGLE_STT)

        const val DEFAULT_WHISPER_ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
        const val DEFAULT_WHISPER_MODEL = "whisper-large-v3"
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

        const val DEFAULT_VOICE_AUTO_STOP_SECONDS = 18
        const val VOICE_AUTO_STOP_HANDS_FREE_SECONDS = 6
        const val MIN_VOICE_AUTO_STOP_SECONDS = 6
        const val MAX_VOICE_AUTO_STOP_SECONDS = 60

        private val WHITESPACE_REGEX = Regex("\\s+")
        private const val MAX_RECENT_EMOJIS = 24

        fun sanitizeGeminiApiKey(raw: String): String =
            raw.replace(WHITESPACE_REGEX, "")

        fun sanitizeGeminiModel(raw: String): String =
            raw.replace(WHITESPACE_REGEX, "")
                .removePrefix("models/")
                .removePrefix("/")
                .ifEmpty { DEFAULT_GEMINI_MODEL }

        fun fallbackGeminiModels(preferredModel: String): List<String> {
            val cleanModel = sanitizeGeminiModel(preferredModel)
            return listOf(
                cleanModel,
                "gemini-3.5-flash-lite",
                "gemini-2.5-flash-lite",
                "gemini-flash-latest",
            ).distinct()
        }

        fun normalizeProvider(value: String): String {
            return when (value.trim().lowercase()) {
                "gemini", "gemini_audio" -> PROVIDER_GEMINI
                "whisper", "groq", "openai" -> PROVIDER_WHISPER
                "google_stt", "google" -> PROVIDER_GOOGLE_STT
                "android", "system" -> PROVIDER_ANDROID
                else -> PROVIDER_WHISPER
            }
        }
    }
}
