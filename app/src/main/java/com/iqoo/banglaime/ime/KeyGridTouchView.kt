package com.iqoo.banglaime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.iqoo.banglaime.ui.muteAllClickSoundsRecursively
import com.iqoo.banglaime.ui.performKeyboardHaptic
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class KeyAction {
    CHAR,
    SHIFT,
    BACKSPACE,
    SYMBOLS_TOGGLE,
    SYMBOLS_PAGE,
    VOWELS_TOGGLE,
    NUMPAD_OPEN,
    DIGIT_SCRIPT_TOGGLE,
    EMOJI_PANEL,
    SPACE,
    ENTER,
    FORCE_NEWLINE,
    FORCE_EDITOR_ACTION,
    EDIT_COPY,
    EDIT_CUT,
    EDIT_PASTE,
    EDIT_SELECT_ALL,
    EDIT_UNDO,
}

data class KeySpec(
    val primaryLabel: String = "",
    val commitText: String = "",
    val hintLabel: String? = null,
    val longPressText: String? = null,
    val longPressAction: KeyAction? = null,
    val action: KeyAction = KeyAction.CHAR,
    val directCommit: Boolean = false,
    val weight: Float = 1f,
    val isSpecial: Boolean = false,
    val isAccent: Boolean = false,
    val isSpacebar: Boolean = false,
    val textSizeSp: Float = 18f,
    @DrawableRes val iconRes: Int? = null,
    val contentDescription: String? = null,
)

data class KeyRowSpec(
    val keys: List<KeySpec>,
    val weight: Float = 1f,
    val sideInsetPercent: Float = 0f,
)

interface KeyGridListener {
    fun onKeyTap(spec: KeySpec)
    fun onKeyLongPress(spec: KeySpec)
    fun onBackspaceWord()
    fun onSpaceModeSwipe(forward: Boolean)
    fun onSpaceCursorSlide(steps: Int)
}

