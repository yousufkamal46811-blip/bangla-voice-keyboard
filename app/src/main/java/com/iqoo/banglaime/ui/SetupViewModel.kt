package com.iqoo.banglaime.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iqoo.banglaime.clipboard.ClipboardCleanupWorker
import com.iqoo.banglaime.clipboard.ClipboardDatabase
import com.iqoo.banglaime.clipboard.ClipboardItem
import com.iqoo.banglaime.clipboard.ClipboardRepository
import com.iqoo.banglaime.ime.ImeService
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.voice.GeminiProofreader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SetupUiState(
    val isImeEnabled: Boolean = false,
    val isImeSelected: Boolean = false,
    val hasMicPermission: Boolean = false,
    val typingMode: String = KeyboardPreferences.MODE_AVRO,
    val isBanglaMode: Boolean = true,
    val spacebarSwipeAction: String = KeyboardPreferences.SWIPE_MODE_SWITCH,
    val portraitHeightDp: Int = KeyboardPreferences.DEFAULT_PORTRAIT_HEIGHT_DP,
    val landscapeHeightDp: Int = KeyboardPreferences.DEFAULT_LANDSCAPE_HEIGHT_DP,
    val keyboardWidthPercent: Int = KeyboardPreferences.DEFAULT_WIDTH_PERCENT,
    val keyboardAlignment: String = KeyboardPreferences.ALIGN_CENTER,
    val bottomOffsetDp: Int = KeyboardPreferences.DEFAULT_BOTTOM_OFFSET_DP,
    val keyFontScalePercent: Int = KeyboardPreferences.DEFAULT_FONT_SCALE_PERCENT,
    val boldKeyLabels: Boolean = false,
    val hapticFeedbackEnabled: Boolean = false,
    val showNumberRow: Boolean = false,
    val themeMode: String = KeyboardPreferences.THEME_DARK,
    val clipboardTtlMinutes: Int = KeyboardPreferences.DEFAULT_CLIPBOARD_TTL_MINUTES,
    val sttProvider: String = KeyboardPreferences.PROVIDER_WHISPER,
    val sttApiKey: String = "",
    val whisperEndpoint: String = KeyboardPreferences.DEFAULT_WHISPER_ENDPOINT,
    val whisperModel: String = KeyboardPreferences.DEFAULT_WHISPER_MODEL,
    val preferBuiltInMic: Boolean = true,
    val geminiApiKey: String = "",
    val geminiModel: String = KeyboardPreferences.DEFAULT_GEMINI_MODEL,
    val autoProofreadVoice: Boolean = true,
    val voiceAutoStopSeconds: Int = KeyboardPreferences.DEFAULT_VOICE_AUTO_STOP_SECONDS,
    val isTestingGemini: Boolean = false,
    val geminiTestResult: String? = null,
    val geminiTestSuccess: Boolean? = null,
    val sandboxText: String = "",
    val phoneticInput: String = "ami bangla bhalobashi",
    val phoneticOutput: String = BanglaPhoneticEngine.transliterate("ami bangla bhalobashi"),
    val phoneticSuggestions: List<String> = BanglaPhoneticEngine.suggest("bhalobashi"),
    val statusBanner: String? = null,
)

class SetupViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val prefs = KeyboardPreferences(appContext)
    private val clipboardRepo = ClipboardRepository(
        ClipboardDatabase.getInstance(appContext).clipboardDao(),
    )

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    val clipboardItems: StateFlow<List<ClipboardItem>> = clipboardRepo.observeAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    init {
        ClipboardCleanupWorker.schedulePeriodicCleanup(appContext)
        refreshSystemStatus()
    }

    private fun loadInitialState(): SetupUiState {
        val sample = "ami bangla bhalobashi"
        return SetupUiState(
            typingMode = prefs.typingMode,
            isBanglaMode = prefs.isBanglaMode,
            spacebarSwipeAction = prefs.spacebarSwipeAction,
            portraitHeightDp = prefs.portraitHeightDp,
            landscapeHeightDp = prefs.landscapeHeightDp,
            keyboardWidthPercent = prefs.keyboardWidthPercent,
            keyboardAlignment = prefs.keyboardAlignment,
            bottomOffsetDp = prefs.bottomOffsetDp,
            keyFontScalePercent = prefs.keyFontScalePercent,
            boldKeyLabels = prefs.boldKeyLabels,
            hapticFeedbackEnabled = prefs.hapticFeedbackEnabled,
            showNumberRow = prefs.showNumberRow,
            themeMode = prefs.themeMode,
            clipboardTtlMinutes = prefs.clipboardTtlMinutes,
            sttProvider = prefs.sttProvider,
            sttApiKey = prefs.sttApiKey,
            whisperEndpoint = prefs.whisperEndpoint,
            whisperModel = prefs.whisperModel,
            preferBuiltInMic = prefs.preferBuiltInMic,
            geminiApiKey = prefs.geminiApiKey,
            geminiModel = prefs.geminiModel,
            autoProofreadVoice = prefs.autoProofreadVoice,
            voiceAutoStopSeconds = prefs.voiceAutoStopSeconds,
            phoneticInput = sample,
            phoneticOutput = BanglaPhoneticEngine.transliterate(sample),
            phoneticSuggestions = BanglaPhoneticEngine.suggest(sample.substringAfterLast(' ')),
        )
    }

    fun refreshSystemStatus() {
        val imm = appContext.getSystemService(InputMethodManager::class.java)
        val expectedComponent = ComponentName(appContext, ImeService::class.java)
        val expectedId = expectedComponent.flattenToShortString()
        val expectedFullId = expectedComponent.flattenToString()

        val enabled = imm?.enabledInputMethodList?.any { info ->
            info.packageName == appContext.packageName ||
                info.id == expectedId ||
                info.id == expectedFullId
        } ?: false

        val defaultIme = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
        ).orEmpty()

        val selected = defaultIme == expectedId ||
            defaultIme == expectedFullId ||
            defaultIme.startsWith("${appContext.packageName}/")

        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        _uiState.update {
            it.copy(
                isImeEnabled = enabled,
                isImeSelected = selected,
                hasMicPermission = micGranted,
                typingMode = prefs.typingMode,
                isBanglaMode = prefs.isBanglaMode,
            )
        }
    }

    fun updateSandboxText(text: String) {
        _uiState.update { it.copy(sandboxText = text) }
    }

    fun appendSandboxText(text: String) {
        _uiState.update { it.copy(sandboxText = it.sandboxText + text) }
    }

    fun updatePhoneticInput(input: String) {
        val lastWord = input.trim().substringAfterLast(' ', "")
        _uiState.update {
            it.copy(
                phoneticInput = input,
                phoneticOutput = BanglaPhoneticEngine.transliterate(input),
                phoneticSuggestions = if (lastWord.isNotEmpty()) {
                    BanglaPhoneticEngine.suggest(lastWord)
                } else {
                    emptyList()
                },
            )
        }
    }

    fun setTypingMode(mode: String) {
        prefs.typingMode = mode
        _uiState.update {
            it.copy(
                typingMode = prefs.typingMode,
                isBanglaMode = prefs.isBanglaMode,
            )
        }
    }

    fun setBanglaMode(enabled: Boolean) {
        prefs.isBanglaMode = enabled
        _uiState.update {
            it.copy(
                typingMode = prefs.typingMode,
                isBanglaMode = prefs.isBanglaMode,
            )
        }
    }

    fun setSpacebarSwipeAction(action: String) {
        prefs.spacebarSwipeAction = action
        _uiState.update { it.copy(spacebarSwipeAction = prefs.spacebarSwipeAction) }
    }

    fun setShowNumberRow(show: Boolean) {
        prefs.showNumberRow = show
        _uiState.update { it.copy(showNumberRow = show) }
    }

    fun setBoldKeyLabels(bold: Boolean) {
        prefs.boldKeyLabels = bold
        _uiState.update { it.copy(boldKeyLabels = bold) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        prefs.hapticFeedbackEnabled = enabled
        _uiState.update { it.copy(hapticFeedbackEnabled = enabled) }
    }

    fun setThemeMode(mode: String) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = prefs.themeMode) }
    }

    fun setPortraitHeight(heightDp: Int) {
        prefs.portraitHeightDp = heightDp
        _uiState.update { it.copy(portraitHeightDp = prefs.portraitHeightDp) }
    }

    fun setLandscapeHeight(heightDp: Int) {
        prefs.landscapeHeightDp = heightDp
        _uiState.update { it.copy(landscapeHeightDp = prefs.landscapeHeightDp) }
    }

    fun setKeyboardWidthPercent(percent: Int) {
        prefs.keyboardWidthPercent = percent
        _uiState.update { it.copy(keyboardWidthPercent = prefs.keyboardWidthPercent) }
    }

    fun setKeyboardAlignment(alignment: String) {
        prefs.keyboardAlignment = alignment
        _uiState.update { it.copy(keyboardAlignment = prefs.keyboardAlignment) }
    }

    fun setBottomOffsetDp(offsetDp: Int) {
        prefs.bottomOffsetDp = offsetDp
        _uiState.update { it.copy(bottomOffsetDp = prefs.bottomOffsetDp) }
    }

    fun setKeyFontScalePercent(percent: Int) {
        prefs.keyFontScalePercent = percent
        _uiState.update { it.copy(keyFontScalePercent = prefs.keyFontScalePercent) }
    }

    fun resetLayoutDefaults() {
        prefs.resetLayoutDefaults()
        _uiState.update {
            it.copy(
                portraitHeightDp = prefs.portraitHeightDp,
                landscapeHeightDp = prefs.landscapeHeightDp,
                keyboardWidthPercent = prefs.keyboardWidthPercent,
                keyboardAlignment = prefs.keyboardAlignment,
                bottomOffsetDp = prefs.bottomOffsetDp,
                keyFontScalePercent = prefs.keyFontScalePercent,
                boldKeyLabels = prefs.boldKeyLabels,
                hapticFeedbackEnabled = prefs.hapticFeedbackEnabled,
                showNumberRow = prefs.showNumberRow,
                themeMode = prefs.themeMode,
                spacebarSwipeAction = prefs.spacebarSwipeAction,
                autoProofreadVoice = prefs.autoProofreadVoice,
                voiceAutoStopSeconds = prefs.voiceAutoStopSeconds,
                statusBanner = "Layout reset to Ridmik Charcoal defaults",
            )
        }
    }

    fun setSttProvider(provider: String) {
        prefs.sttProvider = provider
        _uiState.update { it.copy(sttProvider = prefs.sttProvider) }
    }

    fun setPreferBuiltInMic(prefer: Boolean) {
        prefs.preferBuiltInMic = prefer
        _uiState.update { it.copy(preferBuiltInMic = prefer) }
    }

    fun saveWhisperConfig(endpoint: String, model: String, apiKey: String) {
        prefs.whisperEndpoint = endpoint
        prefs.whisperModel = model
        prefs.sttApiKey = apiKey
        _uiState.update {
            it.copy(
                whisperEndpoint = prefs.whisperEndpoint,
                whisperModel = prefs.whisperModel,
                sttApiKey = prefs.sttApiKey,
                statusBanner = "Whisper STT settings saved",
            )
        }
    }

    fun setAutoProofreadVoice(enabled: Boolean) {
        prefs.autoProofreadVoice = enabled
        _uiState.update { it.copy(autoProofreadVoice = enabled) }
    }

    fun setVoiceAutoStopSeconds(seconds: Int) {
        prefs.voiceAutoStopSeconds = seconds
        _uiState.update { it.copy(voiceAutoStopSeconds = prefs.voiceAutoStopSeconds) }
    }

    fun saveGeminiConfig(model: String, apiKey: String) {
        prefs.geminiModel = model
        prefs.geminiApiKey = apiKey
        if (prefs.geminiApiKey.isNotBlank() && prefs.sttApiKey.isBlank()) {
            prefs.sttProvider = KeyboardPreferences.PROVIDER_GEMINI
        }
        _uiState.update {
            it.copy(
                geminiModel = prefs.geminiModel,
                geminiApiKey = prefs.geminiApiKey,
                sttProvider = prefs.sttProvider,
                geminiTestResult = null,
                geminiTestSuccess = null,
                statusBanner = "Gemini Direct Audio & Proofreader settings saved",
            )
        }
    }

    fun testGeminiApi(modelDraft: String, apiKeyDraft: String) {
        val cleanKey = KeyboardPreferences.sanitizeGeminiApiKey(apiKeyDraft).ifEmpty { prefs.geminiApiKey }
        val cleanModel = KeyboardPreferences.sanitizeGeminiModel(modelDraft)
        if (cleanKey.isNotEmpty()) {
            prefs.geminiApiKey = cleanKey
        }
        prefs.geminiModel = cleanModel

        _uiState.update {
            it.copy(
                geminiApiKey = prefs.geminiApiKey,
                geminiModel = prefs.geminiModel,
                isTestingGemini = true,
                geminiTestResult = "⏳ Gemini API পরীক্ষা চলছে...",
                geminiTestSuccess = null,
            )
        }

        viewModelScope.launch {
            val result = GeminiProofreader.testApiConnection(
                apiKeyRaw = cleanKey,
                preferredModelRaw = cleanModel,
            )
            result.fold(
                onSuccess = { workingModel ->
                    prefs.geminiModel = workingModel
                    if (prefs.geminiApiKey.isNotBlank() && prefs.sttApiKey.isBlank()) {
                        prefs.sttProvider = KeyboardPreferences.PROVIDER_GEMINI
                    }
                    _uiState.update {
                        it.copy(
                            geminiModel = workingModel,
                            geminiApiKey = prefs.geminiApiKey,
                            sttProvider = prefs.sttProvider,
                            isTestingGemini = false,
                            geminiTestSuccess = true,
                            geminiTestResult = "✅ সফল! সচল মডেল: $workingModel",
                        )
                    }
                },
                onFailure = { error ->
                    val detail = when (error) {
                        is GeminiProofreader.GeminiApiException -> error.detailMessage
                        else -> error.localizedMessage ?: "Unknown error"
                    }
                    _uiState.update {
                        it.copy(
                            isTestingGemini = false,
                            geminiTestSuccess = false,
                            geminiTestResult = "❌ ব্যর্থ: $detail",
                        )
                    }
                },
            )
        }
    }

    fun setClipboardTtl(minutes: Int) {
        prefs.clipboardTtlMinutes = minutes
        _uiState.update { it.copy(clipboardTtlMinutes = prefs.clipboardTtlMinutes) }
        ClipboardCleanupWorker.runImmediateCleanup(appContext)
    }

    fun addManualClip(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            clipboardRepo.saveClip(text)
        }
        _uiState.update { it.copy(statusBanner = "Saved to clipboard vault") }
    }

    fun captureCurrentClipboard() {
        val cm = appContext.getSystemService(ClipboardManager::class.java) ?: return
        val clip = cm.primaryClip
        if (clip == null) {
            _uiState.update { it.copy(statusBanner = "System clipboard is currently empty") }
            return
        }
        if (ClipboardRepository.isSensitiveClip(clip)) {
            _uiState.update { it.copy(statusBanner = "Skipped sensitive/password clipboard item") }
            return
        }
        val text = ClipboardRepository.extractClipText(appContext, clip)?.trim().orEmpty()
        if (text.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                clipboardRepo.saveClip(text)
            }
            _uiState.update { it.copy(statusBanner = "Imported current system clipboard") }
        } else {
            _uiState.update { it.copy(statusBanner = "System clipboard is currently empty") }
        }
    }

    fun copyClipToSystem(text: String) {
        val cm = appContext.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Bangla Voice Clip", text))
        _uiState.update { it.copy(statusBanner = "Copied to clipboard") }
    }

    fun togglePin(item: ClipboardItem) {
        viewModelScope.launch(Dispatchers.IO) {
            clipboardRepo.updatePinState(item.id, !item.isPinned)
        }
    }

    fun deleteClip(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            clipboardRepo.deleteById(id)
        }
    }

    fun clearUnpinnedClips() {
        viewModelScope.launch(Dispatchers.IO) {
            clipboardRepo.clearAllUnpinned()
        }
        _uiState.update { it.copy(statusBanner = "Cleared unpinned clipboard items") }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }
}
