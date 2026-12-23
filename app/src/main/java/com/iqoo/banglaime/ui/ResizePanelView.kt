package com.iqoo.banglaime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.iqoo.banglaime.ime.KeyboardThemeSpec
import com.iqoo.banglaime.prefs.KeyboardPreferences

interface ResizePanelListener {
    fun onLayoutConfigChanged()
    fun onThemeChanged(mode: String)
    fun onOpenFullSetup()
    fun onResetDefaults()
    fun onClose()
}

@SuppressLint("ViewConstructor")
class ResizePanelView(
    context: Context,
    private val prefs: KeyboardPreferences,
    private val theme: KeyboardThemeSpec,
    private val listener: ResizePanelListener,
) : LinearLayout(context) {

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.background)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

        // Header
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(36)).apply {
                bottomMargin = dp(4)
            }
        }
        header.addView(
            TextView(context).apply {
                text = "সাইজ, ফন্ট ও সেটিংস"
                setTextColor(theme.keyText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        header.addView(
            createChip("ডিফল্ট রিসেট", active = false) {
                prefs.resetLayoutDefaults()
                listener.onResetDefaults()
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(5) },
        )
        header.addView(
            createChip("Setup", active = false) {
                listener.onOpenFullSetup()
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(5) },
        )
        header.addView(
            createChip("সম্পন্ন", active = true) {
                listener.onClose()
            },
        )
        addView(header)

        // Scrollable controls body
        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }

        // Theme chips row
        body.addView(buildSectionLabel("থিম"))
        val themeRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        listOf(
            KeyboardPreferences.THEME_DARK to "Dark",
            KeyboardPreferences.THEME_LIGHT to "Light",
            KeyboardPreferences.THEME_AMOLED to "AMOLED",
        ).forEach { (mode, label) ->
            themeRow.addView(
                createChip(label, active = prefs.themeMode == mode) {
                    prefs.themeMode = mode
                    listener.onThemeChanged(mode)
                }.apply { (layoutParams as LayoutParams).marginEnd = dp(6) },
            )
        }
        body.addView(themeRow)

        // Quick toggles row: Number row, Bold letters, Auto-Proofread AI
        body.addView(buildSectionLabel("টগল অপশন"))
        val toggleRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        toggleRow.addView(
            createToggleChip(
                labelOn = "সংখ্যা সারি: ON",
                labelOff = "সংখ্যা সারি: OFF",
                initial = prefs.showNumberRow,
            ) { checked ->
                prefs.showNumberRow = checked
                listener.onLayoutConfigChanged()
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(6) },
        )
        toggleRow.addView(
            createToggleChip(
                labelOn = "Bold: ON",
                labelOff = "Bold: OFF",
                initial = prefs.boldKeyLabels,
            ) { checked ->
                prefs.boldKeyLabels = checked
                listener.onLayoutConfigChanged()
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(6) },
        )
        toggleRow.addView(
            createToggleChip(
                labelOn = "✨ AI ভয়েস: ON",
                labelOff = "✨ AI ভয়েস: OFF",
                initial = prefs.autoProofreadVoice,
            ) { checked ->
                prefs.autoProofreadVoice = checked
            },
        )
        body.addView(toggleRow)

        val soundRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        soundRow.addView(
            createToggleChip(
                labelOn = "কী সাউন্ড: ON",
                labelOff = "কী সাউন্ড: OFF",
                initial = prefs.keySoundEnabled,
            ) { checked ->
                prefs.keySoundEnabled = checked
                listener.onLayoutConfigChanged()
            },
        )
        body.addView(soundRow)

        // Voice silence auto-stop timeout chips (18s continuous default / 6s hands-free)
        body.addView(buildSectionLabel("ভয়েস অটো-স্টপ (Silence Timeout)"))
        val voiceTimeoutRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        val voiceTimeoutButtons = mutableListOf<Pair<Int, TextView>>()
        listOf(
            KeyboardPreferences.DEFAULT_VOICE_AUTO_STOP_SECONDS to "18s (Continuous)",
            KeyboardPreferences.VOICE_AUTO_STOP_HANDS_FREE_SECONDS to "6s (Hands-Free)",
        ).forEach { (seconds, label) ->
            val btn = createChip(label, active = prefs.voiceAutoStopSeconds == seconds) {
                prefs.voiceAutoStopSeconds = seconds
                voiceTimeoutButtons.forEach { (k, v) -> styleChip(v, k == seconds) }
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(6) }
            voiceTimeoutButtons.add(seconds to btn)
            voiceTimeoutRow.addView(btn)
        }
        body.addView(voiceTimeoutRow)

        // Spacebar swipe behavior
        body.addView(buildSectionLabel("স্পেসবার সোয়াইপ"))
        val swipeRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        val swipeButtons = mutableListOf<Pair<String, TextView>>()
        listOf(
            KeyboardPreferences.SWIPE_MODE_SWITCH to "Mode Switch (অভ্র/বাংলা/ENG)",
            KeyboardPreferences.SWIPE_CURSOR_SLIDE to "Cursor Slide",
        ).forEach { (action, label) ->
            val btn = createChip(label, active = prefs.spacebarSwipeAction == action) {
                prefs.spacebarSwipeAction = action
                swipeButtons.forEach { (k, v) -> styleChip(v, k == action) }
                listener.onLayoutConfigChanged()
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(6) }
            swipeButtons.add(action to btn)
            swipeRow.addView(btn)
        }
        body.addView(swipeRow)

        // Alignment chips
        body.addView(buildSectionLabel("কীবোর্ড অবস্থান (Horizontal Alignment)"))
        val alignRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        val alignButtons = mutableListOf<Pair<String, TextView>>()
        listOf(
            KeyboardPreferences.ALIGN_LEFT to "বামে",
            KeyboardPreferences.ALIGN_CENTER to "মাঝে",
            KeyboardPreferences.ALIGN_RIGHT to "ডানে",
        ).forEach { (align, label) ->
            val btn = createChip(label, active = prefs.keyboardAlignment == align) {
                prefs.keyboardAlignment = align
                alignButtons.forEach { (k, v) -> styleChip(v, k == align) }
                listener.onLayoutConfigChanged()
            }.apply { (layoutParams as LayoutParams).marginEnd = dp(6) }
            alignButtons.add(align to btn)
            alignRow.addView(btn)
        }
        body.addView(alignRow)

        // Live Sliders
        body.addView(
            buildSliderRow(
                title = "পোর্ট্রেট উচ্চতা (Portrait Height)",
                unit = "dp",
                current = prefs.portraitHeightDp,
                min = KeyboardPreferences.MIN_PORTRAIT_HEIGHT_DP,
                max = KeyboardPreferences.MAX_PORTRAIT_HEIGHT_DP,
            ) { value ->
                prefs.portraitHeightDp = value
                listener.onLayoutConfigChanged()
            },
        )

        body.addView(
            buildSliderRow(
                title = "ল্যান্ডস্কেপ উচ্চতা (Landscape Height)",
                unit = "dp",
                current = prefs.landscapeHeightDp,
                min = KeyboardPreferences.MIN_LANDSCAPE_HEIGHT_DP,
                max = KeyboardPreferences.MAX_LANDSCAPE_HEIGHT_DP,
            ) { value ->
                prefs.landscapeHeightDp = value
                listener.onLayoutConfigChanged()
            },
        )

        body.addView(
            buildSliderRow(
                title = "কীবোর্ড প্রস্থ (Width)",
                unit = "%",
                current = prefs.keyboardWidthPercent,
                min = KeyboardPreferences.MIN_WIDTH_PERCENT,
                max = KeyboardPreferences.MAX_WIDTH_PERCENT,
            ) { value ->
                prefs.keyboardWidthPercent = value
                listener.onLayoutConfigChanged()
            },
        )

        body.addView(
            buildSliderRow(
                title = "নিচের মার্জিন (Bottom Offset)",
                unit = "dp",
                current = prefs.bottomOffsetDp,
                min = KeyboardPreferences.MIN_BOTTOM_OFFSET_DP,
                max = KeyboardPreferences.MAX_BOTTOM_OFFSET_DP,
            ) { value ->
                prefs.bottomOffsetDp = value
                listener.onLayoutConfigChanged()
            },
        )

        body.addView(
            buildSliderRow(
                title = "অক্ষরের সাইজ (Key Font Scale)",
                unit = "%",
                current = prefs.keyFontScalePercent,
                min = KeyboardPreferences.MIN_FONT_SCALE_PERCENT,
                max = KeyboardPreferences.MAX_FONT_SCALE_PERCENT,
            ) { value ->
                prefs.keyFontScalePercent = value
                listener.onLayoutConfigChanged()
            },
        )

        scroll.addView(body)
        addView(scroll)
    }

    private fun buildSectionLabel(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(theme.keyHintText)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, dp(4))
    }

    private fun buildSliderRow(
        title: String,
        unit: String,
        current: Int,
        min: Int,
        max: Int,
        onChange: (Int) -> Unit,
    ): View {
        val container = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, dp(2), 0, dp(4))
        }
        val label = TextView(context).apply {
            text = "$title: $current$unit"
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        val seekBar = SeekBar(context).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (current - min).coerceIn(0, this.max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val actual = min + value
                    label.text = "$title: $actual$unit"
                    if (fromUser) onChange(actual)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        container.addView(label)
        container.addView(seekBar)
        return container
    }

    private fun createChip(label: String, active: Boolean, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            minHeight = dp(32)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(32))
            styleChip(this, active)
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }

    private fun createToggleChip(
        labelOn: String,
        labelOff: String,
        initial: Boolean,
        onToggle: (Boolean) -> Unit,
    ): TextView {
        var state = initial
        return createChip(if (state) labelOn else labelOff, active = state) {}.apply {
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                state = !state
                text = if (state) labelOn else labelOff
                styleChip(this, state)
                onToggle(state)
            }
        }
    }

    private fun styleChip(view: TextView, active: Boolean) {
        view.setTextColor(if (active) theme.keyActionText else theme.keyText)
        view.background = theme.keyDrawable(
            dp(16).toFloat(),
            if (active) theme.accentPrimary else theme.keyBackground,
        )
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
