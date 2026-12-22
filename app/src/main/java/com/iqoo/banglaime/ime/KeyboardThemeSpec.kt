package com.iqoo.banglaime.ime

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import com.iqoo.banglaime.prefs.KeyboardPreferences

data class KeyboardThemeSpec(
    val background: Int,
    val toolbarBackground: Int,
    val keyBackground: Int,
    val keyPressedBackground: Int,
    val keySpecialBackground: Int,
    val keyActionBackground: Int,
    val keyText: Int,
    val keyHintText: Int,
    val keyActionText: Int,
    val accentPrimary: Int,
    val accentFallback: Int,
    val rippleColor: Int,
    val borderColor: Int,
    val previewBackground: Int,
) {
    fun keyDrawable(radiusPx: Float, bgColor: Int = keyBackground, strokePx: Int = 0): Drawable {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(bgColor)
            if (strokePx > 0) {
                setStroke(strokePx, borderColor)
            }
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), shape, null)
    }

    fun insetKeyDrawable(
        radiusPx: Float,
        bgColor: Int,
        insetHorizontalPx: Int,
        insetVerticalPx: Int,
        strokePx: Int = 0,
    ): Drawable {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(bgColor)
            if (strokePx > 0) {
                setStroke(strokePx, borderColor)
            }
        }
        return LayerDrawable(arrayOf(shape)).apply {
            setLayerInset(0, insetHorizontalPx, insetVerticalPx, insetHorizontalPx, insetVerticalPx)
        }
    }

    companion object {
        fun resolve(context: Context, themeMode: String): KeyboardThemeSpec {
            val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            return when (themeMode) {
                KeyboardPreferences.THEME_LIGHT -> light()
                KeyboardPreferences.THEME_DARK -> dark()
                KeyboardPreferences.THEME_AMOLED -> amoled()
                else -> if (isSystemDark) dark() else light()
            }
        }

        fun light(): KeyboardThemeSpec = KeyboardThemeSpec(
            background = Color.parseColor("#E4E7EB"),
            toolbarBackground = Color.parseColor("#D8DDE3"),
            keyBackground = Color.parseColor("#FFFFFF"),
            keyPressedBackground = Color.parseColor("#CBD5E1"),
            keySpecialBackground = Color.parseColor("#C7CFD8"),
            keyActionBackground = Color.parseColor("#0D9488"),
            keyText = Color.parseColor("#111827"),
            keyHintText = Color.parseColor("#64748B"),
            keyActionText = Color.WHITE,
            accentPrimary = Color.parseColor("#0D9488"),
            accentFallback = Color.parseColor("#D97706"),
            rippleColor = Color.parseColor("#330D9488"),
            borderColor = Color.parseColor("#CBD5E1"),
            previewBackground = Color.parseColor("#0F172A"),
        )

        // Default Ridmik Charcoal Dark aesthetic (#1B1B1B board, #383838 keycaps)
        fun dark(): KeyboardThemeSpec = KeyboardThemeSpec(
            background = Color.parseColor("#1B1B1B"),
            toolbarBackground = Color.parseColor("#141414"),
            keyBackground = Color.parseColor("#383838"),
            keyPressedBackground = Color.parseColor("#545454"),
            keySpecialBackground = Color.parseColor("#2A2A2A"),
            keyActionBackground = Color.parseColor("#10B981"),
            keyText = Color.parseColor("#FFFFFF"),
            keyHintText = Color.parseColor("#A3A3A3"),
            keyActionText = Color.parseColor("#042016"),
            accentPrimary = Color.parseColor("#10B981"),
            accentFallback = Color.parseColor("#F59E0B"),
            rippleColor = Color.parseColor("#4410B981"),
            borderColor = Color.parseColor("#4A4A4A"),
            previewBackground = Color.parseColor("#525252"),
        )

        fun amoled(): KeyboardThemeSpec = KeyboardThemeSpec(
            background = Color.parseColor("#000000"),
            toolbarBackground = Color.parseColor("#070707"),
            keyBackground = Color.parseColor("#1A1A1A"),
            keyPressedBackground = Color.parseColor("#333333"),
            keySpecialBackground = Color.parseColor("#111111"),
            keyActionBackground = Color.parseColor("#10B981"),
            keyText = Color.parseColor("#F8FAFC"),
            keyHintText = Color.parseColor("#8A8A8A"),
            keyActionText = Color.parseColor("#001A11"),
            accentPrimary = Color.parseColor("#10B981"),
            accentFallback = Color.parseColor("#F59E0B"),
            rippleColor = Color.parseColor("#4434D399"),
            borderColor = Color.parseColor("#2A2A2A"),
            previewBackground = Color.parseColor("#2E2E2E"),
        )
    }
}

data class ProbhatKey(
    val primary: String,
    val secondary: String,
    val extraLongPress: String? = null,
)

object KeyboardLayouts {
    val NUMBER_ROW_EN = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    val NUMBER_ROW_BN = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")

