package com.iqoo.banglaime.ime

import com.example.R
import com.iqoo.banglaime.prefs.KeyboardPreferences

enum class KeyLayer {
    LETTERS,
    VOWELS,
    SYMBOLS_1,
    SYMBOLS_2,
    NUMPAD,
}

object KeyboardLayoutBuilder {

    fun buildRows(
        typingMode: String,
        keyLayer: KeyLayer,
        isShifted: Boolean,
        isCapsLocked: Boolean,
        showNumberRow: Boolean,
        banglaDigitsActive: Boolean,
        actionLabel: String,
        enterLongPressAction: KeyAction = KeyAction.FORCE_NEWLINE,
    ): List<KeyRowSpec> {
        if (keyLayer == KeyLayer.NUMPAD) {
            return buildNumpadRows(
                typingMode = typingMode,
                banglaDigits = banglaDigitsActive,
                actionLabel = actionLabel,
                enterLongPressAction = enterLongPressAction,
            )
        }

        val rows = mutableListOf<KeyRowSpec>()
        val isBangla = typingMode != KeyboardPreferences.MODE_ENGLISH
        val upper = isShifted || isCapsLocked

        if (showNumberRow && (keyLayer == KeyLayer.LETTERS || keyLayer == KeyLayer.VOWELS)) {
            val nums = if (isBangla) KeyboardLayouts.NUMBER_ROW_BN else KeyboardLayouts.NUMBER_ROW_EN
            rows.add(
                KeyRowSpec(
                    keys = nums.map { digit ->
                        KeySpec(
                            primaryLabel = digit,
                            commitText = digit,
                            directCommit = true,
                            textSizeSp = 15.5f,
                        )
                    },
                    weight = 0.82f,
                ),
            )
        }

        when (keyLayer) {
            KeyLayer.LETTERS -> {
                if (typingMode == KeyboardPreferences.MODE_BANGLA_DIRECT) {
                    rows.addAll(buildProbhatLetterRows(upper, isCapsLocked))
                } else {
                    rows.addAll(buildQwertyLetterRows(typingMode, upper, isCapsLocked))
                }
            }
            KeyLayer.VOWELS -> {
                rows.add(
                    KeyRowSpec(
                        keys = KeyboardLayouts.BANGLA_VOWELS_ROW_1.map { ch ->
                            KeySpec(primaryLabel = ch, commitText = ch, directCommit = true, textSizeSp = 17f)
                        },
                    ),
                )
                rows.add(
                    KeyRowSpec(
                        keys = KeyboardLayouts.BANGLA_VOWELS_ROW_2.map { ch ->
                            KeySpec(primaryLabel = ch, commitText = ch, directCommit = true, textSizeSp = 18f)
                        },
                        sideInsetPercent = 0.03f,
                    ),
                )
                val row3 = mutableListOf<KeySpec>()
                row3.add(
                    KeySpec(
                        primaryLabel = "প্রভাত",
                        action = KeyAction.VOWELS_TOGGLE,
                        weight = 1.55f,
                        isSpecial = true,
                        textSizeSp = 12.5f,
                    ),
                )
                KeyboardLayouts.BANGLA_VOWELS_ROW_3.forEach { ch ->
                    row3.add(KeySpec(primaryLabel = ch, commitText = ch, directCommit = true, textSizeSp = 18f))
                }
                row3.add(backspaceKeySpec(weight = 1.45f))
                rows.add(KeyRowSpec(keys = row3))
            }
            KeyLayer.SYMBOLS_1 -> {
                val digits = if (banglaDigitsActive) KeyboardLayouts.NUMBER_ROW_BN else KeyboardLayouts.NUMBER_ROW_EN
                rows.add(
                    KeyRowSpec(
                        keys = digits.map { d ->
                            KeySpec(primaryLabel = d, commitText = d, directCommit = true, textSizeSp = 17.5f)
                        },
                    ),
                )
                rows.add(
                    KeyRowSpec(
                        keys = KeyboardLayouts.SYMBOLS_1_ROW_2.map { sym ->
                            KeySpec(primaryLabel = sym, commitText = sym, directCommit = true, textSizeSp = 17f)
                        },
                    ),
                )
                val row3 = mutableListOf<KeySpec>()
                row3.add(
                    KeySpec(
                        primaryLabel = "=\\<",
                        action = KeyAction.SYMBOLS_PAGE,
                        weight = 1.45f,
                        isSpecial = true,
                        textSizeSp = 13.5f,
                    ),
                )
                KeyboardLayouts.SYMBOLS_1_ROW_3.forEach { sym ->
                    row3.add(KeySpec(primaryLabel = sym, commitText = sym, directCommit = true, textSizeSp = 17.5f))
                }
                row3.add(backspaceKeySpec(weight = 1.45f))
                rows.add(KeyRowSpec(keys = row3))
            }
            KeyLayer.SYMBOLS_2 -> {
                rows.add(
                    KeyRowSpec(
                        keys = KeyboardLayouts.SYMBOLS_2_ROW_1.map { sym ->
                            KeySpec(primaryLabel = sym, commitText = sym, directCommit = true, textSizeSp = 17f)
                        },
                    ),
                )
                rows.add(
                    KeyRowSpec(
                        keys = KeyboardLayouts.SYMBOLS_2_ROW_2.map { sym ->
                            KeySpec(primaryLabel = sym, commitText = sym, directCommit = true, textSizeSp = 17f)
                        },
                    ),
                )
                val row3 = mutableListOf<KeySpec>()
                row3.add(
                    KeySpec(
                        primaryLabel = if (isBangla) "?১২৩" else "?123",
                        action = KeyAction.SYMBOLS_PAGE,
                        weight = 1.45f,
                        isSpecial = true,
                        textSizeSp = 13f,
                    ),
                )
                KeyboardLayouts.SYMBOLS_2_ROW_3.forEach { sym ->
                    row3.add(KeySpec(primaryLabel = sym, commitText = sym, directCommit = true, textSizeSp = 17f))
                }
                row3.add(backspaceKeySpec(weight = 1.45f))
                rows.add(KeyRowSpec(keys = row3))
            }
            KeyLayer.NUMPAD -> Unit
        }

        rows.add(
            if (keyLayer == KeyLayer.SYMBOLS_1 || keyLayer == KeyLayer.SYMBOLS_2) {
                buildSymbolsBottomRow(typingMode, banglaDigitsActive, actionLabel, enterLongPressAction)
            } else {
                buildBottomRow(typingMode, keyLayer, actionLabel, enterLongPressAction)
            },
        )
        return rows
    }