@SuppressLint("ViewConstructor")
class KeyGridTouchView(
    context: Context,
    private val theme: KeyboardThemeSpec,
    private val fontScalePercent: Int,
    private val boldLabels: Boolean,
    private var hapticEnabled: Boolean,
    private val scope: CoroutineScope,
    private val listener: KeyGridListener,
) : LinearLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val rowViews = mutableListOf<LinearLayout>()
    private val rowKeyCaps = mutableListOf<List<KeyCapView>>()
    private val activePointers = mutableMapOf<Int, PointerSession>()

    private val previewPopup: PopupWindow
    private val previewText: TextView

    private val modeSwipeThresholdPx = dpF(26f)
    // Generous 24dp touch-slop so thumb jitter/roll never cancels 230ms long-press
    private val holdSlopPx = dpF(24f)

    private class PointerSession(
        val pointerId: Int,
        var keyView: KeyCapView,
        var downX: Float,
        var downY: Float,
        var lastAnchorX: Float,
        var consumedByLongPress: Boolean = false,
        var consumedBySwipe: Boolean = false,
        var swipedLanguage: Boolean = false,
        var longPressRunnable: Runnable? = null,
        var repeatJob: Job? = null,
    )

    init {
        orientation = VERTICAL
        setPadding(dp(2), dp(3), dp(2), dp(4))
        clipChildren = false
        clipToPadding = false
        isSoundEffectsEnabled = false

        previewText = object : TextView(context) {
            override fun playSoundEffect(soundConstant: Int) = Unit
        }.apply {
            gravity = Gravity.CENTER
            isSoundEffectsEnabled = false
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(10f)
                setColor(theme.previewBackground)
                setStroke(dp(1), theme.borderColor)
            }
        }
        previewPopup = PopupWindow(previewText, dp(52), dp(58), false).apply {
            isTouchable = false
            isClippingEnabled = false
            elevation = dpF(8f)
        }
        previewPopup.contentView?.muteAllClickSoundsRecursively()
        muteAllClickSoundsRecursively()
    }

    override fun playSoundEffect(soundConstant: Int) = Unit

    fun updateHapticEnabled(enabled: Boolean) {
        hapticEnabled = enabled
    }

    fun setRows(rows: List<KeyRowSpec>) {
        cancelAllSessions()
        removeAllViews()
        rowViews.clear()
        rowKeyCaps.clear()

        val insetH = dp(2)
        val insetV = dp(3)
        val radius = dpF(7f)

        rows.forEach { rowSpec ->
            val rowLayout = object : LinearLayout(context) {
                override fun playSoundEffect(soundConstant: Int) = Unit
            }.apply {
                orientation = HORIZONTAL
                clipChildren = false
                clipToPadding = false
                isSoundEffectsEnabled = false
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, rowSpec.weight)
                tag = rowSpec.sideInsetPercent
            }
            val caps = mutableListOf<KeyCapView>()
            rowSpec.keys.forEach { spec ->
                val cap = KeyCapView(
                    context = context,
                    spec = spec,
                    theme = theme,
                    radiusPx = radius,
                    insetH = insetH,
                    insetV = insetV,
                    fontScale = fontScalePercent / 100f,
                    bold = boldLabels,
                ).apply {
                    layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, spec.weight)
                }
                rowLayout.addView(cap)
                caps.add(cap)
            }
            addView(rowLayout)
            rowViews.add(rowLayout)
            rowKeyCaps.add(caps)
        }
        muteAllClickSoundsRecursively()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalWidth = MeasureSpec.getSize(widthMeasureSpec)
        if (totalWidth > 0) {
            rowViews.forEach { row ->
                val pct = (row.tag as? Float) ?: 0f
                val padPx = if (pct > 0f) (totalWidth * pct).toInt() else 0
                if (row.paddingLeft != padPx || row.paddingRight != padPx) {
                    row.setPadding(padPx, 0, padPx, 0)
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = event.actionIndex
                handlePointerDown(event.getPointerId(idx), event.getX(idx), event.getY(idx), isSecondaryPointer = false)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                handlePointerDown(event.getPointerId(idx), event.getX(idx), event.getY(idx), isSecondaryPointer = true)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pointerId = event.getPointerId(i)
                    val session = activePointers[pointerId] ?: continue
                    handlePointerMove(session, event.getX(i), event.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val idx = event.actionIndex
                handlePointerUp(event.getPointerId(idx))
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelAllSessions()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        cancelAllSessions()
        super.onDetachedFromWindow()
    }

    private fun handlePointerDown(pointerId: Int, x: Float, y: Float, isSecondaryPointer: Boolean) {
        // Multi-touch rollover: commit pending normal character key from earlier finger immediately
        if (isSecondaryPointer && activePointers.isNotEmpty()) {
            val rolloverIds = activePointers.values
                .filter { !it.consumedByLongPress && !it.consumedBySwipe && it.keyView.spec.action == KeyAction.CHAR }
                .map { it.pointerId }
            rolloverIds.forEach { oldId ->
                val oldSession = activePointers.remove(oldId) ?: return@forEach
                cleanupSessionTimers(oldSession)
                oldSession.keyView.setKeyPressed(false)
                dismissPreview()
                performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                listener.onKeyTap(oldSession.keyView.spec)
            }
        }

        val target = findNearestKey(x, y) ?: return
        target.setKeyPressed(true)

        val session = PointerSession(
            pointerId = pointerId,
            keyView = target,
            downX = x,
            downY = y,
            lastAnchorX = x,
        )
        activePointers[pointerId] = session

        if (target.spec.action == KeyAction.CHAR && !target.spec.isSpecial) {
            showPreview(target, target.spec.primaryLabel)
        }

        if (target.spec.action == KeyAction.BACKSPACE) {
            // Stage 1: Single tap deletes 1 Unicode grapheme cluster (or last Avro composing char)
            performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
            listener.onKeyTap(target.spec)
            session.repeatJob = scope.launch {
                val startTime = SystemClock.uptimeMillis()
                delay(BACKSPACE_STAGE2_START_MS)
                // Stage 2 (300ms..1100ms): Smoothly accelerate char deletion from 75ms down to 28ms
                while (isActive) {
                    val elapsed = SystemClock.uptimeMillis() - startTime
                    if (elapsed >= BACKSPACE_STAGE3_START_MS) break
                    performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onKeyTap(target.spec)
                    val progress = ((elapsed - BACKSPACE_STAGE2_START_MS).toFloat() /
                        (BACKSPACE_STAGE3_START_MS - BACKSPACE_STAGE2_START_MS).toFloat()).coerceIn(0f, 1f)
                    val interval = (75f - (75f - 28f) * progress).toLong()
                    delay(interval)
                }
                // Stage 3 (>1100ms): Rapid whole-word deletion every 90ms
                while (isActive) {
                    performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onBackspaceWord()
                    delay(BACKSPACE_WORD_INTERVAL_MS)
                }
            }
        } else {
            scheduleLongPressIfApplicable(session)
        }
    }

    private fun handlePointerMove(session: PointerSession, x: Float, y: Float) {
        val spec = session.keyView.spec
        if (spec.action == KeyAction.SPACE) {
            // Horizontal swipe on Spacebar is dedicated exclusively to cycling typing modes
            if (!session.swipedLanguage) {
                val dx = x - session.downX
                val dy = y - session.downY
                if (shouldTriggerSpaceModeSwipe(dx, dy, modeSwipeThresholdPx)) {
                    session.swipedLanguage = true
                    session.consumedBySwipe = true
                    session.keyView.setKeyPressed(false)
                    performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onSpaceModeSwipe(forward = dx > 0f)
                }
            }
            return
        }

        if (session.consumedByLongPress || spec.action == KeyAction.BACKSPACE) return

        // Generous hold slop: do NOT cancel/restart 230ms long-press if within 24dp OR still on same key cell
        val moved = hypot((x - session.downX).toDouble(), (y - session.downY).toDouble()).toFloat()
        if (moved <= holdSlopPx) return

        val nextKey = findNearestKey(x, y) ?: return
        if (nextKey === session.keyView) return

        if (nextKey.spec.action == KeyAction.CHAR) {
            cleanupSessionTimers(session)
            session.keyView.setKeyPressed(false)
            session.keyView = nextKey
            session.downX = x
            session.downY = y
            nextKey.setKeyPressed(true)
            if (!nextKey.spec.isSpecial) {
                showPreview(nextKey, nextKey.spec.primaryLabel)
            } else {
                dismissPreview()
            }
            scheduleLongPressIfApplicable(session)
        }
    }

    private fun handlePointerUp(pointerId: Int) {
        val session = activePointers.remove(pointerId) ?: return
        cleanupSessionTimers(session)
        session.keyView.setKeyPressed(false)
        if (activePointers.isEmpty()) {
            dismissPreview()
        }

        // Strictly block normal tap commit if long-press or language swipe already fired
        if (session.consumedByLongPress || session.consumedBySwipe || session.swipedLanguage) return
        if (session.keyView.spec.action == KeyAction.BACKSPACE) return

        performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
        listener.onKeyTap(session.keyView.spec)
    }

    private fun scheduleLongPressIfApplicable(session: PointerSession) {
        val spec = session.keyView.spec
        val hasLongPress = spec.longPressAction != null || !spec.longPressText.isNullOrEmpty()
        if (!hasLongPress) return

        val runnable = Runnable {
            if (activePointers[session.pointerId] !== session) return@Runnable
            session.consumedByLongPress = true
            session.keyView.setKeyPressed(false)
            dismissPreview()
            performKeyboardHaptic(hapticEnabled, HapticFeedbackConstants.LONG_PRESS)
            listener.onKeyLongPress(spec)
        }
        session.longPressRunnable = runnable
        mainHandler.postDelayed(runnable, LONG_PRESS_TIMEOUT_MS)
    }

    private fun findNearestKey(x: Float, y: Float): KeyCapView? {
        if (rowViews.isEmpty()) return null

        var matchedRowIdx = -1
        for (i in rowViews.indices) {
            val row = rowViews[i]
            if (y >= row.top && y <= row.bottom) {
                matchedRowIdx = i
                break
            }
        }
        if (matchedRowIdx == -1) {
            matchedRowIdx = if (y < rowViews.first().top) 0 else rowViews.lastIndex
        }

        val row = rowViews[matchedRowIdx]
        val caps = rowKeyCaps.getOrNull(matchedRowIdx).orEmpty()
        if (caps.isEmpty()) return null

        val localX = x - row.left
        var bestKey = caps.first()
        var bestDist = Float.MAX_VALUE

        for (cap in caps) {
            if (localX >= cap.left && localX <= cap.right) {
                return cap
            }
            val center = (cap.left + cap.right) * 0.5f
            val dist = abs(localX - center)
            if (dist < bestDist) {
                bestDist = dist
                bestKey = cap
            }
        }
        return bestKey
    }

    private fun showPreview(keyView: KeyCapView, label: String) {
        if (label.isBlank() || windowToken == null) return
        previewText.text = label
        val loc = IntArray(2)
        keyView.getLocationInWindow(loc)
        val popupW = dp(52)
        val popupH = dp(58)
        val x = loc[0] + (keyView.width - popupW) / 2
        val y = (loc[1] - popupH - dp(4)).coerceAtLeast(0)
        try {
            if (previewPopup.isShowing) {
                previewPopup.update(x, y, popupW, popupH)
            } else {
                previewPopup.showAtLocation(this, Gravity.NO_GRAVITY, x, y)
            }
        } catch (_: Exception) {
        }
    }

    private fun dismissPreview() {
        try {
            if (previewPopup.isShowing) {
                previewPopup.dismiss()
            }
        } catch (_: Exception) {
        }
    }

    private fun cleanupSessionTimers(session: PointerSession) {
        session.longPressRunnable?.let { mainHandler.removeCallbacks(it) }
        session.longPressRunnable = null
        session.repeatJob?.cancel()
        session.repeatJob = null
    }

    private fun cancelAllSessions() {
        activePointers.values.forEach { session ->
            cleanupSessionTimers(session)
            session.keyView.setKeyPressed(false)
        }
        activePointers.clear()
        dismissPreview()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun dpF(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private class KeyCapView(
        context: Context,
        val spec: KeySpec,
        private val theme: KeyboardThemeSpec,
        private val radiusPx: Float,
        private val insetH: Int,
        private val insetV: Int,
        fontScale: Float,
        bold: Boolean,
    ) : FrameLayout(context) {

        private val normalBgColor: Int = when {
            spec.isAccent -> theme.keyActionBackground
            spec.isSpecial -> theme.keySpecialBackground
            else -> theme.keyBackground
        }

        private val normalDrawable = theme.insetKeyDrawable(radiusPx, normalBgColor, insetH, insetV)
        private val pressedDrawable = theme.insetKeyDrawable(radiusPx, theme.keyPressedBackground, insetH, insetV)

        init {
            background = normalDrawable
            isSoundEffectsEnabled = false
            contentDescription = spec.contentDescription ?: spec.primaryLabel

            val fgColor = if (spec.isAccent) theme.keyActionText else theme.keyText

            if (spec.iconRes != null) {
                addView(
                    ImageView(context).apply {
                        setImageResource(spec.iconRes)
                        setColorFilter(fgColor)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        val iconSize = TypedValue.applyDimension(
                            TypedValue.COMPLEX_UNIT_DIP,
                            20f,
                            resources.displayMetrics,
                        ).toInt()
                        layoutParams = LayoutParams(iconSize, iconSize, Gravity.CENTER)
                    },
                )
            } else {
                addView(
                    TextView(context).apply {
                        text = spec.primaryLabel
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        setTextColor(if (spec.isSpacebar) theme.keyHintText else fgColor)
                        val scaledSp = (spec.textSizeSp * if (spec.isSpacebar) 1f else fontScale).coerceIn(11f, 30f)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, scaledSp)
                        typeface = if (bold || spec.isAccent) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                    },
                )
            }

            if (!spec.hintLabel.isNullOrEmpty()) {
                val padTop = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 4f, resources.displayMetrics).toInt()
                val padEnd = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 5f, resources.displayMetrics).toInt()
                addView(
                    TextView(context).apply {
                        text = spec.hintLabel
                        includeFontPadding = false
                        setTextColor(theme.keyHintText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, (9.5f * fontScale).coerceIn(8f, 13f))
                        setPadding(0, padTop, padEnd, 0)
                        layoutParams = LayoutParams(
                            LayoutParams.WRAP_CONTENT,
                            LayoutParams.WRAP_CONTENT,
                            Gravity.TOP or Gravity.END,
                        )
                    },
                )
            }
        }

        fun setKeyPressed(pressed: Boolean) {
            background = if (pressed) pressedDrawable else normalDrawable
        }

        override fun playSoundEffect(soundConstant: Int) = Unit
    }

    companion object {
        private const val LONG_PRESS_TIMEOUT_MS = 230L
        private const val BACKSPACE_STAGE2_START_MS = 300L
        private const val BACKSPACE_STAGE3_START_MS = 1_100L
        private const val BACKSPACE_WORD_INTERVAL_MS = 90L
        const val SPACE_MODE_SWIPE_DP = 26f
        const val SPACE_MODE_SWIPE_RATIO = 1.2f

        fun shouldTriggerSpaceModeSwipe(dxPx: Float, dyPx: Float, thresholdPx: Float): Boolean {
            val absDx = abs(dxPx)
            val absDy = abs(dyPx)
            return absDx >= thresholdPx && absDx > absDy * SPACE_MODE_SWIPE_RATIO
        }
    }
}