    val QWERTY_ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    val QWERTY_ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    val QWERTY_ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m")

    // Exact Ridmik Probhat Direct Bangla layout (12 / 9 / 9 keys)
    val PROBHAT_ROW_1 = listOf(
        ProbhatKey("দ", "ধ"),
        ProbhatKey("ূ", "ঊ"),
        ProbhatKey("ী", "ঈ"),
        ProbhatKey("র", "ড়"),
        ProbhatKey("ট", "ঠ"),
        ProbhatKey("এ", "ঐ"),
        ProbhatKey("ু", "উ"),
        ProbhatKey("ি", "ই"),
        ProbhatKey("ও", "ঔ"),
        ProbhatKey("প", "ফ"),
        ProbhatKey("ে", "ৈ"),
        ProbhatKey("ো", "ৌ"),
    )

    val PROBHAT_ROW_2 = listOf(
        ProbhatKey("া", "অ", extraLongPress = "ৎ"),
        ProbhatKey("স", "ষ"),
        ProbhatKey("ড", "ঢ"),
        ProbhatKey("ত", "থ", extraLongPress = "ৎ"),
        ProbhatKey("গ", "ঘ"),
        ProbhatKey("হ", "ঃ"),
        ProbhatKey("জ", "ঝ"),
        ProbhatKey("ক", "খ"),
        ProbhatKey("ল", "ং"),
    )

    val PROBHAT_ROW_3 = listOf(
        ProbhatKey("য়", "্য"),
        ProbhatKey("শ", "ঢ়"),
        ProbhatKey("চ", "ছ"),
        ProbhatKey("আ", "ঋ"),
        ProbhatKey("ব", "ভ"),
        ProbhatKey("ন", "ণ"),
        ProbhatKey("ম", "ঙ"),
        ProbhatKey("ৃ", "ঞ"),
        ProbhatKey("্", "ঁ"),
    )

    // Independent স্বরবর্ণ quick-access layer for BANGLA_DIRECT
    val BANGLA_VOWELS_ROW_1 = listOf("অ", "আ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও", "ঔ")
    val BANGLA_VOWELS_ROW_2 = listOf("া", "ি", "ী", "ু", "ূ", "ৃ", "ে", "ৈ", "ো", "ৌ")
    val BANGLA_VOWELS_ROW_3 = listOf("্", "্য", "্র", "ং", "ঃ", "ঁ", "ৎ")

    val BANGLA_KEY_HINTS = mapOf(
        "q" to "ক", "w" to "ও", "e" to "এ", "r" to "র", "t" to "ত",
        "y" to "য়", "u" to "উ", "i" to "ই", "o" to "অ", "p" to "প",
        "a" to "আ", "s" to "স", "d" to "দ", "f" to "ফ", "g" to "গ",
        "h" to "হ", "j" to "জ", "k" to "ক", "l" to "ল",
        "z" to "য", "x" to "ক্স", "c" to "চ", "v" to "ভ", "b" to "ব",
        "n" to "ন", "m" to "ম",
        "T" to "ট", "D" to "ড", "N" to "ণ", "S" to "ষ", "O" to "ও",
        "R" to "ড়", "I" to "ঈ", "U" to "ঊ", "A" to "আ", "J" to "য",
        "Z" to "্য",
    )

    val QWERTY_TOP_DIGITS_EN = mapOf(
        "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5",
        "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0",
    )

    val QWERTY_TOP_DIGITS_BN = mapOf(
        "q" to "১", "w" to "২", "e" to "৩", "r" to "৪", "t" to "৫",
        "y" to "৬", "u" to "৭", "i" to "৮", "o" to "৯", "p" to "০",
    )

    val SYMBOLS_1_ROW_1 = listOf("!", "@", "#", "৳", "%", "^", "&", "*", "(", ")")
    val SYMBOLS_1_ROW_2 = listOf("-", "_", "+", "=", "/", ":", ";", "\"", "'")
    val SYMBOLS_1_ROW_3 = listOf("?", "~", "`", "\\", "|", "<", ">")

    val SYMBOLS_2_ROW_1 = listOf("$", "€", "£", "¥", "₹", "°", "•", "×", "÷", "√")
    val SYMBOLS_2_ROW_2 = listOf("[", "]", "{", "}", "।", "—", "…", "«", "»")
    val SYMBOLS_2_ROW_3 = listOf("©", "®", "™", "✓", "★", "ৎ", "→")

    fun spacebarLabelForMode(typingMode: String): String = when (typingMode) {
        KeyboardPreferences.MODE_BANGLA_DIRECT -> "◀  বাংলা  ▶"
        KeyboardPreferences.MODE_ENGLISH -> "◀  English  ▶"
        else -> "◀  অভ্র  ▶"
    }

    fun shortModeBadge(typingMode: String): String = when (typingMode) {
        KeyboardPreferences.MODE_BANGLA_DIRECT -> "বাংলা"
        KeyboardPreferences.MODE_ENGLISH -> "ENG"
        else -> "অভ্র"
    }
}
