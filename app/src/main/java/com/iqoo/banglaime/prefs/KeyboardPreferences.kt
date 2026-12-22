package com.iqoo.banglaime.prefs

import android.content.Context
import android.content.SharedPreferences

class KeyboardPreferences(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    var isBanglaMode: Boolean
        get() = prefs.getBoolean(KEY_IS_BANGLA_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_IS_BANGLA_MODE, value).apply()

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

    var showNumberRow: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NUMBER_ROW, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_NUMBER_ROW, value).apply()

    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, THEME_SYSTEM) ?: THEME_SYSTEM
        set(value) {
            val normalized = if (value in VALID_THEMES) value else THEME_SYSTEM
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
        get() = prefs.getString(KEY_STT_PROVIDER, PROVIDER_ANDROID) ?: PROVIDER_ANDROID
        set(value) {
            val normalized = if (value in VALID_PROVIDERS) value else PROVIDER_ANDROID
            prefs.edit().putString(KEY_STT_PROVIDER, normalized).apply()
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

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        const val PREFS_NAME = "iqoo_bangla_ime_prefs"

        const val KEY_IS_BANGLA_MODE = "is_bangla_mode"
        const val KEY_PORTRAIT_HEIGHT_DP = "portrait_height_dp"
        const val KEY_LANDSCAPE_HEIGHT_DP = "landscape_height_dp"
        const val KEY_SHOW_NUMBER_ROW = "show_number_row"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_CLIPBOARD_TTL_MINUTES = "clipboard_ttl_minutes"
        const val KEY_STT_PROVIDER = "stt_provider"
        const val KEY_STT_API_KEY = "stt_api_key"
        const val KEY_WHISPER_ENDPOINT = "whisper_endpoint"
        const val KEY_WHISPER_MODEL = "whisper_model"
        const val KEY_PREFER_BUILT_IN_MIC = "prefer_built_in_mic"

        const val DEFAULT_PORTRAIT_HEIGHT_DP = 292
        const val MIN_PORTRAIT_HEIGHT_DP = 220
        const val MAX_PORTRAIT_HEIGHT_DP = 380

        const val DEFAULT_LANDSCAPE_HEIGHT_DP = 204
        const val MIN_LANDSCAPE_HEIGHT_DP = 160
        const val MAX_LANDSCAPE_HEIGHT_DP = 280

        // Default 6.5 hours (390 minutes) within the 6-7 hour unpinned TTL window
        const val DEFAULT_CLIPBOARD_TTL_MINUTES = 390
        const val MIN_CLIPBOARD_TTL_MINUTES = 15
        const val MAX_CLIPBOARD_TTL_MINUTES = 10080

        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
        const val THEME_AMOLED = "amoled"
        val VALID_THEMES = setOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK, THEME_AMOLED)

        const val PROVIDER_ANDROID = "android"
        const val PROVIDER_WHISPER = "whisper"
        const val PROVIDER_GOOGLE_STT = "google_stt"
        val VALID_PROVIDERS = setOf(PROVIDER_ANDROID, PROVIDER_WHISPER, PROVIDER_GOOGLE_STT)

        const val DEFAULT_WHISPER_ENDPOINT = "https://api.openai.com/v1/audio/transcriptions"
        const val DEFAULT_WHISPER_MODEL = "whisper-1"
    }
}
