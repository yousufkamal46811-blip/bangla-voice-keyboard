package com.iqoo.banglaime

import com.iqoo.banglaime.ime.KeyAction
import com.iqoo.banglaime.ime.KeyLayer
import com.iqoo.banglaime.ime.KeyboardLayoutBuilder
import com.iqoo.banglaime.ime.KeyboardLayouts
import com.iqoo.banglaime.phonetic.AvroSmartDictionary
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.ui.EmojiPanelView
import com.iqoo.banglaime.ui.StickerSender
import com.iqoo.banglaime.voice.GeminiProofreader
import com.iqoo.banglaime.voice.VoiceTypingController
import org.junit.Assert.assertEquals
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
        assertEquals("◀  বাংলা  ▶", rows[3].keys.first { it.isSpacebar }.primaryLabel)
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
    fun continuousVoiceCalibrationAndTimeoutDefaultsAreSafe() {
        assertEquals(18, KeyboardPreferences.DEFAULT_VOICE_AUTO_STOP_SECONDS)
        assertEquals(6, KeyboardPreferences.VOICE_AUTO_STOP_HANDS_FREE_SECONDS)
        assertEquals(200L, VoiceTypingController.CALIBRATION_SKIP_MS)
        assertEquals(2_600L, VoiceTypingController.CHUNK_PAUSE_FLUSH_MS)
        assertEquals(26_000L, VoiceTypingController.CHUNK_MAX_SOFT_MS)
        assertEquals(450L, VoiceTypingController.MIN_MANUAL_FLUSH_DURATION_MS)

        // Even under loud ambient noise / vibration spikes, ambient RMS clamps <= 400 and speech > 520 always registers
        val loudRoom = VoiceTypingController.computeSpeechThresholds(1_450.0)
        assertEquals(400.0, loudRoom.ambientRms, 0.01)
        assertTrue(loudRoom.speechThresholdRms <= 520.0)
        assertTrue(521.0 > loudRoom.speechThresholdRms)
        assertTrue(loudRoom.silenceThresholdRms < loudRoom.speechThresholdRms)

        // Quiet room detects soft mid-sentence speech cleanly
        val quietRoom = VoiceTypingController.computeSpeechThresholds(95.0)
        assertEquals(95.0, quietRoom.ambientRms, 0.01)
        assertTrue(quietRoom.speechThresholdRms in 260.0..520.0)
        assertTrue(521.0 > quietRoom.speechThresholdRms)
        assertTrue(quietRoom.silenceThresholdRms < quietRoom.speechThresholdRms)
    }
}