    private fun buildNumpadRows(
        typingMode: String,
        banglaDigits: Boolean,
        actionLabel: String,
        enterLongPressAction: KeyAction,
    ): List<KeyRowSpec> {
        val d = if (banglaDigits) KeyboardLayouts.NUMBER_ROW_BN else KeyboardLayouts.NUMBER_ROW_EN
        // Index: d[0]=1, d[1]=2, ..., d[8]=9, d[9]=0
        val returnLabel = if (typingMode == KeyboardPreferences.MODE_ENGLISH) "ABC" else "অকখ"
        val toggleLabel = if (banglaDigits) "123" else "১২৩"

        fun digitKey(label: String, weight: Float = 1.35f) = KeySpec(
            primaryLabel = label,
            commitText = label,
            directCommit = true,
            weight = weight,
            textSizeSp = 22f,
        )

        fun symKey(label: String, weight: Float = 0.85f) = KeySpec(
            primaryLabel = label,
            commitText = label,
            directCommit = true,
            weight = weight,
            isSpecial = true,
            textSizeSp = 18f,
        )

        val row1 = KeyRowSpec(
            keys = listOf(
                symKey("+"),
                digitKey(d[0]),
                digitKey(d[1]),
                digitKey(d[2]),
                symKey("-"),
                symKey("/"),
            ),
        )
        val row2 = KeyRowSpec(
            keys = listOf(
                symKey("*"),
                digitKey(d[3]),
                digitKey(d[4]),
                digitKey(d[5]),
                symKey("="),
                symKey(","),
            ),
        )
        val row3 = KeyRowSpec(
            keys = listOf(
                symKey("("),
                digitKey(d[6]),
                digitKey(d[7]),
                digitKey(d[8]),
                symKey(")"),
                backspaceKeySpec(weight = 0.85f),
            ),
        )
        val row4 = KeyRowSpec(
            keys = listOf(
                KeySpec(
                    primaryLabel = returnLabel,
                    action = KeyAction.SYMBOLS_TOGGLE,
                    weight = 1.0f,
                    isSpecial = true,
                    textSizeSp = 13.5f,
                ),
                KeySpec(
                    primaryLabel = toggleLabel,
                    action = KeyAction.DIGIT_SCRIPT_TOGGLE,
                    weight = 0.95f,
                    isSpecial = true,
                    textSizeSp = 13f,
                    contentDescription = "Toggle Bangla or English digits",
                ),
                symKey(".", weight = 0.95f),
                digitKey(d[9], weight = 1.45f),
                KeySpec(
                    primaryLabel = "␣",
                    action = KeyAction.SPACE,
                    isSpacebar = true,
                    weight = 0.85f,
                    isSpecial = true,
                    textSizeSp = 16f,
                    contentDescription = "Space",
                ),
                enterKeySpec(actionLabel = actionLabel, longPressAction = enterLongPressAction, weight = 1.25f),
            ),
            weight = 1.05f,
        )
        return listOf(row1, row2, row3, row4)
    }

