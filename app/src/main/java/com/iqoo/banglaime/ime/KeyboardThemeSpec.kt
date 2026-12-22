package com.iqoo.banglaime.ime

import android.content.Context
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import com.iqoo.banglaime.prefs.KeyboardPreferences

data class KeyboardThemeSpec(
    val background: Int,
    val toolbarBackground: Int,
    val keyBackground: Int,
    val keySpecialBackground: Int,
    val keyActionBackground: Int,
    val keyText: Int,
    val keyHintText: Int,
    val keyActionText: Int,
    val accentPrimary: Int,
    val accentFallback: Int,
    val rippleColor: Int,
    val borderColor: Int,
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
            background = Color.parseColor("#E6EEEC"),
            toolbarBackground = Color.parseColor("#DAE6E2"),
            keyBackground = Color.parseColor("#FFFFFF"),
            keySpecialBackground = Color.parseColor("#C7D9D4"),
            keyActionBackground = Color.parseColor("#059669"),
            keyText = Color.parseColor("#0D1B1E"),
            keyHintText = Color.parseColor("#4B6268"),
            keyActionText = Color.WHITE,
            accentPrimary = Color.parseColor("#059669"),
            accentFallback = Color.parseColor("#D97706"),
            rippleColor = Color.parseColor("#33059669"),
            borderColor = Color.parseColor("#B8CCC7"),
        )

        fun dark(): KeyboardThemeSpec = KeyboardThemeSpec(
            background = Color.parseColor("#0E1619"),
            toolbarBackground = Color.parseColor("#131F23"),
            keyBackground = Color.parseColor("#1D2C31"),
            keySpecialBackground = Color.parseColor("#152226"),
            keyActionBackground = Color.parseColor("#10B981"),
            keyText = Color.parseColor("#F1F8F7"),
            keyHintText = Color.parseColor("#8CA6AE"),
            keyActionText = Color.parseColor("#032218"),
            accentPrimary = Color.parseColor("#10B981"),
            accentFallback = Color.parseColor("#F59E0B"),
            rippleColor = Color.parseColor("#4410B981"),
            borderColor = Color.parseColor("#2A3F46"),
        )

        fun amoled(): KeyboardThemeSpec = KeyboardThemeSpec(
            background = Color.parseColor("#000000"),
            toolbarBackground = Color.parseColor("#080D0F"),
            keyBackground = Color.parseColor("#141B1E"),
            keySpecialBackground = Color.parseColor("#0C1214"),
            keyActionBackground = Color.parseColor("#10B981"),
            keyText = Color.parseColor("#F8FAFC"),
            keyHintText = Color.parseColor("#7D979E"),
            keyActionText = Color.parseColor("#001A11"),
            accentPrimary = Color.parseColor("#10B981"),
            accentFallback = Color.parseColor("#F59E0B"),
            rippleColor = Color.parseColor("#4434D399"),
            borderColor = Color.parseColor("#1F2D33"),
        )
    }
}

object KeyboardLayouts {
    val NUMBER_ROW_EN = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    val NUMBER_ROW_BN = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")

    val QWERTY_ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    val QWERTY_ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    val QWERTY_ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m")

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

    val SYMBOLS_1_ROW_1 = listOf("!", "@", "#", "৳", "%", "^", "&", "*", "(", ")")
    val SYMBOLS_1_ROW_2 = listOf("-", "_", "+", "=", "/", ":", ";", "\"", "'")
    val SYMBOLS_1_ROW_3 = listOf("?", "~", "`", "\\", "|", "<", ">")

    val SYMBOLS_2_ROW_1 = listOf("$", "€", "£", "¥", "₹", "°", "•", "×", "÷", "√")
    val SYMBOLS_2_ROW_2 = listOf("[", "]", "{", "}", "।", "—", "…", "«", "»")
    val SYMBOLS_2_ROW_3 = listOf("©", "®", "™", "✓", "★", "←", "→")

    val QUICK_EMOJIS = listOf(
        "😀", "😂", "🥰", "😍", "😊", "😎", "🤔", "😢",
        "🙏", "👍", "👏", "🤝", "❤️", "🔥", "✨", "🎉",
        "🇧🇩", "🌙", "☀️", "☕", "🏏", "📱", "🎙️", "⚡",
        "💯", "✅", "👌", "🙌", "🥳", "😅", "🤩", "🫶",
    )
}
