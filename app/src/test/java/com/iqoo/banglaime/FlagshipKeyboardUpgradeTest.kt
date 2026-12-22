package com.iqoo.banglaime

import com.iqoo.banglaime.ime.KeyAction
import com.iqoo.banglaime.ime.KeyLayer
import com.iqoo.banglaime.ime.KeyboardLayoutBuilder
import com.iqoo.banglaime.ime.KeyboardLayouts
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.voice.GeminiProofreader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlagshipKeyboardUpgradeTest {

    @Test
    fun probhatLayoutHasExactRowCountsAndLongPressHints() {
        val rows = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_BANGLA_DIRECT,
            keyLayer = KeyLayer.LETTERS,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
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
    fun avroAndEnglishHaveEditingShortcutsAndDigitLongPress() {
        val avroRows = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_AVRO,
            keyLayer = KeyLayer.LETTERS,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
        )
        assertEquals("১", avroRows[0].keys[0].longPressText) // q -> ১
        assertEquals(KeyAction.EDIT_SELECT_ALL, avroRows[1].keys[0].longPressAction) // a -> Select All
        assertEquals(KeyAction.EDIT_UNDO, avroRows[2].keys[1].longPressAction) // z -> Undo
        assertEquals(KeyAction.EDIT_CUT, avroRows[2].keys[2].longPressAction) // x -> Cut
        assertEquals(KeyAction.EDIT_COPY, avroRows[2].keys[3].longPressAction) // c -> Copy
        assertEquals(KeyAction.EDIT_PASTE, avroRows[2].keys[4].longPressAction) // v -> Paste
        assertEquals("◀  অভ্র  ▶", avroRows[3].keys.first { it.isSpacebar }.primaryLabel)

        val enRows = KeyboardLayoutBuilder.buildRows(
            typingMode = KeyboardPreferences.MODE_ENGLISH,
            keyLayer = KeyLayer.LETTERS,
            isShifted = false,
            isCapsLocked = false,
            showNumberRow = false,
            actionLabel = "↵",
        )
        assertEquals("1", enRows[0].keys[0].longPressText) // q -> 1
        assertEquals(KeyAction.EDIT_PASTE, enRows[2].keys[4].longPressAction) // v -> Paste
        assertEquals("◀  English  ▶", enRows[3].keys.first { it.isSpacebar }.primaryLabel)
    }

    @Test
    fun voiceTextNormalizerFixesBanglaPunctuationAndArtifacts() {
        val normalized = GeminiProofreader.normalizeBanglaVoiceText("আমি   বাড়ি যা চ্ছি ।")
        assertEquals("আমি বাড়ি যাচ্ছি।", normalized)
    }

    @Test
    fun providerNormalizationHandlesUppercaseWhisper() {
        assertEquals(KeyboardPreferences.PROVIDER_WHISPER, KeyboardPreferences.normalizeProvider("WHISPER"))
        assertEquals(KeyboardPreferences.PROVIDER_WHISPER, KeyboardPreferences.normalizeProvider("whisper"))
        assertEquals(KeyboardPreferences.PROVIDER_ANDROID, KeyboardPreferences.normalizeProvider("ANDROID"))
        assertEquals(KeyboardPreferences.PROVIDER_GOOGLE_STT, KeyboardPreferences.normalizeProvider("GOOGLE_STT"))
        assertTrue(KeyboardLayouts.PROBHAT_ROW_1.size == 12)
    }
}