    private fun buildSymbolsBottomRow(
        typingMode: String,
        banglaDigitsActive: Boolean,
        actionLabel: String,
        enterLongPressAction: KeyAction,
    ): KeyRowSpec {
        val isBangla = typingMode != KeyboardPreferences.MODE_ENGLISH
        val returnLabel = if (isBangla) "অকখ" else "ABC"
        val scriptToggle = if (banglaDigitsActive) "123" else "১২৩"
        return KeyRowSpec(
            keys = listOf(
                KeySpec(
                    primaryLabel = returnLabel,
                    action = KeyAction.SYMBOLS_TOGGLE,
                    weight = 1.25f,
                    isSpecial = true,
                    textSizeSp = 13.5f,
                ),
                KeySpec(
                    primaryLabel = "1234",
                    action = KeyAction.NUMPAD_OPEN,
                    weight = 1.05f,
                    isSpecial = true,
                    textSizeSp = 12f,
                    contentDescription = "Open Numpad",
                ),
                KeySpec(
                    primaryLabel = scriptToggle,
                    action = KeyAction.DIGIT_SCRIPT_TOGGLE,
                    weight = 0.95f,
                    isSpecial = true,
                    textSizeSp = 12.5f,
                    contentDescription = "Toggle Bangla or English digits",
                ),
                KeySpec(
                    primaryLabel = ",",
                    commitText = ",",
                    directCommit = true,
                    weight = 0.75f,
                    isSpecial = true,
                    textSizeSp = 18f,
                ),
                KeySpec(
                    primaryLabel = KeyboardLayouts.spacebarLabelForMode(typingMode),
                    action = KeyAction.SPACE,
                    isSpacebar = true,
                    weight = 3.0f,
                    textSizeSp = 12f,
                    contentDescription = "Spacebar",
                ),
                KeySpec(
                    primaryLabel = ".",
                    commitText = ".",
                    hintLabel = "।",
                    longPressText = "।",
                    directCommit = true,
                    weight = 0.75f,
                    isSpecial = true,
                    textSizeSp = 18f,
                ),
                enterKeySpec(actionLabel = actionLabel, longPressAction = enterLongPressAction, weight = 1.5f),
            ),
            weight = 1.05f,
        )
    }

