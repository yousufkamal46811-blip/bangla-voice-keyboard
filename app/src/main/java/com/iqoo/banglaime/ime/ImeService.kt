package com.iqoo.banglaime.ime

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.iqoo.banglaime.clipboard.ClipboardCleanupWorker
import com.iqoo.banglaime.clipboard.ClipboardDao
import com.iqoo.banglaime.clipboard.ClipboardDatabase
import com.iqoo.banglaime.clipboard.ClipboardItem
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.ui.PermissionGateActivity
import com.iqoo.banglaime.ui.SetupActivity
import com.iqoo.banglaime.ui.VoiceWaveformView
import com.iqoo.banglaime.voice.VoiceTypingController
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ImeService : InputMethodService() {

    private enum class PanelMode { KEYS, CLIPBOARD, INLINE_SETTINGS }
    private enum class KeyLayer { LETTERS, SYMBOLS_1, SYMBOLS_2 }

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

    private val composingRaw = StringBuilder()
    private var clipItems: List<ClipboardItem> = emptyList()
    private var voiceState = VoiceTypingController.VoiceUiState()
    private var showVoiceBar = false
    private var backspaceJob: Job? = null

    private var rootLayout: LinearLayout? = null
    private var topToolbar: LinearLayout? = null
    private var clipCounterBtn: TextView? = null
    private var langChipBtn: TextView? = null
    private var settingsToggleBtn: TextView? = null
    private var composingBar: HorizontalScrollView? = null
    private var composingRow: LinearLayout? = null
    private var voiceDiagBar: LinearLayout? = null
    private var voiceEngineBadge: TextView? = null
    private var voiceWaveform: VoiceWaveformView? = null
    private var voiceDiagStatus: TextView? = null
    private var voiceDiagLangChip: TextView? = null
    private var bodyHost: FrameLayout? = null
    private var clipboardAdapter: ClipboardAdapter? = null

    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { capturePrimaryClip() }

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
                showVoiceBar = true
                voiceController.toggleListening(forceFallback = fallback)
            } else {
                voiceController.stopAll(if (prefs.isBanglaMode) "মাইক অনুমতি নেই" else "Mic denied")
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
            onUiStateChanged = { state -> renderVoiceDiagnostic(state) },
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
                updateClipboardCounterLabel()
                clipboardAdapter?.submitList(items, prefs.clipboardTtlMinutes)
            }
        }
    }

    override fun onCreateInputView(): View {
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.background)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        rootLayout = root

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(0, 0, 0, bottomInset)
            insets
        }

        root.addView(buildTopToolbar())
        root.addView(buildComposingBar())
        root.addView(buildVoiceDiagnosticBar())

        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                resolveBodyHeightPx(),
            )
        }
        bodyHost = host
        root.addView(host)

        renderBodyPanel()
        updateTopStripVisibility()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        composingRaw.setLength(0)
        panelMode = PanelMode.KEYS
        keyLayer = KeyLayer.LETTERS
        refreshFullUi()
        capturePrimaryClip()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        commitPendingComposing()
        backspaceJob?.cancel()
        if (voiceController.isActiveSession) {
            voiceController.stopAll()
        }
        showVoiceBar = false
        super.onFinishInputView(finishingInput)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        refreshFullUi()
    }

    override fun onDestroy() {
        backspaceJob?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(micPermissionReceiver) }
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        prefs.unregisterListener(prefsListener)
        voiceController.destroy()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildTopToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.toolbarBackground)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
        }
        topToolbar = bar

        val langBtn = createPillButton(if (prefs.isBanglaMode) "বাংলা" else "ENG", accent = true).apply {
            setOnClickListener {
                tapHaptic(this)
                toggleLanguage()
            }
        }
        langChipBtn = langBtn
        bar.addView(langBtn)

        val clipBtn = createPillButton("📋 ${clipItems.size}", accent = false).apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
            setOnClickListener {
                tapHaptic(this)
                panelMode = if (panelMode == PanelMode.CLIPBOARD) PanelMode.KEYS else PanelMode.CLIPBOARD
                renderBodyPanel()
            }
        }
        clipCounterBtn = clipBtn
        bar.addView(clipBtn)

        bar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })

        val micBtn = createPillButton("🎙", accent = false, minWidthDp = 48).apply {
            contentDescription = "Voice typing (tap primary, long-press fallback)"
            setOnClickListener {
                tapHaptic(this)
                pendingForceFallback = false
                showVoiceBar = true
                voiceController.toggleListening(forceFallback = false)
                updateTopStripVisibility()
            }
            setOnLongClickListener {
                tapHaptic(this)
                pendingForceFallback = true
                showVoiceBar = true
                voiceController.toggleListening(forceFallback = true)
                updateTopStripVisibility()
                true
            }
        }
        bar.addView(micBtn)

        val inlineSettingsBtn = createPillButton("🎛", accent = false, minWidthDp = 48).apply {
            contentDescription = "Inline theme and height settings"
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
            setOnClickListener {
                tapHaptic(this)
                panelMode = if (panelMode == PanelMode.INLINE_SETTINGS) PanelMode.KEYS else PanelMode.INLINE_SETTINGS
                renderBodyPanel()
            }
        }
        settingsToggleBtn = inlineSettingsBtn
        bar.addView(inlineSettingsBtn)

        return bar
    }

    private fun buildComposingBar(): View {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setBackgroundColor(theme.toolbarBackground)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        scroll.addView(row)
        composingBar = scroll
        composingRow = row
        return scroll
    }

    private fun buildVoiceDiagnosticBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setBackgroundColor(theme.toolbarBackground)
            setPadding(dp(8), dp(4), dp(6), dp(4))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        }
        voiceDiagBar = bar

        val badge = TextView(this).apply {
            text = "PRIMARY"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.keyActionText)
            setPadding(dp(7), dp(3), dp(7), dp(3))
            background = theme.keyDrawable(dp(10).toFloat(), theme.accentPrimary)
        }
        voiceEngineBadge = badge
        bar.addView(badge)

        val wave = VoiceWaveformView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(74), dp(30)).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        voiceWaveform = wave
        bar.addView(wave)

        val statusTv = TextView(this).apply {
            text = "বন্ধ • 0.0 dB"
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        voiceDiagStatus = statusTv
        bar.addView(statusTv)

        val localeChip = createPillButton(voiceController.currentLocale(), accent = false, minWidthDp = 50).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(4)
            setOnClickListener {
                tapHaptic(this)
                voiceController.switchLanguageAndRestart()
                langChipBtn?.text = if (prefs.isBanglaMode) "বাংলা" else "ENG"
            }
        }
        voiceDiagLangChip = localeChip
        bar.addView(localeChip)

        val closeBtn = createPillButton("✕", accent = false, minWidthDp = 40).apply {
            contentDescription = "Close voice diagnostic bar"
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(4)
            setOnClickListener {
                tapHaptic(this)
                voiceController.stopAll()
                showVoiceBar = false
                updateTopStripVisibility()
            }
        }
        bar.addView(closeBtn)

        return bar
    }

    private fun refreshFullUi() {
        val root = rootLayout ?: return
        root.setBackgroundColor(theme.background)
        topToolbar?.setBackgroundColor(theme.toolbarBackground)
        composingBar?.setBackgroundColor(theme.toolbarBackground)
        voiceDiagBar?.setBackgroundColor(theme.toolbarBackground)
        langChipBtn?.text = if (prefs.isBanglaMode) "বাংলা" else "ENG"
        voiceDiagLangChip?.text = voiceController.currentLocale()
        updateClipboardCounterLabel()
        bodyHost?.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            resolveBodyHeightPx(),
        )
        renderBodyPanel()
        updateTopStripVisibility()
    }

    private fun updateTopStripVisibility() {
        val voiceRunning = showVoiceBar || voiceState.isListening || voiceState.isProcessing
        val hasComposing = prefs.isBanglaMode && composingRaw.isNotEmpty()
        voiceDiagBar?.visibility = if (voiceRunning) View.VISIBLE else View.GONE
        composingBar?.visibility = if (!voiceRunning && hasComposing) View.VISIBLE else View.GONE
        if (!voiceRunning && hasComposing) {
            renderComposingCandidates()
        }
    }

    private fun renderVoiceDiagnostic(state: VoiceTypingController.VoiceUiState) {
        voiceState = state
        if (state.isListening || state.isProcessing || state.errorMessage != null) {
            showVoiceBar = true
        }
        val isFallback = state.engine == VoiceTypingController.EngineType.WHISPER_FALLBACK || state.isFallback
        voiceEngineBadge?.apply {
            text = if (isFallback) "FALLBACK PCM" else "PRIMARY"
            background = theme.keyDrawable(
                dp(10).toFloat(),
                if (isFallback) theme.accentFallback else theme.accentPrimary,
            )
        }
        voiceDiagLangChip?.text = state.localeTag
        val dbLabel = String.format(Locale.US, "%.1f dB", state.rmsDb)
        val msg = state.partialText.ifBlank { state.statusText }
        voiceDiagStatus?.text = "$msg • $dbLabel"
        if (state.isListening) {
            voiceWaveform?.pushRmsLevel(state.rmsDb, isFallback)
        } else {
            voiceWaveform?.reset()
        }
        updateTopStripVisibility()
    }

    private fun renderComposingCandidates() {
        val row = composingRow ?: return
        row.removeAllViews()
        val suggestions = BanglaPhoneticEngine.suggest(composingRaw.toString())
        suggestions.forEachIndexed { idx, candidate ->
            val chip = createPillButton(candidate, accent = idx == 0, minWidthDp = 48).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
                setOnClickListener {
                    tapHaptic(this)
                    currentInputConnection?.commitText("$candidate ", 1)
                    composingRaw.setLength(0)
                    updateTopStripVisibility()
                }
            }
            row.addView(chip)
        }
    }

    private fun renderBodyPanel() {
        val host = bodyHost ?: return
        host.removeAllViews()
        clipboardAdapter = null
        when (panelMode) {
            PanelMode.KEYS -> host.addView(buildKeysPanel())
            PanelMode.CLIPBOARD -> host.addView(buildClipboardPanel())
            PanelMode.INLINE_SETTINGS -> host.addView(buildInlineSettingsPanel())
        }
    }

    private fun buildKeysPanel(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        if (prefs.showNumberRow) {
            val nums = if (prefs.isBanglaMode) KeyboardLayouts.NUMBER_ROW_BN else KeyboardLayouts.NUMBER_ROW_EN
            container.addView(buildKeyRow(nums, weight = 0.85f, directSymbol = true, textSp = 15f))
        }

        when (keyLayer) {
            KeyLayer.LETTERS -> {
                val upper = isShifted || isCapsLocked
                container.addView(buildKeyRow(KeyboardLayouts.QWERTY_ROW_1.map { if (upper) it.uppercase() else it }, 1f))
                container.addView(buildKeyRow(KeyboardLayouts.QWERTY_ROW_2.map { if (upper) it.uppercase() else it }, 1f, insetDp = 14))
                container.addView(buildThirdRow(KeyboardLayouts.QWERTY_ROW_3.map { if (upper) it.uppercase() else it }, symbols = false))
            }
            KeyLayer.SYMBOLS_1 -> {
                container.addView(buildKeyRow(KeyboardLayouts.SYMBOLS_1_ROW_1, 1f, directSymbol = true))
                container.addView(buildKeyRow(KeyboardLayouts.SYMBOLS_1_ROW_2, 1f, insetDp = 10, directSymbol = true))
                container.addView(buildThirdRow(KeyboardLayouts.SYMBOLS_1_ROW_3, symbols = true, symToggle = "=\\<"))
            }
            KeyLayer.SYMBOLS_2 -> {
                container.addView(buildKeyRow(KeyboardLayouts.SYMBOLS_2_ROW_1, 1f, directSymbol = true))
                container.addView(buildKeyRow(KeyboardLayouts.SYMBOLS_2_ROW_2, 1f, insetDp = 10, directSymbol = true))
                container.addView(buildThirdRow(KeyboardLayouts.SYMBOLS_2_ROW_3, symbols = true, symToggle = "?123"))
            }
        }

        container.addView(buildBottomRow())
        return container
    }

    private fun buildKeyRow(
        keys: List<String>,
        weight: Float,
        insetDp: Int = 0,
        directSymbol: Boolean = false,
        textSp: Float = 17f,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(insetDp), 0, dp(insetDp), 0)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, weight)
        keys.forEach { label ->
            val hint = if (prefs.isBanglaMode && !directSymbol && keyLayer == KeyLayer.LETTERS) {
                KeyboardLayouts.BANGLA_KEY_HINTS[label]
            } else {
                null
            }
            addView(createKeyCap(label, hint, 1f, theme.keyBackground, theme.keyText, textSp) {
                onKeyChar(label, directSymbol)
            })
        }
    }

    private fun buildThirdRow(keys: List<String>, symbols: Boolean, symToggle: String = "⇧"): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)

            if (symbols) {
                addView(createKeyCap(symToggle, null, 1.45f, theme.keySpecialBackground, theme.keyText, 14f) {
                    keyLayer = if (keyLayer == KeyLayer.SYMBOLS_1) KeyLayer.SYMBOLS_2 else KeyLayer.SYMBOLS_1
                    renderBodyPanel()
                })
            } else {
                val shiftIcon = when {
                    isCapsLocked -> "⇪"
                    isShifted -> "⬆"
                    else -> "⇧"
                }
                val activeShift = isShifted || isCapsLocked
                addView(
                    createKeyCap(
                        shiftIcon,
                        null,
                        1.45f,
                        if (activeShift) theme.accentPrimary else theme.keySpecialBackground,
                        if (activeShift) theme.keyActionText else theme.keyText,
                        18f,
                    ) {
                        val now = System.currentTimeMillis()
                        if (isShifted && now - lastShiftTapMs < 380L) {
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
                    },
                )
            }

            keys.forEach { label ->
                val hint = if (!symbols && prefs.isBanglaMode) KeyboardLayouts.BANGLA_KEY_HINTS[label] else null
                addView(createKeyCap(label, hint, 1f, theme.keyBackground, theme.keyText, 17f) {
                    onKeyChar(label, symbols)
                })
            }

            addView(createBackspaceKey(1.45f))
        }

    private fun buildBottomRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.05f)

        val symBtnText = if (keyLayer == KeyLayer.LETTERS) {
            if (prefs.isBanglaMode) "?১২৩" else "?123"
        } else {
            if (prefs.isBanglaMode) "কখগ" else "ABC"
        }
        addView(createKeyCap(symBtnText, null, 1.45f, theme.keySpecialBackground, theme.keyText, 14f) {
            keyLayer = if (keyLayer == KeyLayer.LETTERS) KeyLayer.SYMBOLS_1 else KeyLayer.LETTERS
            renderBodyPanel()
        })

        addView(createKeyCap(",", null, 1f, theme.keySpecialBackground, theme.keyText, 18f) {
            commitPendingComposing()
            currentInputConnection?.commitText(",", 1)
        })

        addView(createSpacebarWithCursorSlide(4.3f))

        val dot = if (prefs.isBanglaMode && keyLayer == KeyLayer.LETTERS) "।" else "."
        addView(createKeyCap(dot, null, 1f, theme.keySpecialBackground, theme.keyText, 18f) {
            commitPendingComposing()
            currentInputConnection?.commitText(dot, 1)
        })

        addView(createKeyCap(resolveActionLabel(), null, 1.65f, theme.keyActionBackground, theme.keyActionText, 16f, bold = true) {
            performEditorActionOrEnter()
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBackspaceKey(weight: Float): View = TextView(this).apply {
        text = "⌫"
        gravity = Gravity.CENTER
        setTextColor(theme.keyText)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        background = theme.keyDrawable(dp(8).toFloat(), theme.keySpecialBackground)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        }
        setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    tapHaptic(v)
                    performBackspace()
                    backspaceJob?.cancel()
                    backspaceJob = serviceScope.launch {
                        delay(360L)
                        while (isActive) {
                            performBackspace()
                            delay(60L)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    backspaceJob?.cancel()
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createSpacebarWithCursorSlide(weight: Float): View {
        val stepPx = dp(16).toFloat()
        var downX = 0f
        var lastAnchorX = 0f
        var slidCursor = false

        return TextView(this).apply {
            text = if (prefs.isBanglaMode) "বাংলা • স্লাইড কার্সর" else "English • Slide Cursor"
            gravity = Gravity.CENTER
            setTextColor(theme.keyHintText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            background = theme.keyDrawable(dp(8).toFloat(), theme.keyBackground)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
            setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.x
                        lastAnchorX = ev.x
                        slidCursor = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val delta = ev.x - lastAnchorX
                        if (abs(delta) >= stepPx) {
                            if (!slidCursor) {
                                commitPendingComposing()
                                slidCursor = true
                            }
                            val steps = (delta / stepPx).toInt()
                            val keyCode = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                            repeat(abs(steps)) { sendDownUpKeyEvents(keyCode) }
                            lastAnchorX += steps * stepPx
                            tapHaptic(v)
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!slidCursor && abs(ev.x - downX) < stepPx) {
                            tapHaptic(v)
                            handleSpace()
                        }
                        true
                    }
                    else -> false
                }
            }
        }
    }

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
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38))
        }
        header.addView(TextView(this).apply {
            text = "Clipboard (${clipItems.size}) • TTL ${prefs.clipboardTtlMinutes / 60}h ${prefs.clipboardTtlMinutes % 60}m"
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(createPillButton("Clear", accent = false, minWidthDp = 52).apply {
            setOnClickListener {
                tapHaptic(this)
                serviceScope.launch(Dispatchers.IO) { clipboardDao.clearAllUnpinned() }
            }
        })
        header.addView(createPillButton("Keys", accent = true, minWidthDp = 56).apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
            setOnClickListener {
                tapHaptic(this)
                panelMode = PanelMode.KEYS
                renderBodyPanel()
            }
        })
        wrapper.addView(header)

        val adapter = ClipboardAdapter(
            onPaste = { clip ->
                commitPendingComposing()
                currentInputConnection?.commitText(clip.content, 1)
                panelMode = PanelMode.KEYS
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

        val recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@ImeService)
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
            }
        }
        wrapper.addView(recycler)
        return wrapper
    }

    private fun buildInlineSettingsPanel(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Theme & Height Settings"
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(createPillButton("Full Setup", accent = false, minWidthDp = 72).apply {
            setOnClickListener {
                startActivity(Intent(this@ImeService, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })
        header.addView(createPillButton("Done", accent = true, minWidthDp = 56).apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
            setOnClickListener {
                panelMode = PanelMode.KEYS
                renderBodyPanel()
            }
        })
        col.addView(header)

        // 3 Color Themes + 5th Number Row toggle
        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        listOf(
            KeyboardPreferences.THEME_DARK to "Dark",
            KeyboardPreferences.THEME_LIGHT to "Light",
            KeyboardPreferences.THEME_AMOLED to "AMOLED",
        ).forEach { (mode, label) ->
            themeRow.addView(createPillButton(label, accent = prefs.themeMode == mode, minWidthDp = 64).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
                setOnClickListener {
                    prefs.themeMode = mode
                    theme = KeyboardThemeSpec.resolve(this@ImeService, mode)
                    refreshFullUi()
                }
            })
        }
        themeRow.addView(createPillButton(if (prefs.showNumberRow) "Num: ON" else "Num: OFF", accent = prefs.showNumberRow, minWidthDp = 70).apply {
            setOnClickListener {
                prefs.showNumberRow = !prefs.showNumberRow
                renderBodyPanel()
            }
        })
        col.addView(themeRow)

        col.addView(
            buildHeightSliderRow(
                title = "Portrait Height",
                currentDp = prefs.portraitHeightDp,
                minDp = KeyboardPreferences.MIN_PORTRAIT_HEIGHT_DP,
                maxDp = KeyboardPreferences.MAX_PORTRAIT_HEIGHT_DP,
            ) { next ->
                prefs.portraitHeightDp = next
                bodyHost?.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, resolveBodyHeightPx())
            },
        )

        col.addView(
            buildHeightSliderRow(
                title = "Landscape Height",
                currentDp = prefs.landscapeHeightDp,
                minDp = KeyboardPreferences.MIN_LANDSCAPE_HEIGHT_DP,
                maxDp = KeyboardPreferences.MAX_LANDSCAPE_HEIGHT_DP,
            ) { next ->
                prefs.landscapeHeightDp = next
                bodyHost?.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, resolveBodyHeightPx())
            },
        )

        return col
    }

    private fun buildHeightSliderRow(
        title: String,
        currentDp: Int,
        minDp: Int,
        maxDp: Int,
        onChanged: (Int) -> Unit,
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val label = TextView(this).apply {
            text = "$title: ${currentDp}dp"
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        }
        val bar = SeekBar(this).apply {
            max = maxDp - minDp
            progress = (currentDp - minDp).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val dpVal = minDp + value
                    label.text = "$title: ${dpVal}dp"
                    if (fromUser) onChanged(dpVal)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        box.addView(label)
        box.addView(bar)
        return box
    }

    private fun createKeyCap(
        primary: String,
        hint: String?,
        weight: Float,
        bgColor: Int,
        textColor: Int,
        textSp: Float,
        bold: Boolean = false,
        onClick: () -> Unit,
    ): View {
        val frame = FrameLayout(this).apply {
            background = theme.keyDrawable(dp(8).toFloat(), bgColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
            setOnClickListener {
                tapHaptic(this)
                onClick()
            }
        }
        frame.addView(TextView(this).apply {
            text = primary
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        })
        if (!hint.isNullOrEmpty()) {
            frame.addView(TextView(this).apply {
                text = hint
                setTextColor(theme.keyHintText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                setPadding(0, dp(2), dp(4), 0)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END,
                )
            })
        }
        return frame
    }

    private fun createPillButton(label: String, accent: Boolean, minWidthDp: Int = 56): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            minWidth = dp(minWidthDp)
            minHeight = dp(36)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent) theme.keyActionText else theme.keyText)
            background = theme.keyDrawable(
                dp(18).toFloat(),
                if (accent) theme.accentPrimary else theme.keyBackground,
            )
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36))
        }

    private fun onKeyChar(ch: String, directSymbol: Boolean) {
        val ic = currentInputConnection ?: return
        if (prefs.isBanglaMode && !directSymbol && keyLayer == KeyLayer.LETTERS) {
            composingRaw.append(ch)
            ic.setComposingText(BanglaPhoneticEngine.transliterate(composingRaw.toString()), 1)
            updateTopStripVisibility()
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
            updateTopStripVisibility()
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
            updateTopStripVisibility()
        } else {
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) ic.commitText("", 1) else ic.deleteSurroundingText(1, 0)
        }
    }

    private fun performEditorActionOrEnter() {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_UNSPECIFIED
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED && ic.performEditorAction(action)) {
            return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun resolveActionLabel(): String =
        when (currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)) {
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_SEND -> "➤"
            EditorInfo.IME_ACTION_GO -> "➜"
            EditorInfo.IME_ACTION_NEXT -> "⇥"
            EditorInfo.IME_ACTION_DONE -> "✓"
            else -> "↵"
        }

    private fun commitPendingComposing() {
        if (composingRaw.isEmpty()) return
        currentInputConnection?.commitText(BanglaPhoneticEngine.transliterate(composingRaw.toString()), 1)
        composingRaw.setLength(0)
        updateTopStripVisibility()
    }

    private fun toggleLanguage() {
        commitPendingComposing()
        prefs.isBanglaMode = !prefs.isBanglaMode
        langChipBtn?.text = if (prefs.isBanglaMode) "বাংলা" else "ENG"
        voiceDiagLangChip?.text = voiceController.currentLocale()
        renderBodyPanel()
    }

    private fun launchPermissionGate() {
        startActivity(
            Intent(this, PermissionGateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun capturePrimaryClip() {
        val text = runCatching {
            clipboardManager?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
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

    private fun updateClipboardCounterLabel() {
        clipCounterBtn?.text = "📋 ${clipItems.size}"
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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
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
                minWidth = dp(44)
                minHeight = dp(44)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            }
            val delBtn = TextView(parent.context).apply {
                text = "✕"
                gravity = Gravity.CENTER
                minWidth = dp(44)
                minHeight = dp(44)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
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
                "📌 Pinned • Permanent"
            } else if (remainingMs <= 0L) {
                "⏳ Expiring soon"
            } else {
                val mins = remainingMs / 60_000L
                val hrs = mins / 60L
                val remM = mins % 60L
                if (hrs > 0L) "⏳ ${hrs}h ${remM}m left" else "⏳ ${remM}m left"
            }
            holder.metaTv.text = metaText
            holder.metaTv.setTextColor(if (item.isPinned) theme.accentPrimary else theme.keyHintText)

            holder.pinBtn.text = if (item.isPinned) "📌" else "📍"
            holder.pinBtn.background = theme.keyDrawable(dp(12).toFloat(), Color.TRANSPARENT)
            holder.delBtn.setTextColor(theme.keyHintText)
            holder.delBtn.background = theme.keyDrawable(dp(12).toFloat(), Color.TRANSPARENT)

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
            val delBtn: TextView,
        ) : RecyclerView.ViewHolder(row)
    }
}
