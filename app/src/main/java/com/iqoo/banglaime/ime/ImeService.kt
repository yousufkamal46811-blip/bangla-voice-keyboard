package com.iqoo.banglaime.ime

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.iqoo.banglaime.clipboard.ClipboardCleanupWorker
import com.iqoo.banglaime.clipboard.ClipboardDao
import com.iqoo.banglaime.clipboard.ClipboardDatabase
import com.iqoo.banglaime.clipboard.ClipboardItem
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.ui.EmojiPanelListener
import com.iqoo.banglaime.ui.EmojiPanelView
import com.iqoo.banglaime.ui.PermissionGateActivity
import com.iqoo.banglaime.ui.ResizePanelListener
import com.iqoo.banglaime.ui.ResizePanelView
import com.iqoo.banglaime.ui.SetupActivity
import com.iqoo.banglaime.ui.TextEditPadListener
import com.iqoo.banglaime.ui.TextEditPadView
import com.iqoo.banglaime.ui.VoiceWaveformView
import com.iqoo.banglaime.voice.GeminiProofreader
import com.iqoo.banglaime.voice.VoiceTypingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ImeService : InputMethodService() {

    private enum class PanelMode { KEYS, CLIPBOARD, RESIZE, TEXT_EDIT, EMOJI }

    private lateinit var prefs: KeyboardPreferences
    private lateinit var clipboardDao: ClipboardDao
    private lateinit var voiceController: VoiceTypingController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var theme: KeyboardThemeSpec = KeyboardThemeSpec.dark()
    private var panelMode = PanelMode.KEYS
    private var keyLayer = KeyLayer.LETTERS
    private var isShifted = false
    private var isCapsLocked = false
    private var lastShiftTapMs = 0L
    private var pendingForceFallback = false
    private var navBottomInsetPx = 0

    private val composingRaw = StringBuilder()
    private var clipItems: List<ClipboardItem> = emptyList()
    private var voiceState = VoiceTypingController.VoiceUiState()
    private var showVoiceStrip = false
    private var transientStatus: String? = null
    private var proofreadJob: Job? = null

    private var outerRoot: FrameLayout? = null
    private var keyboardFrame: LinearLayout? = null
    private var topBarHost: FrameLayout? = null
    private var normalTopBar: LinearLayout? = null
    private var voiceTopBar: LinearLayout? = null
    private var textEditBtn: ImageView? = null
    private var langModeChip: TextView? = null
    private var centerStripRow: LinearLayout? = null
    private var clipCountText: TextView? = null
    private var clipIconView: ImageView? = null
    private var resizeIconView: ImageView? = null
    private var micIconView: ImageView? = null

    private var voiceEngineBadge: TextView? = null
    private var voiceWaveform: VoiceWaveformView? = null
    private var voiceStatusText: TextView? = null
    private var voiceLocaleChip: TextView? = null
    private var bodyHost: FrameLayout? = null
    private var clipboardAdapter: ClipboardAdapter? = null

    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { capturePrimaryClip() }

    private val clearTransientStatusRunnable = Runnable {
        transientStatus = null
        refreshCenterStrip()
    }

    private val hideVoiceStripRunnable = Runnable {
        if (!voiceState.isListening && !voiceState.isProcessing) {
            showVoiceStrip = false
            updateTopBarMode()
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        mainHandler.post {
            theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
            refreshFullUi()
        }
    }

    private val micPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != PermissionGateActivity.ACTION_MIC_PERMISSION_RESULT) return
            val granted = intent.getBooleanExtra(PermissionGateActivity.EXTRA_GRANTED, false)
            val fallback = pendingForceFallback
            pendingForceFallback = false
            if (granted) {
                showVoiceStrip = true
                voiceController.toggleListening(forceFallback = fallback)
            } else {
                showTransientMessage(if (prefs.isBanglaMode) "মাইক অনুমতি নেই" else "Mic permission denied", 2000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPreferences(this)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        clipboardDao = ClipboardDatabase.getInstance(this).clipboardDao()
        ClipboardCleanupWorker.schedulePeriodicCleanup(this)

        voiceController = VoiceTypingController(
            context = this,
            prefs = prefs,
            onRequestMicPermission = { launchPermissionGate() },
            onCommitText = { text ->
                commitPendingComposing()
                currentInputConnection?.commitText(text, 1)
            },
            onUiStateChanged = { state -> renderVoiceState(state) },
        )

        prefs.registerListener(prefsListener)
        clipboardManager = getSystemService(ClipboardManager::class.java)
        clipboardManager?.addPrimaryClipChangedListener(clipListener)

        ContextCompat.registerReceiver(
            this,
            micPermissionReceiver,
            IntentFilter(PermissionGateActivity.ACTION_MIC_PERMISSION_RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        serviceScope.launch {
            clipboardDao.observeAll().collectLatest { items ->
                clipItems = items
                clipCountText?.text = items.size.toString()
                clipboardAdapter?.submitList(items, prefs.clipboardTtlMinutes)
            }
        }
    }

    override fun onCreateInputView(): View {
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)

        val outer = FrameLayout(this).apply {
            setBackgroundColor(theme.background)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        outerRoot = outer

        val frame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.background)
        }
        keyboardFrame = frame
        outer.addView(frame)

        ViewCompat.setOnApplyWindowInsetsListener(outer) { _, insets ->
            navBottomInsetPx = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            applyKeyboardFrameGeometry()
            insets
        }

        frame.addView(buildSingleTopBar())

        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                resolveBodyHeightPx(),
            )
        }
        bodyHost = host
        frame.addView(host)

        applyKeyboardFrameGeometry()
        renderBodyPanel()
        refreshCenterStrip()
        updateTopBarMode()
        return outer
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        composingRaw.setLength(0)
        panelMode = PanelMode.KEYS
        keyLayer = KeyLayer.LETTERS
        showVoiceStrip = false
        transientStatus = null
        refreshFullUi()
        capturePrimaryClip()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        commitPendingComposing()
        proofreadJob?.cancel()
        mainHandler.removeCallbacks(hideVoiceStripRunnable)
        mainHandler.removeCallbacks(clearTransientStatusRunnable)
        if (voiceController.isActiveSession) {
            voiceController.stopAll()
        }
        showVoiceStrip = false
        super.onFinishInputView(finishingInput)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        refreshFullUi()
    }

    override fun onDestroy() {
        proofreadJob?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(micPermissionReceiver) }
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        prefs.unregisterListener(prefsListener)
        voiceController.destroy()
        serviceScope.cancel()
        super.onDestroy()
    }

    // --- Single Sleek 42dp Top Bar ---

    private fun buildSingleTopBar(): View {
        val host = FrameLayout(this).apply {
            setBackgroundColor(theme.toolbarBackground)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
        }
        topBarHost = host

        host.addView(buildNormalTopBar())
        host.addView(buildVoiceTopBar())
        return host
    }

    private fun buildNormalTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        normalTopBar = bar

        // Left: Circular T Text-Edit icon
        val tBtn = createToolbarIconButton(R.drawable.ic_kb_text_edit, "Text editing pad") {
            panelMode = if (panelMode == PanelMode.TEXT_EDIT) PanelMode.KEYS else PanelMode.TEXT_EDIT
            renderBodyPanel()
            updateToolbarTints()
        }
        textEditBtn = tBtn
        bar.addView(tBtn)

        // Compact 3-mode language cycle chip (অভ্র / বাংলা / ENG)
        val modeChip = TextView(this).apply {
            text = KeyboardLayouts.shortModeBadge(prefs.typingMode)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(28)).apply {
                marginEnd = dp(4)
            }
            setOnClickListener {
                tapHaptic(this)
                cycleTypingMode(forward = true)
            }
        }
        langModeChip = modeChip
        bar.addView(modeChip)

        // Center: Live suggestions + "✨ বানান" AI Fix chip (or transient status)
        val centerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        val stripRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(4), 0)
        }
        centerScroll.addView(stripRow)
        centerStripRow = stripRow
        bar.addView(centerScroll)

        // Right: Clipboard counter vector icon
        val clipGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), 0, dp(5), 0)
            contentDescription = "Clipboard history"
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36))
            background = theme.keyDrawable(dp(18).toFloat(), Color.TRANSPARENT)
            setOnClickListener {
                tapHaptic(this)
                panelMode = if (panelMode == PanelMode.CLIPBOARD) PanelMode.KEYS else PanelMode.CLIPBOARD
                renderBodyPanel()
                updateToolbarTints()
            }
        }
        val cIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_kb_clipboard)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(dp(19), dp(19))
        }
        val cCount = TextView(this).apply {
            text = clipItems.size.toString()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(2), 0, 0, 0)
        }
        clipIconView = cIcon
        clipCountText = cCount
        clipGroup.addView(cIcon)
        clipGroup.addView(cCount)
        bar.addView(clipGroup)

        // Right: Resize/Settings vector icon
        val rBtn = createToolbarIconButton(R.drawable.ic_kb_resize, "Size and settings") {
            panelMode = if (panelMode == PanelMode.RESIZE) PanelMode.KEYS else PanelMode.RESIZE
            renderBodyPanel()
            updateToolbarTints()
        }
        resizeIconView = rBtn
        bar.addView(rBtn)

        // Right: Mic vector icon (tap = Primary+Watchdog / Whisper, long-press = direct AudioRecord Whisper)
        val mBtn = createToolbarIconButton(R.drawable.ic_kb_mic, "Voice typing") {
            pendingForceFallback = false
            showVoiceStrip = true
            mainHandler.removeCallbacks(hideVoiceStripRunnable)
            voiceController.toggleListening(forceFallback = false)
            updateTopBarMode()
        }.apply {
            setOnLongClickListener {
                tapHaptic(this)
                pendingForceFallback = true
                showVoiceStrip = true
                mainHandler.removeCallbacks(hideVoiceStripRunnable)
                voiceController.toggleListening(forceFallback = true)
                updateTopBarMode()
                true
            }
        }
        micIconView = mBtn
        bar.addView(mBtn)

        updateToolbarTints()
        return bar
    }

    private fun buildVoiceTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(6), 0, dp(4), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        voiceTopBar = bar

        val badge = TextView(this).apply {
            text = "VOICE"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.keyActionText)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            background = theme.keyDrawable(dp(8).toFloat(), theme.accentPrimary)
        }
        voiceEngineBadge = badge
        bar.addView(badge)

        val wave = VoiceWaveformView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(26)).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        voiceWaveform = wave
        bar.addView(wave)

        val status = TextView(this).apply {
            text = "শুনছি..."
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        voiceStatusText = status
        bar.addView(status)

        val localeChip = TextView(this).apply {
            text = voiceController.currentLocale()
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.keyText)
            setPadding(dp(7), dp(3), dp(7), dp(3))
            background = theme.keyDrawable(dp(10).toFloat(), theme.keyBackground)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26)).apply {
                marginStart = dp(4)
            }
            setOnClickListener {
                tapHaptic(this)
                voiceController.switchLanguageAndRestart()
                langModeChip?.text = KeyboardLayouts.shortModeBadge(prefs.typingMode)
            }
        }
        voiceLocaleChip = localeChip
        bar.addView(localeChip)

        val closeBtn = createToolbarIconButton(R.drawable.ic_kb_close, "Stop voice") {
            mainHandler.removeCallbacks(hideVoiceStripRunnable)
            voiceController.stopAll()
            showVoiceStrip = false
            updateTopBarMode()
        }
        bar.addView(closeBtn)

        return bar
    }

    private fun createToolbarIconButton(
        @DrawableRes iconRes: Int,
        desc: String,
        onClick: () -> Unit,
    ): ImageView = ImageView(this).apply {
        setImageResource(iconRes)
        setColorFilter(theme.keyText)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = desc
        setPadding(dp(7), dp(7), dp(7), dp(7))
        background = theme.keyDrawable(dp(18).toFloat(), Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setOnClickListener {
            tapHaptic(this)
            onClick()
        }
    }

    private fun updateToolbarTints() {
        textEditBtn?.setColorFilter(if (panelMode == PanelMode.TEXT_EDIT) theme.accentPrimary else theme.keyText)
        clipIconView?.setColorFilter(if (panelMode == PanelMode.CLIPBOARD) theme.accentPrimary else theme.keyText)
        clipCountText?.setTextColor(if (panelMode == PanelMode.CLIPBOARD) theme.accentPrimary else theme.keyHintText)
        resizeIconView?.setColorFilter(if (panelMode == PanelMode.RESIZE) theme.accentPrimary else theme.keyText)
        micIconView?.setColorFilter(if (voiceState.isListening) theme.accentPrimary else theme.keyText)
        langModeChip?.apply {
            text = KeyboardLayouts.shortModeBadge(prefs.typingMode)
            setTextColor(theme.keyActionText)
            background = theme.keyDrawable(dp(14).toFloat(), theme.accentPrimary)
        }
    }

    private fun updateTopBarMode() {
        val showVoice = showVoiceStrip || voiceState.isListening || voiceState.isProcessing
        voiceTopBar?.visibility = if (showVoice) View.VISIBLE else View.GONE
        normalTopBar?.visibility = if (showVoice) View.GONE else View.VISIBLE
        if (!showVoice) {
            refreshCenterStrip()
        }
    }

    private fun refreshCenterStrip() {
        val row = centerStripRow ?: return
        row.removeAllViews()

        val status = transientStatus
        if (!status.isNullOrBlank()) {
            row.addView(
                TextView(this).apply {
                    text = status
                    setTextColor(theme.accentPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(4), 0, dp(4), 0)
                },
            )
            return
        }

        if (prefs.typingMode == KeyboardPreferences.MODE_AVRO && composingRaw.isNotEmpty()) {
            val suggestions = BanglaPhoneticEngine.suggest(composingRaw.toString())
            suggestions.forEachIndexed { idx, candidate ->
                row.addView(
                    TextView(this).apply {
                        text = candidate
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        typeface = if (idx == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        setTextColor(if (idx == 0) theme.keyActionText else theme.keyText)
                        setPadding(dp(10), dp(3), dp(10), dp(3))
                        background = theme.keyDrawable(
                            dp(14).toFloat(),
                            if (idx == 0) theme.accentPrimary else theme.keyBackground,
                        )
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            dp(28),
                        ).apply { marginEnd = dp(5) }
                        setOnClickListener {
                            tapHaptic(this)
                            currentInputConnection?.commitText("$candidate ", 1)
                            composingRaw.setLength(0)
                            refreshCenterStrip()
                        }
                    },
                )
            }
            return
        }

        // Default sleek "✨ বানান" AI Proofread chip
        val aiChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(3), dp(10), dp(3))
            background = theme.keyDrawable(dp(14).toFloat(), theme.keyBackground, strokePx = dp(1))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(28))
            setOnClickListener {
                tapHaptic(this)
                triggerManualAiProofread()
            }
        }
        aiChip.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_kb_sparkle)
                setColorFilter(theme.accentPrimary)
                layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(4) }
            },
        )
        aiChip.addView(
            TextView(this).apply {
                text = "বানান"
                setTextColor(theme.keyText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
            },
        )
        row.addView(aiChip)
    }

    private fun showTransientMessage(message: String, durationMs: Long = 1600L) {
        transientStatus = message
        mainHandler.removeCallbacks(clearTransientStatusRunnable)
        refreshCenterStrip()
        mainHandler.postDelayed(clearTransientStatusRunnable, durationMs)
    }

    // --- Voice UI State with 1.2s Auto-Return ---

    private fun renderVoiceState(state: VoiceTypingController.VoiceUiState) {
        voiceState = state
        mainHandler.removeCallbacks(hideVoiceStripRunnable)

        if (state.isListening || state.isProcessing || state.errorMessage != null) {
            showVoiceStrip = true
        }

        val isFallback = state.engine == VoiceTypingController.EngineType.WHISPER_FALLBACK || state.isFallback
        voiceEngineBadge?.apply {
            text = if (isFallback) "WHISPER" else "VOICE"
            background = theme.keyDrawable(
                dp(8).toFloat(),
                if (isFallback) theme.accentFallback else theme.accentPrimary,
            )
        }
        voiceLocaleChip?.text = state.localeTag
        voiceStatusText?.text = state.partialText.ifBlank { state.statusText }
        if (state.isListening) {
            voiceWaveform?.pushRmsLevel(state.rmsDb, isFallback)
        } else {
            voiceWaveform?.reset()
        }

        updateTopBarMode()
        updateToolbarTints()

        // Auto-return to normal sleek toolbar 1.2s after voice completion/idle
        if (!state.isListening && !state.isProcessing && showVoiceStrip) {
            val delayMs = if (state.errorMessage != null) 2200L else 1200L
            mainHandler.postDelayed(hideVoiceStripRunnable, delayMs)
        }
    }

    // --- Manual Typed-Text Gemini AI Proofread ("✨ বানান") ---

    private fun triggerManualAiProofread() {
        commitPendingComposing()
        val ic = currentInputConnection ?: return

        if (prefs.geminiApiKey.isBlank()) {
            showTransientMessage("Setup-এ Gemini API Key দিন", 2200L)
            return
        }

        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val replaceSelection = selected.isNotBlank()
        val targetText: String
        val replaceCountBeforeCursor: Int

        if (replaceSelection) {
            targetText = selected
            replaceCountBeforeCursor = 0
        } else {
            val before = ic.getTextBeforeCursor(300, 0)?.toString().orEmpty()
            val paragraph = before.substringAfterLast('\n')
            if (paragraph.isBlank()) {
                showTransientMessage("ঠিক করার টেক্সট নেই", 1400L)
                return
            }
            targetText = paragraph
            replaceCountBeforeCursor = paragraph.length
        }

        proofreadJob?.cancel()
        transientStatus = "✨ AI বানান ঠিক করছে..."
        mainHandler.removeCallbacks(clearTransientStatusRunnable)
        refreshCenterStrip()

        proofreadJob = serviceScope.launch {
            val result = GeminiProofreader.proofread(targetText, prefs)
            val corrected = result.getOrNull()?.takeIf { it.isNotBlank() }
            if (corrected != null) {
                val activeIc = currentInputConnection
                if (activeIc != null) {
                    activeIc.beginBatchEdit()
                    if (replaceSelection) {
                        activeIc.commitText(corrected, 1)
                    } else {
                        val leadingSpaces = targetText.takeWhile { it == ' ' }
                        val trailingSpace = if (targetText.endsWith(" ")) " " else ""
                        activeIc.deleteSurroundingText(replaceCountBeforeCursor, 0)
                        activeIc.commitText("$leadingSpaces$corrected$trailingSpace", 1)
                    }
                    activeIc.endBatchEdit()
                }
                showTransientMessage("✨ বানান ঠিক হয়েছে", 1400L)
            } else {
                showTransientMessage("AI সংযোগ ব্যর্থ", 1800L)
            }
        }
    }

    // --- Geometry (Width, Horizontal Alignment, Bottom Offset, Height) ---

    private fun applyKeyboardFrameGeometry() {
        val outer = outerRoot ?: return
        val frame = keyboardFrame ?: return

        val screenWidth = resources.displayMetrics.widthPixels
        val widthPct = prefs.keyboardWidthPercent.coerceIn(
            KeyboardPreferences.MIN_WIDTH_PERCENT,
            KeyboardPreferences.MAX_WIDTH_PERCENT,
        )
        val targetWidth = if (widthPct >= 100) {
            FrameLayout.LayoutParams.MATCH_PARENT
        } else {
            (screenWidth * widthPct / 100)
        }

        val gravity = when (prefs.keyboardAlignment) {
            KeyboardPreferences.ALIGN_LEFT -> Gravity.START
            KeyboardPreferences.ALIGN_RIGHT -> Gravity.END
            else -> Gravity.CENTER_HORIZONTAL
        }

        frame.layoutParams = FrameLayout.LayoutParams(
            targetWidth,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            gravity,
        )
        outer.setPadding(0, 0, 0, navBottomInsetPx + dp(prefs.bottomOffsetDp))
        bodyHost?.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            resolveBodyHeightPx(),
        )
    }

    private fun refreshFullUi() {
        outerRoot?.setBackgroundColor(theme.background)
        keyboardFrame?.setBackgroundColor(theme.background)
        topBarHost?.setBackgroundColor(theme.toolbarBackground)
        applyKeyboardFrameGeometry()
        updateToolbarTints()
        renderBodyPanel()
        updateTopBarMode()
    }

    private fun renderBodyPanel() {
        val host = bodyHost ?: return
        host.removeAllViews()
        clipboardAdapter = null

        val view: View = when (panelMode) {
            PanelMode.KEYS -> buildKeysGridView()
            PanelMode.CLIPBOARD -> buildClipboardPanel()
            PanelMode.RESIZE -> ResizePanelView(
                context = this,
                prefs = prefs,
                theme = theme,
                listener = object : ResizePanelListener {
                    override fun onLayoutConfigChanged() {
                        applyKeyboardFrameGeometry()
                    }

                    override fun onThemeChanged(mode: String) {
                        theme = KeyboardThemeSpec.resolve(this@ImeService, mode)
                        refreshFullUi()
                    }

                    override fun onOpenFullSetup() {
                        startActivity(
                            Intent(this@ImeService, SetupActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }

                    override fun onResetDefaults() {
                        theme = KeyboardThemeSpec.resolve(this@ImeService, prefs.themeMode)
                        refreshFullUi()
                    }

                    override fun onClose() {
                        panelMode = PanelMode.KEYS
                        updateToolbarTints()
                        renderBodyPanel()
                    }
                },
            )
            PanelMode.TEXT_EDIT -> TextEditPadView(
                context = this,
                theme = theme,
                scope = serviceScope,
                listener = object : TextEditPadListener {
                    override fun onMoveCursor(keyCode: Int, selecting: Boolean) {
                        commitPendingComposing()
                        sendCursorKey(keyCode, selecting)
                    }

                    override fun onSelectAll() = performEditAction(KeyAction.EDIT_SELECT_ALL)
                    override fun onCopy() = performEditAction(KeyAction.EDIT_COPY)
                    override fun onCut() = performEditAction(KeyAction.EDIT_CUT)
                    override fun onPaste() = performEditAction(KeyAction.EDIT_PASTE)
                    override fun onMoveHome(selecting: Boolean) {
                        commitPendingComposing()
                        sendCursorKey(KeyEvent.KEYCODE_MOVE_HOME, selecting)
                    }

                    override fun onMoveEnd(selecting: Boolean) {
                        commitPendingComposing()
                        sendCursorKey(KeyEvent.KEYCODE_MOVE_END, selecting)
                    }

                    override fun onBackspace() = performBackspace()
                    override fun onClose() {
                        panelMode = PanelMode.KEYS
                        updateToolbarTints()
                        renderBodyPanel()
                    }
                },
            )
            PanelMode.EMOJI -> EmojiPanelView(
                context = this,
                prefs = prefs,
                theme = theme,
                scope = serviceScope,
                listener = object : EmojiPanelListener {
                    override fun onEmojiSelected(emoji: String) {
                        commitPendingComposing()
                        currentInputConnection?.commitText(emoji, 1)
                    }

                    override fun onBackspace() = performBackspace()
                    override fun onClose() {
                        panelMode = PanelMode.KEYS
                        updateToolbarTints()
                        renderBodyPanel()
                    }
                },
            )
        }
        host.addView(view)
    }

    // --- Zero Dead-Zone Touch Keyboard Grid ---

    private fun buildKeysGridView(): View {
        val grid = KeyGridTouchView(
            context = this,
            theme = theme,
            fontScalePercent = prefs.keyFontScalePercent,
            boldLabels = prefs.boldKeyLabels,
            spacebarSwipeAction = prefs.spacebarSwipeAction,
            scope = serviceScope,
            listener = object : KeyGridListener {
                override fun onKeyTap(spec: KeySpec) = handleKeyTap(spec)
                override fun onKeyLongPress(spec: KeySpec) = handleKeyLongPress(spec)
                override fun onSpaceModeSwipe(forward: Boolean) = cycleTypingMode(forward)
                override fun onSpaceCursorSlide(steps: Int) {
                    commitPendingComposing()
                    val code = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
                }
            },
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        val rows = KeyboardLayoutBuilder.buildRows(
            typingMode = prefs.typingMode,
            keyLayer = keyLayer,
            isShifted = isShifted,
            isCapsLocked = isCapsLocked,
            showNumberRow = prefs.showNumberRow,
            actionLabel = resolveActionLabel(),
        )
        grid.setRows(rows)
        return grid
    }

    private fun handleKeyTap(spec: KeySpec) {
        when (spec.action) {
            KeyAction.CHAR -> onKeyChar(spec.commitText, spec.directCommit)
            KeyAction.SHIFT -> handleShiftTap()
            KeyAction.BACKSPACE -> performBackspace()
            KeyAction.SYMBOLS_TOGGLE -> {
                commitPendingComposing()
                keyLayer = if (keyLayer == KeyLayer.LETTERS) KeyLayer.SYMBOLS_1 else KeyLayer.LETTERS
                renderBodyPanel()
            }
            KeyAction.SYMBOLS_PAGE -> {
                keyLayer = if (keyLayer == KeyLayer.SYMBOLS_1) KeyLayer.SYMBOLS_2 else KeyLayer.SYMBOLS_1
                renderBodyPanel()
            }
            KeyAction.VOWELS_TOGGLE -> {
                commitPendingComposing()
                keyLayer = if (keyLayer == KeyLayer.VOWELS) KeyLayer.LETTERS else KeyLayer.VOWELS
                renderBodyPanel()
            }
            KeyAction.EMOJI_PANEL -> {
                commitPendingComposing()
                panelMode = PanelMode.EMOJI
                updateToolbarTints()
                renderBodyPanel()
            }
            KeyAction.SPACE -> handleSpace()
            KeyAction.ENTER -> performEditorActionOrEnter()
            KeyAction.EDIT_COPY,
            KeyAction.EDIT_CUT,
            KeyAction.EDIT_PASTE,
            KeyAction.EDIT_SELECT_ALL,
            KeyAction.EDIT_UNDO,
            -> performEditAction(spec.action)
        }
    }

    private fun handleKeyLongPress(spec: KeySpec) {
        val lpAction = spec.longPressAction
        if (lpAction != null) {
            handleKeyTap(KeySpec(action = lpAction))
            return
        }
        val lpText = spec.longPressText
        if (!lpText.isNullOrEmpty()) {
            commitPendingComposing()
            currentInputConnection?.commitText(lpText, 1)
            if (isShifted && !isCapsLocked) {
                isShifted = false
                renderBodyPanel()
            }
        }
    }

    private fun handleShiftTap() {
        val now = System.currentTimeMillis()
        if (isShifted && now - lastShiftTapMs < 360L) {
            isCapsLocked = true
            isShifted = true
        } else if (isCapsLocked) {
            isCapsLocked = false
            isShifted = false
        } else {
            isShifted = !isShifted
        }
        lastShiftTapMs = now
        renderBodyPanel()
    }

    private fun onKeyChar(ch: String, directCommit: Boolean) {
        val ic = currentInputConnection ?: return
        if (prefs.typingMode == KeyboardPreferences.MODE_AVRO && !directCommit && keyLayer == KeyLayer.LETTERS) {
            composingRaw.append(ch)
            ic.setComposingText(BanglaPhoneticEngine.transliterate(composingRaw.toString()), 1)
            refreshCenterStrip()
        } else {
            commitPendingComposing()
            ic.commitText(ch, 1)
        }
        if (isShifted && !isCapsLocked) {
            isShifted = false
            renderBodyPanel()
        }
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        if (composingRaw.isNotEmpty()) {
            ic.commitText("${BanglaPhoneticEngine.transliterate(composingRaw.toString())} ", 1)
            composingRaw.setLength(0)
            refreshCenterStrip()
        } else {
            ic.commitText(" ", 1)
        }
    }

    private fun performBackspace() {
        val ic = currentInputConnection ?: return
        if (composingRaw.isNotEmpty()) {
            composingRaw.deleteCharAt(composingRaw.length - 1)
            val next = if (composingRaw.isEmpty()) "" else BanglaPhoneticEngine.transliterate(composingRaw.toString())
            ic.setComposingText(next, 1)
            refreshCenterStrip()
        } else {
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                ic.commitText("", 1)
            } else {
                ic.deleteSurroundingText(1, 0)
            }
        }
    }

    private fun performEditAction(action: KeyAction) {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        when (action) {
            KeyAction.EDIT_PASTE -> {
                val handled = ic.performContextMenuAction(android.R.id.paste)
                if (!handled) {
                    val clip = runCatching {
                        clipboardManager?.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(this)?.toString()
                    }.getOrNull().orEmpty()
                    if (clip.isNotEmpty()) {
                        ic.commitText(clip, 1)
                    }
                }
            }
            KeyAction.EDIT_COPY -> {
                val selected = ic.getSelectedText(0)?.toString().orEmpty()
                if (selected.isNotEmpty()) {
                    ic.performContextMenuAction(android.R.id.copy)
                    clipboardManager?.setPrimaryClip(ClipData.newPlainText("Copied", selected))
                    showTransientMessage("কপি হয়েছে", 1300L)
                } else {
                    val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
                    val after = ic.getTextAfterCursor(40, 0)?.toString().orEmpty()
                    val leftWord = before.takeLastWhile { !it.isWhitespace() }
                    val rightWord = after.takeWhile { !it.isWhitespace() }
                    val word = (leftWord + rightWord).trim()
                    if (word.isNotEmpty()) {
                        clipboardManager?.setPrimaryClip(ClipData.newPlainText("Word", word))
                        showTransientMessage("কপি হয়েছে: $word", 1400L)
                    } else {
                        showTransientMessage("কপি করার শব্দ নেই", 1200L)
                    }
                }
            }
            KeyAction.EDIT_CUT -> {
                ic.performContextMenuAction(android.R.id.cut)
                showTransientMessage("কাট হয়েছে", 1100L)
            }
            KeyAction.EDIT_SELECT_ALL -> {
                ic.performContextMenuAction(android.R.id.selectAll)
                showTransientMessage("সব সিলেক্ট হয়েছে", 1100L)
            }
            KeyAction.EDIT_UNDO -> {
                val handled = ic.performContextMenuAction(android.R.id.undo)
                if (!handled) {
                    val now = System.currentTimeMillis()
                    ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
                    ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
                }
            }
            else -> Unit
        }
    }

    private fun sendCursorKey(keyCode: Int, selecting: Boolean) {
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()
        val meta = if (selecting) KeyEvent.META_SHIFT_ON else 0
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    private fun cycleTypingMode(forward: Boolean) {
        commitPendingComposing()
        prefs.cycleTypingMode(forward)
        keyLayer = KeyLayer.LETTERS
        isShifted = false
        isCapsLocked = false
        voiceLocaleChip?.text = voiceController.currentLocale()
        updateToolbarTints()
        renderBodyPanel()
        refreshCenterStrip()
    }

    private fun commitPendingComposing() {
        if (composingRaw.isEmpty()) return
        currentInputConnection?.commitText(BanglaPhoneticEngine.transliterate(composingRaw.toString()), 1)
        composingRaw.setLength(0)
        refreshCenterStrip()
    }

    private fun performEditorActionOrEnter() {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_UNSPECIFIED
        if (action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED &&
            ic.performEditorAction(action)
        ) {
            return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun resolveActionLabel(): String =
        when (currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)) {
            EditorInfo.IME_ACTION_SEARCH -> "খুঁজুন"
            EditorInfo.IME_ACTION_SEND -> "➤"
            EditorInfo.IME_ACTION_GO -> "➜"
            EditorInfo.IME_ACTION_NEXT -> "⇥"
            EditorInfo.IME_ACTION_DONE -> "✓"
            else -> "↵"
        }

    // --- Inline Clipboard Panel (Room + TTL + Pin) ---

    private fun buildClipboardPanel(): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34))
        }
        header.addView(
            TextView(this).apply {
                text = "ক্লিপবোর্ড (${clipItems.size}) • TTL ${prefs.clipboardTtlMinutes / 60}h"
                setTextColor(theme.keyText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        header.addView(
            createSmallPill("Clear", accent = false) {
                serviceScope.launch(Dispatchers.IO) { clipboardDao.clearAllUnpinned() }
            }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6) },
        )
        header.addView(
            createSmallPill("কীবোর্ড", accent = true) {
                panelMode = PanelMode.KEYS
                updateToolbarTints()
                renderBodyPanel()
            },
        )
        wrapper.addView(header)

        val adapter = ClipboardAdapter(
            onPaste = { clip ->
                commitPendingComposing()
                currentInputConnection?.commitText(clip.content, 1)
                panelMode = PanelMode.KEYS
                updateToolbarTints()
                renderBodyPanel()
            },
            onTogglePin = { clip ->
                serviceScope.launch(Dispatchers.IO) { clipboardDao.updatePinState(clip.id, !clip.isPinned) }
            },
            onDelete = { clip ->
                serviceScope.launch(Dispatchers.IO) { clipboardDao.deleteById(clip.id) }
            },
        )
        adapter.submitList(clipItems, prefs.clipboardTtlMinutes)
        clipboardAdapter = adapter

        wrapper.addView(
            RecyclerView(this).apply {
                layoutManager = LinearLayoutManager(this@ImeService)
                this.adapter = adapter
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    topMargin = dp(4)
                }
            },
        )
        return wrapper
    }

    private fun createSmallPill(label: String, accent: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent) theme.keyActionText else theme.keyText)
            background = theme.keyDrawable(dp(14).toFloat(), if (accent) theme.accentPrimary else theme.keyBackground)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30))
            setOnClickListener {
                tapHaptic(this)
                onClick()
            }
        }

    private fun launchPermissionGate() {
        startActivity(
            Intent(this, PermissionGateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun capturePrimaryClip() {
        val text = runCatching {
            clipboardManager?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        }.getOrNull().orEmpty()
        if (text.isEmpty() || text.length > 4000) return
        serviceScope.launch(Dispatchers.IO) {
            val existing = clipboardDao.findByContent(text)
            if (existing != null) {
                clipboardDao.insert(existing.copy(createdAt = System.currentTimeMillis()))
            } else {
                clipboardDao.insert(ClipboardItem(content = text, createdAt = System.currentTimeMillis(), isPinned = false))
            }
        }
    }

    private fun resolveBodyHeightPx(): Int {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return dp(if (landscape) prefs.landscapeHeightDp else prefs.portraitHeightDp)
    }

    private fun tapHaptic(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private inner class ClipboardAdapter(
        private val onPaste: (ClipboardItem) -> Unit,
        private val onTogglePin: (ClipboardItem) -> Unit,
        private val onDelete: (ClipboardItem) -> Unit,
    ) : RecyclerView.Adapter<ClipboardAdapter.ClipHolder>() {

        private var data: List<ClipboardItem> = emptyList()
        private var ttlMinutes: Int = KeyboardPreferences.DEFAULT_CLIPBOARD_TTL_MINUTES

        @SuppressLint("NotifyDataSetChanged")
        fun submitList(items: List<ClipboardItem>, ttlMins: Int) {
            data = items
            ttlMinutes = ttlMins
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = data.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipHolder {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(6), dp(6))
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
            }
            val textCol = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val bodyTv = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val metaTv = TextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            }
            textCol.addView(bodyTv)
            textCol.addView(metaTv)
            row.addView(textCol)

            val pinBtn = TextView(parent.context).apply {
                gravity = Gravity.CENTER
                minWidth = dp(42)
                minHeight = dp(42)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
            }
            val delBtn = ImageView(parent.context).apply {
                setImageResource(R.drawable.ic_kb_close)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Delete clip"
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            }
            row.addView(pinBtn)
            row.addView(delBtn)
            return ClipHolder(row, textCol, bodyTv, metaTv, pinBtn, delBtn)
        }

        override fun onBindViewHolder(holder: ClipHolder, position: Int) {
            val item = data[position]
            holder.row.background = theme.keyDrawable(dp(10).toFloat(), theme.keyBackground, strokePx = dp(1))
            holder.bodyTv.text = item.content
            holder.bodyTv.setTextColor(theme.keyText)

            val remainingMs = (item.createdAt + ttlMinutes.toLong() * 60_000L) - System.currentTimeMillis()
            val metaText = if (item.isPinned) {
                "Pinned"
            } else {
                val mins = (remainingMs / 60_000L).coerceAtLeast(1L)
                val hrs = mins / 60L
                val remM = mins % 60L
                if (hrs > 0L) "Expires in ${hrs}h ${remM}m" else "Expires in ${remM}m"
            }
            holder.metaTv.text = metaText
            holder.metaTv.setTextColor(if (item.isPinned) theme.accentPrimary else theme.keyHintText)

            holder.pinBtn.text = if (item.isPinned) "PIN" else "Pin"
            holder.pinBtn.setTextColor(if (item.isPinned) theme.accentPrimary else theme.keyHintText)
            holder.delBtn.setColorFilter(theme.keyHintText)

            holder.textCol.setOnClickListener {
                tapHaptic(it)
                onPaste(item)
            }
            holder.pinBtn.setOnClickListener {
                tapHaptic(it)
                onTogglePin(item)
            }
            holder.delBtn.setOnClickListener {
                tapHaptic(it)
                onDelete(item)
            }
        }

        inner class ClipHolder(
            val row: LinearLayout,
            val textCol: LinearLayout,
            val bodyTv: TextView,
            val metaTv: TextView,
            val pinBtn: TextView,
            val delBtn: ImageView,
        ) : RecyclerView.ViewHolder(row)
    }
}
