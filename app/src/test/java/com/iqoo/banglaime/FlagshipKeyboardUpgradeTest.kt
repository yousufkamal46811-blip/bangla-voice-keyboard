package com.iqoo.banglaime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import com.iqoo.banglaime.clipboard.ClipboardRepository
import com.iqoo.banglaime.ime.ImeService
import com.iqoo.banglaime.ime.KeyAction
import com.iqoo.banglaime.ime.KeyGridTouchView
import com.iqoo.banglaime.ime.KeyLayer
import com.iqoo.banglaime.ime.KeyboardLayoutBuilder
import com.iqoo.banglaime.ime.KeyboardLayouts
import com.iqoo.banglaime.phonetic.AvroSmartDictionary
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prediction.SmartSuggestionEngine
import com.iqoo.banglaime.prediction.SuggestionLexicon
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.ui.EmojiPanelView
import com.iqoo.banglaime.ui.StickerSender
import com.iqoo.banglaime.voice.GeminiProofreader
import com.iqoo.banglaime.voice.VoiceTypingController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlagshipKeyboardUpgradeTest {

    @Test
    fun smartAvroTransliteratesExactTargetSentenceAndSuffixes() {
        val sentence = BanglaPhoneticEngine.transliterate("amar kache takar kono kichu nai")
        assertEquals("আমার কাছে টাকার কোনো কিছু নাই", sentence)

        // Suffix stemmer & verb endings
        assertEquals("টাকার", BanglaPhoneticEngine.transliterate("takar"))
        assertEquals("মানুষের", BanglaPhoneticEngine.transliterate("manusher"))
        assertEquals("বাড়িটা", BanglaPhoneticEngine.transliterate("barita"))
        assertEquals("করছি", BanglaPhoneticEngine.transliterate("korchi"))
        assertEquals("বলছে", BanglaPhoneticEngine.transliterate("bolche"))
        assertEquals("গেছিল", BanglaPhoneticEngine.transliterate("gechilo"))

        // Slot 1 smart, Slot 2 literal, Slot 3 English raw
        val suggestions = BanglaPhoneticEngine.suggest("kache")
        assertEquals("কাছে", suggestions[0])
        assertTrue(suggestions.contains("kache"))
        assertTrue(AvroSmartDictionary.size() >= 150)
    }

    @Test
    fun probhatLayoutHasExactRowCountsAndLongPressHints() {
        val rows = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_BANGLA_DIRECT,
            keyLayer = KeyLayer.LETTERS,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
            banglaDigitsActive = true,
        )
        assertEquals(4, rows.size)
        assertEquals(12, rows[0].keys.size)
        assertEquals(9, rows[1].keys.size)
        assertEquals(11, rows[2].keys.size) // Shift + 9 Probhat keys + Backspace
        assertEquals("দ", rows[0].keys[0].primaryLabel)
        assertEquals("ধ", rows[0].keys[0].longPressText)
        assertEquals("া", rows[1].keys[0].primaryLabel)
        assertEquals("অ", rows[1].keys[0].longPressText)
        assertEquals("য়", rows[2].keys[1].primaryLabel)
        assertEquals("্য", rows[2].keys[1].longPressText)
        assertEquals("◄ বাংলা ►", rows[3].keys.first { it.isSpacebar }.primaryLabel)
    }

    @Test
    fun editingShortcutsWorkCaseInsensitivelyWhenShiftedAndEnterLongPressForcesNewline() {
        val shiftedAvroRows = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_AVRO,
            keyLayer = KeyLayer.LETTERS,
            isShifted = true,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "➤",
            banglaDigitsActive = true,
        )
        assertEquals("১", shiftedAvroRows[0].keys[0].longPressText) // Q -> ১
        assertEquals(KeyAction.EDIT_SELECT_ALL, shiftedAvroRows[1].keys[0].longPressAction) // A
        assertEquals(KeyAction.EDIT_UNDO, shiftedAvroRows[2].keys[1].longPressAction) // Z
        assertEquals(KeyAction.EDIT_CUT, shiftedAvroRows[2].keys[2].longPressAction) // X
        assertEquals(KeyAction.EDIT_COPY, shiftedAvroRows[2].keys[3].longPressAction) // C
        assertEquals(KeyAction.EDIT_PASTE, shiftedAvroRows[2].keys[4].longPressAction) // V

        val enterKey = shiftedAvroRows[3].keys.last()
        assertEquals(KeyAction.ENTER, enterKey.action)
        assertEquals(KeyAction.FORCE_NEWLINE, enterKey.longPressAction)

        val shiftedEnRows = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_ENGLISH,
            keyLayer = KeyLayer.LETTERS,
            isShifted = true,
            isCapsLocked = true,
            showNumberRow = false,
            actionLabel = "✓",
            banglaDigitsActive = false,
        )
        assertEquals("1", shiftedEnRows[0].keys[0].longPressText)
        assertEquals(KeyAction.EDIT_PASTE, shiftedEnRows[2].keys[4].longPressAction)
        assertEquals(KeyAction.FORCE_NEWLINE, shiftedEnRows[3].keys.last().longPressAction)
    }

    @Test
    fun numpadAndTwoPageSymbolsBuildCorrectly() {
        val numpadBangla = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_AVRO,
            keyLayer = KeyLayer.NUMPAD,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
            banglaDigitsActive = true,
        )
        assertEquals(4, numpadBangla.size)
        assertEquals("১", numpadBangla[0].keys[1].primaryLabel)
        assertEquals("০", numpadBangla[3].keys[3].primaryLabel)
        assertEquals(KeyAction.DIGIT_SCRIPT_TOGGLE, numpadBangla[3].keys[1].action)

        val numpadEnglish = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_ENGLISH,
            keyLayer = KeyLayer.NUMPAD,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "✓",
            banglaDigitsActive = false,
        )
        assertEquals("1", numpadEnglish[0].keys[1].primaryLabel)
        assertEquals("0", numpadEnglish[3].keys[3].primaryLabel)

        val sym1 = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_AVRO,
            keyLayer = KeyLayer.SYMBOLS_1,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
            banglaDigitsActive = true,
        )
        assertEquals("৳", sym1[1].keys[2].primaryLabel)
        assertTrue(sym1[3].keys.any { it.action == KeyAction.NUMPAD_OPEN })
        assertTrue(sym1[3].keys.any { it.action == KeyAction.DIGIT_SCRIPT_TOGGLE })
        assertTrue(sym1[2].keys.any { it.action == KeyAction.SYMBOLS_PAGE })

        val sym2 = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_AVRO,
            keyLayer = KeyLayer.SYMBOLS_2,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
            banglaDigitsActive = false,
        )
        assertEquals("~", sym2[0].keys[0].primaryLabel)
        assertEquals("€", sym2[1].keys[1].primaryLabel)
    }

    @Test
    fun geminiProofreaderSkipsThinkingPartsAndNormalizesBangla() {
        val rawJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "internal chain of thought", "thought": true },
                      { "text": "আমি বাড়ি " },
                      { "text": "যাচ্ছি।" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals("আমি বাড়ি যাচ্ছি।", GeminiProofreader.extractCandidateText(rawJson))

        // Verify diagnostic error on blocked/empty response rather than silent blank
        val blockedJson = """{"promptFeedback":{"blockReason":"SAFETY"}}"""
        val blockedError = runCatching { GeminiProofreader.extractCandidateTextOrThrow(blockedJson) }.exceptionOrNull()
        assertTrue(blockedError is GeminiProofreader.GeminiApiException)
        assertTrue((blockedError as GeminiProofreader.GeminiApiException).shortReason.contains("SAFETY"))

        val maxTokenJson = """{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"hmm","thought":true}]}}]}"""
        val maxTokError = runCatching { GeminiProofreader.extractCandidateTextOrThrow(maxTokenJson) }.exceptionOrNull()
        assertTrue(maxTokError is GeminiProofreader.GeminiApiException)
        assertTrue((maxTokError as GeminiProofreader.GeminiApiException).shortReason.contains("MAX_TOKENS"))

        // Verify 2026 Gemini model defaults, sanitization, and fallback order
        assertEquals("gemini-3.5-flash-lite", KeyboardPreferences.DEFAULT_GEMINI_MODEL)
        assertEquals("AIzaTestKey123", KeyboardPreferences.sanitizeGeminiApiKey("  AIzaTest\nKey 123 \r\n"))
        assertEquals("gemini-3.5-flash-lite", KeyboardPreferences.sanitizeGeminiModel("models/gemini-3.5-flash-lite "))
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-flash-latest"),
            KeyboardPreferences.fallbackGeminiModels("models/gemini-2.5-flash"),
        )
        assertEquals(
            listOf("gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-flash-latest"),
            KeyboardPreferences.fallbackGeminiModels("gemini-3.5-flash-lite"),
        )

        val normalized = GeminiProofreader.normalizeBanglaVoiceText("আমি   বাড়ি যা চ্ছি ।")
        assertEquals("আমি বাড়ি যাচ্ছি।", normalized)
    }

    @Test
    fun providerNormalizationAndStickersAreComplete() {
        assertEquals(KeyboardPreferences.PROVIDER_GEMINI, KeyboardPreferences.normalizeProvider("GEMINI"))
        assertEquals(KeyboardPreferences.PROVIDER_GEMINI, KeyboardPreferences.normalizeProvider("gemini"))
        assertEquals(KeyboardPreferences.PROVIDER_WHISPER, KeyboardPreferences.normalizeProvider("WHISPER"))
        assertEquals(KeyboardPreferences.PROVIDER_ANDROID, KeyboardPreferences.normalizeProvider("ANDROID"))
        assertEquals(KeyboardPreferences.PROVIDER_GOOGLE_STT, KeyboardPreferences.normalizeProvider("GOOGLE_STT"))
        assertTrue(KeyboardLayouts.PROBHAT_ROW_1.size == 12)
        assertTrue(StickerSender.STICKERS.size >= 16)
        assertTrue(EmojiPanelView.VIRAL_COMBOS_AND_KAOMOJI.size >= 18)
    }

    @Test
    fun fullSessionUnbrokenWavRulesAndPromptsAreCorrect() {
        // Duration limits & 4G timeouts
        assertEquals(180_000L, VoiceTypingController.MAX_RECORDING_DURATION_MS)
        assertEquals(5_000L, VoiceTypingController.POST_SPEECH_PAUSE_STOP_MS)
        assertEquals(15_000L, VoiceTypingController.NO_SPEECH_INITIAL_TIMEOUT_MS)
        assertEquals(3_200, VoiceTypingController.MIN_VALID_PCM_BYTES)
        assertEquals(15_000, VoiceTypingController.GEMINI_AUDIO_CONNECT_TIMEOUT_MS)
        assertEquals(45_000, VoiceTypingController.GEMINI_AUDIO_READ_TIMEOUT_MS)
        assertEquals(4096, VoiceTypingController.GEMINI_AUDIO_MAX_OUTPUT_TOKENS)

        // Ambient ceiling clamped at 200.0 so soft & normal Bangla speech always refreshes lastSpeechTimeMs
        val clampedAmbient = VoiceTypingController.updateAmbientEstimate(
            currentAmbient = 195.0,
            frameRms = 1_500.0,
            framePeakAbs = 500,
        )
        assertEquals(200.0, clampedAmbient, 0.01)
        assertEquals(270.0, VoiceTypingController.computeSpeechActivityThreshold(200.0), 0.01)
        assertEquals(110.0, VoiceTypingController.computeSpeechActivityThreshold(50.0), 0.01)

        // Speech detection triggers on RMS > max(110, ambient*1.35) OR peak > 600
        assertTrue(VoiceTypingController.isSpeechActiveFrame(frameRms = 115.0, framePeakAbs = 200, ambientRms = 60.0))
        assertTrue(VoiceTypingController.isSpeechActiveFrame(frameRms = 80.0, framePeakAbs = 650, ambientRms = 200.0))

        // Auto-stop conditions
        assertTrue(!VoiceTypingController.shouldAutoStopRecording(hasDetectedSpeech = true, elapsedMs = 20_000L, silenceSinceLastSpeechMs = 4_999L))
        assertTrue(VoiceTypingController.shouldAutoStopRecording(hasDetectedSpeech = true, elapsedMs = 20_000L, silenceSinceLastSpeechMs = 5_000L))
        assertTrue(!VoiceTypingController.shouldAutoStopRecording(hasDetectedSpeech = false, elapsedMs = 14_999L, silenceSinceLastSpeechMs = 14_999L))
        assertTrue(VoiceTypingController.shouldAutoStopRecording(hasDetectedSpeech = false, elapsedMs = 15_000L, silenceSinceLastSpeechMs = 15_000L))
        assertTrue(VoiceTypingController.shouldAutoStopRecording(hasDetectedSpeech = true, elapsedMs = 180_000L, silenceSinceLastSpeechMs = 0L))

        // Live elapsed timer formatting
        assertEquals("🎙️ শুনছি (0:04)... থামাতে ✓ চাপুন", VoiceTypingController.listeningDurationLabel(4_300L, isBangla = true))
        assertEquals("1:05", VoiceTypingController.formatElapsedDuration(65_900L))

        // Exact verbatim Bangla prompt preserved
        assertTrue(VoiceTypingController.BANGLA_VERBATIM_PROMPT.contains("০ সেকেন্ড"))
        assertTrue(VoiceTypingController.BANGLA_VERBATIM_PROMPT.contains("প্রশ্ন থাকলেও সেটির উত্তর দেবে না"))
    }

    @Test
    fun dailyDriverStabilityAndEdgeCasesAreCorrect() {
        // 1. Clipboard 100k limit, 6.5h TTL, and SHA-256 deduplication hash
        assertEquals(100_000, ClipboardRepository.MAX_CLIP_LENGTH)
        assertEquals(23_400_000L, KeyboardPreferences.DEFAULT_CLIPBOARD_TTL_MS)
        assertEquals(390, KeyboardPreferences.DEFAULT_CLIPBOARD_TTL_MINUTES)
        val longA = "a".repeat(50_000) + "1"
        val longB = "a".repeat(50_000) + "2"
        val hashA1 = ClipboardRepository.computeContentHash(longA)
        val hashA2 = ClipboardRepository.computeContentHash(longA)
        val hashB = ClipboardRepository.computeContentHash(longB)
        assertEquals(64, hashA1.length)
        assertEquals(hashA1, hashA2)
        assertNotEquals(hashA1, hashB)

        // 2. Password, Email, URL & Numeric field guards
        assertTrue(ImeService.isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(ImeService.isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(ImeService.isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(ImeService.isPasswordInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(ImeService.isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL))

        assertTrue(ImeService.isEmailOrUrlInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertTrue(ImeService.isEmailOrUrlInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
        assertTrue(ImeService.isEmailOrUrlInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(ImeService.isEmailOrUrlInputType(InputType.TYPE_CLASS_TEXT))

        assertTrue(ImeService.isNumericInputType(InputType.TYPE_CLASS_NUMBER))
        assertTrue(ImeService.isNumericInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertTrue(ImeService.isNumericInputType(InputType.TYPE_CLASS_PHONE))
        assertFalse(ImeService.isNumericInputType(InputType.TYPE_CLASS_TEXT))

        // 3. Avro ghost/duplicate reset on WhatsApp Send & cursor jump
        assertTrue(ImeService.shouldClearComposingOnSelection(0, 0, 0, 5))
        assertTrue(ImeService.shouldClearComposingOnSelection(12, 12, 2, 7))
        assertTrue(ImeService.shouldClearComposingOnSelection(1, 1, 2, 7))
        assertFalse(ImeService.shouldClearComposingOnSelection(5, 5, 2, 7))
        assertTrue(ImeService.shouldClearComposingOnSelection(0, 0, -1, -1))

        // 4. Direct Bangla (Probhat) smart initial vowel conversion for all 10 kars
        val karPairs = listOf(
            "া" to "আ", "ি" to "ই", "ী" to "ঈ", "ু" to "উ", "ূ" to "ঊ",
            "ৃ" to "ঋ", "ে" to "এ", "ৈ" to "ঐ", "ো" to "ও", "ৌ" to "ঔ",
        )
        karPairs.forEach { (kar, vowel) ->
            assertEquals(vowel, ImeService.resolveProbhatInput(kar, null))
            assertEquals(vowel, ImeService.resolveProbhatInput(kar, ' '))
            assertEquals(vowel, ImeService.resolveProbhatInput(kar, '\n'))
            assertEquals(vowel, ImeService.resolveProbhatInput(kar, '।'))
            assertEquals(kar, ImeService.resolveProbhatInput(kar, 'ক'))
        }
        assertEquals("ক", ImeService.resolveProbhatInput("ক", null))

        // 5. Smart voice spacing
        assertEquals("আমি ভালো আছি", ImeService.formatSmartVoiceCommit("আমি ভালো আছি", null))
        assertEquals("আমি ভালো আছি", ImeService.formatSmartVoiceCommit("আমি ভালো আছি", ' '))
        assertEquals(" আমি ভালো আছি", ImeService.formatSmartVoiceCommit("আমি ভালো আছি", '।'))
        assertEquals(" hello", ImeService.formatSmartVoiceCommit("hello", 'a'))

        // 6. Landscape IME total height capped to 46% of screen height
        // screenHeight = 1000px -> max total = 460px, topBar = 100px -> max body = 360px
        assertEquals(360, ImeService.computeLandscapeBodyHeightPx(1000, 500, 100))
        assertEquals(280, ImeService.computeLandscapeBodyHeightPx(1000, 280, 100))
    }

    @Test
    fun consolidatedUpgradeSuggestionsActionKeyAndSilenceAreCorrect() {
        // 1. Lexicon sizes meet 2,500+ Bangla and 2,500+ English requirement
        assertTrue("Expected >=2500 Bangla words, got ${SuggestionLexicon.BANGLA_WORDS.size}", SuggestionLexicon.BANGLA_WORDS.size >= 2500)
        assertTrue("Expected >=2500 English words, got ${SuggestionLexicon.ENGLISH_WORDS.size}", SuggestionLexicon.ENGLISH_WORDS.size >= 2500)

        val engine = SmartSuggestionEngine(context = null)

        // 2. Avro suggestions
        assertTrue(engine.suggestAvro("guru").contains("গুরুত্বপূর্ণ"))
        val proyo = engine.suggestAvro("proyo")
        assertTrue(proyo.contains("প্রয়োজন") && proyo.contains("প্রয়োজনীয়"))
        val somos = engine.suggestAvro("somos")
        assertTrue(somos.contains("সমস্যা") && somos.contains("সমাধান"))
        assertTrue(engine.suggestAvro("kichu").contains("কিছু"))

        // 3. Direct Bangla prefix autocomplete & spell-correction
        assertTrue(engine.suggestBanglaDirect("গুরু").contains("গুরুত্বপূর্ণ"))
        val bnProyo = engine.suggestBanglaDirect("প্রয়ো")
        assertTrue(bnProyo.contains("প্রয়োজন") && bnProyo.contains("প্রয়োজনীয়"))

        val typoPairs = listOf(
            "পরিক্ষা" to "পরীক্ষা",
            "সমধন" to "সমাধান",
            "বিরক্তকর" to "বিরক্তিকর",
            "কিভাবে" to "কীভাবে",
            "ভূল" to "ভুল",
            "ব্যাবহার" to "ব্যবহার",
            "জিনিষ" to "জিনিস",
            "পরিমান" to "পরিমাণ",
            "সটিক" to "সঠিক",
            "জরুরী" to "জরুরি",
        )
        typoPairs.forEach { (typo, expected) ->
            assertEquals("Typo fix failed for $typo", expected, engine.suggestBanglaDirect(typo).first())
        }

        // 4. English prefix autocomplete, Damerau-Levenshtein typo correction & case preservation
        assertTrue(engine.suggestEnglish("imp").contains("important"))
        assertTrue(engine.suggestEnglish("ser").contains("search"))
        assertEquals("problem", engine.suggestEnglish("problm").first())
        assertEquals("search", engine.suggestEnglish("serch").first())
        assertEquals("receive", engine.suggestEnglish("recieve").first())
        assertEquals("account", engine.suggestEnglish("acount").first())
        assertEquals("message", engine.suggestEnglish("mesage").first())
        assertEquals("Problem", engine.suggestEnglish("Problm").first())
        assertEquals("SEARCH", engine.suggestEnglish("SERCH").first())

        // 5. Contextual next-word predictions
        assertEquals(listOf("কি", "চাই", "মনে"), engine.suggestNextWord(KeyboardPreferences.MODE_AVRO, "আমি"))
        assertEquals(listOf("কাছে", "মনে", "জন্য"), engine.suggestNextWord(KeyboardPreferences.MODE_BANGLA_DIRECT, "আমার"))
        assertEquals(listOf("আছেন", "আছো", "করে"), engine.suggestNextWord(KeyboardPreferences.MODE_AVRO, "কেমন"))

        // 6. Exclusive Spacebar horizontal swipe threshold (26dp, 1.2x horizontal dominance)
        assertTrue(KeyGridTouchView.shouldTriggerSpaceModeSwipe(dxPx = 52f, dyPx = 10f, thresholdPx = 52f))
        assertTrue(KeyGridTouchView.shouldTriggerSpaceModeSwipe(dxPx = -60f, dyPx = 20f, thresholdPx = 52f))
        assertFalse(KeyGridTouchView.shouldTriggerSpaceModeSwipe(dxPx = 40f, dyPx = 0f, thresholdPx = 52f))
        assertFalse(KeyGridTouchView.shouldTriggerSpaceModeSwipe(dxPx = 60f, dyPx = 55f, thresholdPx = 52f))

        // 7. Dual-function bottom-right Action Key resolution
        val searchSpec = ImeService.resolveActionKeySpec(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEARCH)
        assertEquals("🔍", searchSpec.label)
        assertEquals(ImeService.Companion.ActionKeyMode.EDITOR_ACTION, searchSpec.mode)

        val goSpec = ImeService.resolveActionKeySpec(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_GO)
        assertEquals("➔", goSpec.label)
        assertEquals(ImeService.Companion.ActionKeyMode.EDITOR_ACTION, goSpec.mode)

        val sendSpec = ImeService.resolveActionKeySpec(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEND)
        assertEquals("➤", sendSpec.label)
        assertEquals(ImeService.Companion.ActionKeyMode.EDITOR_ACTION, sendSpec.mode)

        val doneSpec = ImeService.resolveActionKeySpec(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE)
        assertEquals("✓", doneSpec.label)
        assertEquals(ImeService.Companion.ActionKeyMode.EDITOR_ACTION, doneSpec.mode)

        val webSingleLineSpec = ImeService.resolveActionKeySpec(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            EditorInfo.IME_ACTION_UNSPECIFIED,
        )
        assertEquals("➔", webSingleLineSpec.label)
        assertEquals(ImeService.Companion.ActionKeyMode.ENTER_KEY_EVENT, webSingleLineSpec.mode)

        val multiLineSpec = ImeService.resolveActionKeySpec(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION,
        )
        assertEquals("↵", multiLineSpec.label)
        assertEquals(ImeService.Companion.ActionKeyMode.NEWLINE, multiLineSpec.mode)

        // 8. Spacebar swipe mode & key vibration default OFF under key_haptic_enabled_v3
        val prefs = KeyboardPreferences(ApplicationProvider.getApplicationContext())
        assertEquals("key_haptic_enabled_v3", KeyboardPreferences.KEY_HAPTIC_FEEDBACK_ENABLED)
        assertFalse(prefs.hapticFeedbackEnabled)
        assertEquals(KeyboardPreferences.SWIPE_MODE_SWITCH, prefs.spacebarSwipeAction)
    }
}