    private fun buildProbhatLetterRows(shifted: Boolean, capsLocked: Boolean): List<KeyRowSpec> {
        val row1 = KeyRowSpec(
            keys = KeyboardLayouts.PROBHAT_ROW_1.map { pk ->
                val primary = if (shifted) pk.secondary else pk.primary
                val secondary = if (shifted) pk.primary else pk.secondary
                KeySpec(
                    primaryLabel = primary,
                    commitText = primary,
                    hintLabel = secondary,
                    longPressText = secondary,
                    directCommit = true,
                    textSizeSp = 17f,
                )
            },
        )

        val row2 = KeyRowSpec(
            keys = KeyboardLayouts.PROBHAT_ROW_2.map { pk ->
                val primary = if (shifted) pk.secondary else pk.primary
                val secondary = if (shifted) (pk.extraLongPress ?: pk.primary) else pk.secondary
                KeySpec(
                    primaryLabel = primary,
                    commitText = primary,
                    hintLabel = secondary,
                    longPressText = secondary,
                    directCommit = true,
                    textSizeSp = 18f,
                )
            },
            sideInsetPercent = 0.05f,
        )

        val row3Keys = mutableListOf<KeySpec>()
        row3Keys.add(shiftKeySpec(active = shifted, capsLocked = capsLocked, weight = 1.2f))
        KeyboardLayouts.PROBHAT_ROW_3.forEach { pk ->
            val primary = if (shifted) pk.secondary else pk.primary
            val secondary = if (shifted) pk.primary else pk.secondary
            row3Keys.add(
                KeySpec(
                    primaryLabel = primary,
                    commitText = primary,
                    hintLabel = secondary,
                    longPressText = secondary,
                    directCommit = true,
                    textSizeSp = 17.5f,
                ),
            )
        }
        row3Keys.add(backspaceKeySpec(weight = 1.2f))

        return listOf(row1, row2, KeyRowSpec(keys = row3Keys))
    }

    private fun buildQwertyLetterRows(
        typingMode: String,
        upper: Boolean,
        capsLocked: Boolean,
    ): List<KeyRowSpec> {
        val isAvro = typingMode == KeyboardPreferences.MODE_AVRO

        val row1 = KeyRowSpec(
            keys = KeyboardLayouts.QWERTY_ROW_1.map { raw ->
                val lower = raw.lowercase()
                val label = if (upper) lower.uppercase() else lower
                val digitLp = if (isAvro) {
                    KeyboardLayouts.QWERTY_TOP_DIGITS_BN[lower]
                } else {
                    KeyboardLayouts.QWERTY_TOP_DIGITS_EN[lower]
                }
                val hint = if (isAvro) KeyboardLayouts.BANGLA_KEY_HINTS[label] ?: digitLp else digitLp
                KeySpec(
                    primaryLabel = label,
                    commitText = label,
                    hintLabel = hint,
                    longPressText = digitLp,
                    directCommit = !isAvro,
                    textSizeSp = 18f,
                )
            },
        )

        val row2 = KeyRowSpec(
            keys = KeyboardLayouts.QWERTY_ROW_2.map { raw ->
                val lower = raw.lowercase()
                val label = if (upper) lower.uppercase() else lower
                // Case-insensitive matching for A/a -> Select All regardless of Shift/Caps/AutoCap
                val lpAction = if (lower == "a") KeyAction.EDIT_SELECT_ALL else null
                val hint = when {
                    isAvro -> KeyboardLayouts.BANGLA_KEY_HINTS[label]
                    lower == "a" -> "All"
                    else -> null
                }
                KeySpec(
                    primaryLabel = label,
                    commitText = label,
                    hintLabel = hint,
                    longPressAction = lpAction,
                    directCommit = !isAvro,
                    textSizeSp = 18f,
                )
            },
            sideInsetPercent = 0.05f,
        )

        val row3Keys = mutableListOf<KeySpec>()
        row3Keys.add(shiftKeySpec(active = upper, capsLocked = capsLocked, weight = 1.45f))
        KeyboardLayouts.QWERTY_ROW_3.forEach { raw ->
            val lower = raw.lowercase()
            val label = if (upper) lower.uppercase() else lower
            // Case-insensitive matching for Z/X/C/V regardless of Shift/Caps/AutoCap
            val (lpAction, enHint) = when (lower) {
                "z" -> KeyAction.EDIT_UNDO to "Undo"
                "x" -> KeyAction.EDIT_CUT to "Cut"
                "c" -> KeyAction.EDIT_COPY to "Copy"
                "v" -> KeyAction.EDIT_PASTE to "Paste"
                else -> null to null
            }
            val hint = if (isAvro) KeyboardLayouts.BANGLA_KEY_HINTS[label] else enHint
            row3Keys.add(
                KeySpec(
                    primaryLabel = label,
                    commitText = label,
                    hintLabel = hint,
                    longPressAction = lpAction,
                    directCommit = !isAvro,
                    textSizeSp = 18f,
                ),
            )
        }
        row3Keys.add(backspaceKeySpec(weight = 1.45f))

        return listOf(row1, row2, KeyRowSpec(keys = row3Keys))
    }

