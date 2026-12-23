package com.iqoo.banglaime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.example.R
import com.iqoo.banglaime.ime.KeyboardThemeSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

interface TextEditPadListener {
    fun onMoveCursor(keyCode: Int, selecting: Boolean)
    fun onSelectAll()
    fun onCopy()
    fun onCut()
    fun onPaste()
    fun onMoveHome(selecting: Boolean)
    fun onMoveEnd(selecting: Boolean)
    fun onBackspace()
    fun onClose()
}

@SuppressLint("ViewConstructor")
class TextEditPadView(
    context: Context,
    private val theme: KeyboardThemeSpec,
    private val hapticEnabled: Boolean,
    private val scope: CoroutineScope,
    private val listener: TextEditPadListener,
) : LinearLayout(context) {

    private var isSelecting = false
    private var repeatJob: Job? = null
    private lateinit var selectBtn: TextView

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.background)
        setPadding(dp(8), dp(6), dp(8), dp(8))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

        // Header bar
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(34)).apply {
                bottomMargin = dp(6)
            }
        }
        header.addView(
            TextView(context).apply {
                text = "টেক্সট এডিট প্যাড"
                setTextColor(theme.keyText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        header.addView(
            createActionButton("কীবোর্ড", accent = true) {
                listener.onClose()
            }.apply {
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(32))
                setPadding(dp(12), 0, dp(12), 0)
            },
        )
        addView(header)

        // Main 3-column grid: Left (D-pad arrows) | Right (Select/Copy/Cut/Paste/Home/End)
        val grid = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }

        // Left: 3x3 D-pad + Select toggle center
        val leftCol = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.35f).apply {
                marginEnd = dp(6)
            }
        }

        val rowTop = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rowTop.addView(createActionButton("Home", special = true) { listener.onMoveHome(isSelecting) })
        rowTop.addView(createRepeatableArrowButton(R.drawable.ic_kb_arrow_up, "Up", KeyEvent.KEYCODE_DPAD_UP))
        rowTop.addView(createActionButton("End", special = true) { listener.onMoveEnd(isSelecting) })
        leftCol.addView(rowTop)

        val rowMid = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rowMid.addView(createRepeatableArrowButton(R.drawable.ic_kb_arrow_left, "Left", KeyEvent.KEYCODE_DPAD_LEFT))
        selectBtn = createActionButton("Select", special = false) {
            isSelecting = !isSelecting
            updateSelectButtonVisual()
        }
        rowMid.addView(selectBtn)
        rowMid.addView(createRepeatableArrowButton(R.drawable.ic_kb_arrow_right, "Right", KeyEvent.KEYCODE_DPAD_RIGHT))
        leftCol.addView(rowMid)

        val rowBot = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rowBot.addView(createActionButton("Select All", special = true) { listener.onSelectAll() })
        rowBot.addView(createRepeatableArrowButton(R.drawable.ic_kb_arrow_down, "Down", KeyEvent.KEYCODE_DPAD_DOWN))
        rowBot.addView(createRepeatableBackspaceButton())
        leftCol.addView(rowBot)

        // Right column: Copy, Cut, Paste
        val rightCol = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 0.72f)
        }
        rightCol.addView(createVerticalActionButton("Copy") { listener.onCopy() })
        rightCol.addView(createVerticalActionButton("Cut") { listener.onCut() })
        rightCol.addView(createVerticalActionButton("Paste", accent = true) { listener.onPaste() })

        grid.addView(leftCol)
        grid.addView(rightCol)
        addView(grid)
        muteAllClickSoundsRecursively()
    }

    override fun playSoundEffect(soundConstant: Int) = Unit

    override fun onDetachedFromWindow() {
        repeatJob?.cancel()
        super.onDetachedFromWindow()
    }

    private fun updateSelectButtonVisual() {
        selectBtn.text = if (isSelecting) "Select ✓" else "Select"
        selectBtn.setTextColor(if (isSelecting) theme.keyActionText else theme.keyText)
        selectBtn.background = theme.keyDrawable(
            dp(8).toFloat(),
            if (isSelecting) theme.accentPrimary else theme.keyBackground,
        )
    }

    private fun createActionButton(
        label: String,
        special: Boolean = false,
        accent: Boolean = false,
        onClick: () -> Unit,
    ): TextView = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (accent) theme.keyActionText else theme.keyText)
        val bg = when {
            accent -> theme.accentPrimary
            special -> theme.keySpecialBackground
            else -> theme.keyBackground
        }
        background = theme.keyDrawable(dp(8).toFloat(), bg)
        layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        }
        setOnClickListener {
            performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    private fun createVerticalActionButton(
        label: String,
        accent: Boolean = false,
        onClick: () -> Unit,
    ): TextView = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (accent) theme.keyActionText else theme.keyText)
        background = theme.keyDrawable(
            dp(8).toFloat(),
            if (accent) theme.accentPrimary else theme.keyBackground,
        )
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        }
        setOnClickListener {
            performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createRepeatableArrowButton(
        @DrawableRes iconRes: Int,
        desc: String,
        keyCode: Int,
    ): View = ImageView(context).apply {
        setImageResource(iconRes)
        setColorFilter(theme.keyText)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = desc
        background = theme.keyDrawable(dp(8).toFloat(), theme.keyBackground)
        layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        }
        setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onMoveCursor(keyCode, isSelecting)
                    repeatJob?.cancel()
                    repeatJob = scope.launch {
                        delay(300L)
                        while (isActive) {
                            listener.onMoveCursor(keyCode, isSelecting)
                            delay(65L)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    repeatJob?.cancel()
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createRepeatableBackspaceButton(): View = ImageView(context).apply {
        setImageResource(R.drawable.ic_kb_backspace)
        setColorFilter(theme.keyText)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = "Backspace"
        background = theme.keyDrawable(dp(8).toFloat(), theme.keySpecialBackground)
        layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
            setMargins(dp(3), dp(3), dp(3), dp(3))
        }
        setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onBackspace()
                    repeatJob?.cancel()
                    repeatJob = scope.launch {
                        delay(320L)
                        while (isActive) {
                            listener.onBackspace()
                            delay(55L)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    repeatJob?.cancel()
                    true
                }
                else -> false
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