    private fun buildBottomRow(
        typingMode: String,
        keyLayer: KeyLayer,
        actionLabel: String,
        enterLongPressAction: KeyAction,
    ): KeyRowSpec {
        val isBangla = typingMode != KeyboardPreferences.MODE_ENGLISH
        val isDirectBangla = typingMode == KeyboardPreferences.MODE_BANGLA_DIRECT

        val symBtnLabel = when {
            keyLayer != KeyLayer.LETTERS -> if (isBangla) "অকখ" else "ABC"
            isBangla -> "?১২৩"
            else -> "?123"
        }

        val dotChar = if (isBangla && keyLayer == KeyLayer.LETTERS) "।" else "."
        val dotLongPress = if (dotChar == "।") "." else "?"

        return KeyRowSpec(
            keys = listOf(
                KeySpec(
                    primaryLabel = symBtnLabel,
                    hintLabel = if (isDirectBangla && keyLayer == KeyLayer.LETTERS) "স্বর" else null,
                    action = KeyAction.SYMBOLS_TOGGLE,
                    longPressAction = if (isDirectBangla) KeyAction.VOWELS_TOGGLE else KeyAction.NUMPAD_OPEN,
                    weight = 1.35f,
                    isSpecial = true,
                    textSizeSp = 13.5f,
                ),
                KeySpec(
                    action = KeyAction.EMOJI_PANEL,
                    iconRes = R.drawable.ic_kb_emoji,
                    contentDescription = "Emoji panel",
                    weight = 0.95f,
                    isSpecial = true,
                ),
                KeySpec(
                    primaryLabel = ",",
                    commitText = ",",
                    hintLabel = if (isDirectBangla) "ৎ" else null,
                    longPressText = if (isDirectBangla) "ৎ" else null,
                    directCommit = true,
                    weight = 0.85f,
                    isSpecial = true,
                    textSizeSp = 18f,
                ),
                KeySpec(
                    primaryLabel = KeyboardLayouts.spacebarLabelForMode(typingMode),
                    action = KeyAction.SPACE,
                    isSpacebar = true,
                    weight = 3.75f,
                    textSizeSp = 12.5f,
                    contentDescription = "Spacebar",
                ),
                KeySpec(
                    primaryLabel = dotChar,
                    commitText = dotChar,
                    hintLabel = dotLongPress,
                    longPressText = dotLongPress,
                    directCommit = true,
                    weight = 0.85f,
                    isSpecial = true,
                    textSizeSp = 18f,
                ),
                enterKeySpec(actionLabel = actionLabel, longPressAction = enterLongPressAction, weight = 1.55f),
            ),
            weight = 1.05f,
        )
    }

    private fun enterKeySpec(
        actionLabel: String,
        longPressAction: KeyAction,
        weight: Float,
    ): KeySpec = KeySpec(
        primaryLabel = actionLabel,
        action = KeyAction.ENTER,
        longPressAction = longPressAction,
        weight = weight,
        isAccent = true,
        textSizeSp = 16.5f,
        contentDescription = "Action",
    )

    private fun shiftKeySpec(active: Boolean, capsLocked: Boolean, weight: Float): KeySpec = KeySpec(
        action = KeyAction.SHIFT,
        iconRes = if (capsLocked) R.drawable.ic_kb_shift_locked else R.drawable.ic_kb_shift,
        contentDescription = "Shift",
        weight = weight,
        isSpecial = !active,
        isAccent = active,
    )

    private fun backspaceKeySpec(weight: Float): KeySpec = KeySpec(
        action = KeyAction.BACKSPACE,
        iconRes = R.drawable.ic_kb_backspace,
        contentDescription = "Backspace",
        weight = weight,
        isSpecial = true,
    )
}
