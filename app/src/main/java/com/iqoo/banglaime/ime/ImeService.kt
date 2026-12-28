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
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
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
import com.iqoo.banglaime.clipboard.ClipboardRepository
import com.iqoo.banglaime.phonetic.BanglaPhoneticEngine
import com.iqoo.banglaime.prediction.SmartSuggestionEngine
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.ui.BanglaSticker
import com.iqoo.banglaime.ui.EmojiPanelListener
import com.iqoo.banglaime.ui.EmojiPanelView
import com.iqoo.banglaime.ui.PermissionGateActivity
import com.iqoo.banglaime.ui.ResizePanelListener
import com.iqoo.banglaime.ui.ResizePanelView
import com.iqoo.banglaime.ui.SetupActivity
import com.iqoo.banglaime.ui.SilentFrameLayout
import com.iqoo.banglaime.ui.SilentHorizontalScrollView
import com.iqoo.banglaime.ui.SilentImageView
import com.iqoo.banglaime.ui.SilentLinearLayout
import com.iqoo.banglaime.ui.SilentRecyclerView
import com.iqoo.banglaime.ui.SilentTextView
import com.iqoo.banglaime.ui.StickerSender
import com.iqoo.banglaime.ui.TextEditPadListener
import com.iqoo.banglaime.ui.TextEditPadView
import com.iqoo.banglaime.ui.VoiceWaveformView
import com.iqoo.banglaime.ui.muteAllClickSoundsRecursively
import com.iqoo.banglaime.ui.performKeyboardHaptic
import com.iqoo.banglaime.voice.GeminiProofreader
import com.iqoo.banglaime.voice.VoiceTypingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.BreakIterator

class ImeService : InputMethodService() {

    private enum class PanelMode { KEYS, CLIPBOARD, RESIZE, TEXT_EDIT, EMOJI }

    private lateinit var prefs: KeyboardPreferences
    private lateinit var clipboardDao: ClipboardDao
    private lateinit var clipboardRepo: ClipboardRepository
    private lateinit var voiceController: VoiceTypingController
    private lateinit var suggestionEngine: SmartSuggestionEngine
    private val silentContext: Context by lazy { ContextThemeWrapper(this, R.style.SilentImeTheme) }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var theme: KeyboardThemeSpec = KeyboardThemeSpec.dark()
    private var panelMode = PanelMode.KEYS
    private var keyLayer = KeyLayer.LETTERS
    private var banglaDigitsActive = true
    private var temporaryEnglishOverride = false
    private var suggestionsDisabled = false
    private var manualToolsOverride = false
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

    private var quickPasteText: String? = null
    private var quickPasteExpiresAtMs: Long = 0L
    private var lastCapturedClipText: String? = null

    private var cachedKeysGrid: KeyGridTouchView? = null
    private var cachedGridConfigKey: String = ""
    private var cachedGridLayoutKey: String = ""

    private var outerRoot: FrameLayout? = null
    private var keyboardFrame: LinearLayout? = null
    private var topBarHost: FrameLayout? = null
    private var normalTopBar: LinearLayout? = null
    private var voiceTopBar: LinearLayout? = null
    private var idleLeftTools: LinearLayout? = null
    private var idleRightTools: LinearLayout? = null
    private var toolsToggleBtn: TextView? = null
    private var textEditBtn: ImageView? = null
    private var aiProofreadIconBtn: TextView? = null
    private var centerStripRow: LinearLayout? = null
    private var clipCountText: TextView? = null
    private var clipIconView: ImageView? = null
    private var resizeIconView: ImageView? = null
    private var micIconView: ImageView? = null

    private var voiceEngineBadge: TextView? = null
    private var voiceWaveform: VoiceWaveformView? = null
    private var voiceStatusText: TextView? = null
    private var voiceLocaleChip: TextView? = null
    private var voiceDoneBtn: TextView? = null
    private var bodyHost: FrameLayout? = null
    private var clipboardAdapter: ClipboardAdapter? = null

    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { capturePrimaryClip() }

    private val clearTransientStatusRunnable = Runnable {
        transientStatus = null
        refreshCenterStrip()
    }

    private val expireQuickPasteRunnable = Runnable {
        quickPasteText = null
        quickPasteExpiresAtMs = 0L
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
                showTransientMessage(
                    if (prefs.isBanglaMode) "মাইক অনুমতি নেই" else "Mic permission denied",
                    2000L,
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPreferences(this)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        suggestionEngine = SmartSuggestionEngine(this)
        clipboardDao = ClipboardDatabase.getInstance(this).clipboardDao()
        clipboardRepo = ClipboardRepository(clipboardDao)
        ClipboardCleanupWorker.schedulePeriodicCleanup(this)

        voiceController = VoiceTypingController(
            context = this,
            prefs = prefs,
            onRequestMicPermission = { launchPermissionGate() },
            onCommitText = { text ->
                mainHandler.post {
                    val clean = text.trim()
                    if (clean.isNotEmpty()) {
                        commitPendingComposing()
                        val liveIc = currentInputConnection
                        if (liveIc != null) {
                            liveIc.finishComposingText()
                            val charBefore = liveIc.getTextBeforeCursor(1, 0)?.lastOrNull()
                            val smartText = formatSmartVoiceCommit(clean, charBefore)
                            liveIc.commitText("$smartText ", 1)
                        }
                    }
                }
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
        cachedKeysGrid = null
        cachedGridConfigKey = ""
        cachedGridLayoutKey = ""

        val outer = SilentFrameLayout(silentContext).apply {
            isSoundEffectsEnabled = false
            setBackgroundColor(theme.background)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        outerRoot = outer

        val frame = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.VERTICAL
            isSoundEffectsEnabled = false
            setBackgroundColor(theme.background)
        }
        keyboardFrame = frame
        outer.addView(frame)

        ViewCompat.setOnApplyWindowInsetsListener(outer) { _, insets ->
            val navBarsBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val gestureBottom = insets.getInsets(WindowInsetsCompat.Type.systemGestures()).bottom
            val resolvedBottom = maxOf(navBarsBottom, if (navBarsBottom == 0) gestureBottom else 0)
            if (resolvedBottom != navBottomInsetPx) {
                navBottomInsetPx = resolvedBottom
                applyKeyboardFrameGeometry()
            }
            insets
        }
        outer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ViewCompat.requestApplyInsets(v)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })

        frame.addView(buildSingleTopBar())

        val host = SilentFrameLayout(silentContext).apply {
            isSoundEffectsEnabled = false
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
        outer.muteAllClickSoundsRecursively()
        window?.window?.decorView?.muteAllClickSoundsRecursively()
        return outer
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        theme = KeyboardThemeSpec.resolve(this, prefs.themeMode)
        composingRaw.setLength(0)
        panelMode = PanelMode.KEYS
        isShifted = false
        isCapsLocked = false

        val sensitiveField = isPasswordField(info)
        val emailOrUrlField = isEmailOrUrlField(info)
        val numericField = isNumericField(info)

        // Never mutate prefs.typingMode; apply temporary English protection only for this field
        temporaryEnglishOverride = sensitiveField || emailOrUrlField
        // Suggestions stay ACTIVE in search/web/filter/NO_SUGGESTIONS fields; disabled ONLY on passwords
        suggestionsDisabled = sensitiveField
        manualToolsOverride = false
        if (numericField) {
            keyLayer = KeyLayer.NUMPAD
            banglaDigitsActive = false
        } else {
            keyLayer = KeyLayer.LETTERS
            banglaDigitsActive = if (temporaryEnglishOverride) false else prefs.isBanglaMode
        }

        showVoiceStrip = false
        transientStatus = null
        outerRoot?.let { ViewCompat.requestApplyInsets(it) }
        window?.window?.decorView?.muteAllClickSoundsRecursively()
        refreshFullUi()
        capturePrimaryClip()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        window?.window?.decorView?.muteAllClickSoundsRecursively()
        outerRoot?.muteAllClickSoundsRecursively()
        // Android 10+: capture text copied while keyboard was closed
        capturePrimaryClip()
        serviceScope.launch(Dispatchers.IO) {
            clipboardRepo.deleteExpiredUnpinned(prefs.clipboardTtlMinutes)
        }
    }

    override fun onWindowHidden() {
        mainHandler.removeCallbacks(hideVoiceStripRunnable)
        mainHandler.removeCallbacks(clearTransientStatusRunnable)
        proofreadJob?.cancel()
        if (voiceController.isActiveSession || showVoiceStrip) {
            voiceController.stopAll()
            showVoiceStrip = false
            updateTopBarMode()
        }
        super.onWindowHidden()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (composingRaw.isNotEmpty() &&
            shouldClearComposingOnSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        ) {
            composingRaw.setLength(0)
            manualToolsOverride = false
        }
        if (panelMode == PanelMode.KEYS && !showVoiceStrip && !voiceState.isListening && !voiceState.isProcessing) {
            refreshCenterStrip()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // Clear composing state cleanly so WhatsApp Send never leaves ghost/duplicate Avro words
        if (composingRaw.isNotEmpty()) {
            currentInputConnection?.finishComposingText()
            composingRaw.setLength(0)
            refreshCenterStrip()
        }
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
        outerRoot?.let { ViewCompat.requestApplyInsets(it) }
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

    // --- Single Sleek 42dp Auto-Expanding Suggestion Top Bar ---

    private fun buildSingleTopBar(): View {
        val host = SilentFrameLayout(silentContext).apply {
            isSoundEffectsEnabled = false
            setBackgroundColor(theme.toolbarBackground)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(TOP_BAR_HEIGHT_DP))
        }
        topBarHost = host

        host.addView(buildNormalTopBar())
        host.addView(buildVoiceTopBar())
        return host
    }

    private fun buildNormalTopBar(): View {
        val bar = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isSoundEffectsEnabled = false
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        normalTopBar = bar

        // Compact ⊞ toggle button shown on far left ONLY during active word-typing
        val gridToggle = SilentTextView(silentContext).apply {
            text = "⊞"
            gravity = Gravity.CENTER
            contentDescription = "Toggle toolbar icons"
            isSoundEffectsEnabled = false
            visibility = View.GONE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.keyHintText)
            background = theme.keyDrawable(dp(15).toFloat(), Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(34)).apply { marginEnd = dp(2) }
            setOnClickListener {
                tapHaptic(this)
                manualToolsOverride = !manualToolsOverride
                refreshCenterStrip()
            }
        }
        toolsToggleBtn = gridToggle
        bar.addView(gridToggle)

        // Idle left tools: compact [T] and [✨] (hidden during active word-typing)
        val leftTools = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isSoundEffectsEnabled = false
        }
        val tBtn = createToolbarIconButton(R.drawable.ic_kb_text_edit, "Text editing pad", sizeDp = 32) {
            panelMode = if (panelMode == PanelMode.TEXT_EDIT) PanelMode.KEYS else PanelMode.TEXT_EDIT
            renderBodyPanel()
            updateToolbarTints()
        }
        textEditBtn = tBtn
        leftTools.addView(tBtn)

        val aiIcon = SilentTextView(silentContext).apply {
            text = "✨"
            gravity = Gravity.CENTER
            contentDescription = "AI proofread"
            isSoundEffectsEnabled = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = theme.keyDrawable(dp(16).toFloat(), Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(34))
            setOnClickListener {
                tapHaptic(this)
                if (temporaryEnglishOverride) {
                    showTransientMessage("পাসওয়ার্ড/ইমেইল ফিল্ডে বন্ধ", 1200L)
                } else {
                    triggerManualAiProofread()
                }
            }
        }
        aiProofreadIconBtn = aiIcon
        leftTools.addView(aiIcon)
        idleLeftTools = leftTools
        bar.addView(leftTools)

        // Center: 3 equal-width suggestion slots (or quick-paste chip / transient status)
        val stripRow = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isSoundEffectsEnabled = false
            setPadding(dp(2), 0, dp(2), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        centerStripRow = stripRow
        bar.addView(stripRow)

        // Idle right tools: Clipboard counter + Settings/Resize (collapsed during active word-typing)
        val rightTools = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isSoundEffectsEnabled = false
        }
        val clipGroup = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isSoundEffectsEnabled = false
            setPadding(dp(4), 0, dp(4), 0)
            contentDescription = "Clipboard history"
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34))
            background = theme.keyDrawable(dp(16).toFloat(), Color.TRANSPARENT)
            setOnClickListener {
                tapHaptic(this)
                panelMode = if (panelMode == PanelMode.CLIPBOARD) PanelMode.KEYS else PanelMode.CLIPBOARD
                renderBodyPanel()
                updateToolbarTints()
            }
        }
        val cIcon = SilentImageView(silentContext).apply {
            setImageResource(R.drawable.ic_kb_clipboard)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        }
        val cCount = SilentTextView(silentContext).apply {
            text = clipItems.size.toString()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(2), 0, 0, 0)
        }
        clipIconView = cIcon
        clipCountText = cCount
        clipGroup.addView(cIcon)
        clipGroup.addView(cCount)
        rightTools.addView(clipGroup)

        val rBtn = createToolbarIconButton(R.drawable.ic_kb_resize, "Size and settings", sizeDp = 32) {
            panelMode = if (panelMode == PanelMode.RESIZE) PanelMode.KEYS else PanelMode.RESIZE
            renderBodyPanel()
            updateToolbarTints()
        }
        resizeIconView = rBtn
        rightTools.addView(rBtn)
        idleRightTools = rightTools
        bar.addView(rightTools)

        // Far right: Always-visible Mic button (34dp)
        val mBtn = createToolbarIconButton(R.drawable.ic_kb_mic, "Voice typing", sizeDp = 34) {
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
        val bar = SilentLinearLayout(silentContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            isSoundEffectsEnabled = false
            setPadding(dp(6), 0, dp(4), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        voiceTopBar = bar

        val badge = SilentTextView(silentContext).apply {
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

        val wave = VoiceWaveformView(silentContext).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(26)).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        voiceWaveform = wave
        bar.addView(wave)

        val status = SilentTextView(silentContext).apply {
            text = "শুনছি..."
            setTextColor(theme.keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        voiceStatusText = status
        bar.addView(status)

        val localeChip = SilentTextView(silentContext).apply {
            text = voiceController.currentLocale()
            gravity = Gravity.CENTER
            isSoundEffectsEnabled = false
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
                cachedGridLayoutKey = ""
                renderBodyPanel()
            }
        }
        voiceLocaleChip = localeChip
        bar.addView(localeChip)

        val doneBtn = SilentTextView(silentContext).apply {
            text = "✓"
            gravity = Gravity.CENTER
            contentDescription = "Done speaking and transcribe"
            isSoundEffectsEnabled = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = theme.keyDrawable(dp(15).toFloat(), 0xFF10B981.toInt())
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(30)).apply {
                marginStart = dp(5)
                marginEnd = dp(2)
            }
            setOnClickListener {
                tapHaptic(this)
                voiceController.stopAndTranscribe()
            }
        }
        voiceDoneBtn = doneBtn
        bar.addView(doneBtn)

        val closeBtn = createToolbarIconButton(R.drawable.ic_kb_close, "Cancel voice", sizeDp = 34) {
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
        sizeDp: Int = 34,
        onClick: () -> Unit,
    ): ImageView = SilentImageView(silentContext).apply {
        setImageResource(iconRes)
        setColorFilter(theme.keyText)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = desc
        isSoundEffectsEnabled = false
        val pad = dp(6)
        setPadding(pad, pad, pad, pad)
        background = theme.keyDrawable(dp(16).toFloat(), Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(34))
        setOnClickListener {
            tapHaptic(this)
            onClick()
        }
    }

    private fun updateToolbarTints() {
        textEditBtn?.setColorFilter(if (panelMode == PanelMode.TEXT_EDIT) theme.accentPrimary else theme.keyText)
        aiProofreadIconBtn?.alpha = if (temporaryEnglishOverride) 0.4f else 1f
        clipIconView?.setColorFilter(if (panelMode == PanelMode.CLIPBOARD) theme.accentPrimary else theme.keyText)
        clipCountText?.setTextColor(if (panelMode == PanelMode.CLIPBOARD) theme.accentPrimary else theme.keyHintText)
        resizeIconView?.setColorFilter(if (panelMode == PanelMode.RESIZE) theme.accentPrimary else theme.keyText)
        micIconView?.setColorFilter(if (voiceState.isListening) theme.accentPrimary else theme.keyText)
        toolsToggleBtn?.setTextColor(if (manualToolsOverride) theme.accentPrimary else theme.keyHintText)
    }

    private fun updateTopBarMode() {
        val showVoice = showVoiceStrip || voiceState.isListening || voiceState.isProcessing
        voiceTopBar?.visibility = if (showVoice) View.VISIBLE else View.GONE
        normalTopBar?.visibility = if (showVoice) View.GONE else View.VISIBLE
        if (!showVoice) {
            refreshCenterStrip()
        }
    }

    private data class ActiveWordContext(
        val activeWord: String = "",
        val previousWord: String = "",
        val isAvroComposing: Boolean = false,
        val isWordTyping: Boolean = false,
    )

    private fun resolveActiveWordContext(): ActiveWordContext {
        if (suggestionsDisabled) return ActiveWordContext()
        val mode = effectiveTypingMode()
        val ic = currentInputConnection
        val before = ic?.getTextBeforeCursor(64, 0)?.toString().orEmpty()

        if (mode == KeyboardPreferences.MODE_AVRO && composingRaw.isNotEmpty()) {
            val raw = composingRaw.toString()
            val prevText = before.removeSuffix(BanglaPhoneticEngine.transliterate(raw)).trimEnd()
            val prevWord = prevText.takeLastWhile { !it.isWhitespace() && it !in PUNCTUATION_AUTO_COMMIT }
            return ActiveWordContext(
                activeWord = raw,
                previousWord = prevWord,
                isAvroComposing = true,
                isWordTyping = true,
            )
        }

        if (before.isEmpty()) return ActiveWordContext()
        val lastChar = before.last()
        val isWordChar = lastChar.isLetter() || lastChar in '\u0980'..'\u09FF' || lastChar == '\''
        if (isWordChar) {
            val trailing = before.takeLastWhile {
                it.isLetter() || it in '\u0980'..'\u09FF' || it == '\''
            }
            val prevText = before.dropLast(trailing.length).trimEnd()
            val prevWord = prevText.takeLastWhile { !it.isWhitespace() && it !in PUNCTUATION_AUTO_COMMIT }
            if (trailing.isNotEmpty()) {
                return ActiveWordContext(
                    activeWord = trailing,
                    previousWord = prevWord,
                    isAvroComposing = false,
                    isWordTyping = true,
                )
            }
        }

        val prevWord = before.trimEnd().takeLastWhile { !it.isWhitespace() && it !in PUNCTUATION_AUTO_COMMIT }
        return ActiveWordContext(previousWord = prevWord)
    }

    private fun refreshCenterStrip() {
        val row = centerStripRow ?: return
        row.removeAllViews()

        val status = transientStatus
        if (!status.isNullOrBlank()) {
            setToolbarExpandedForTyping(expand = false)
            row.addView(
                SilentTextView(silentContext).apply {
                    text = status
                    gravity = Gravity.CENTER_VERTICAL
                    setTextColor(theme.accentPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(4), 0, dp(4), 0)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                    )
                },
            )
            return
        }

        if (suggestionsDisabled) {
            setToolbarExpandedForTyping(expand = false)
            return
        }

        val ctx = resolveActiveWordContext()
        val shouldExpand = ctx.isWordTyping && !manualToolsOverride
        setToolbarExpandedForTyping(expand = shouldExpand)

        // Show compact quick-paste chip ONLY in Idle state when fresh clipboard item exists
        val freshClip = if (!ctx.isWordTyping) {
            quickPasteText?.takeIf {
                it.isNotBlank() && System.currentTimeMillis() < quickPasteExpiresAtMs
            }
        } else {
            null
        }
        if (freshClip != null) {
            val compactPreview = freshClip.take(60).replace('\n', ' ').trim().let {
                if (it.length > 16) "${it.take(15)}…" else it
            }
            row.addView(
                SilentTextView(silentContext).apply {
                    text = "📋 $compactPreview"
                    gravity = Gravity.CENTER
                    isSoundEffectsEnabled = false
                    setTextColor(theme.keyActionText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(10), dp(3), dp(10), dp(3))
                    background = theme.keyDrawable(dp(14).toFloat(), theme.accentPrimary)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(28),
                    ).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                    setOnClickListener {
                        tapHaptic(this)
                        val ic = currentInputConnection
                        if (ic != null) {
                            commitPendingComposing()
                            ic.finishComposingText()
                            ic.commitText(freshClip, 1)
                        }
                        quickPasteText = null
                        quickPasteExpiresAtMs = 0L
                        mainHandler.removeCallbacks(expireQuickPasteRunnable)
                        showTransientMessage("পেস্ট হয়েছে", 1200L)
                    }
                },
            )
            return
        }

        val mode = effectiveTypingMode()
        val candidates = if (ctx.isWordTyping) {
            when {
                ctx.isAvroComposing -> suggestionEngine.suggestAvro(ctx.activeWord)
                mode == KeyboardPreferences.MODE_ENGLISH -> suggestionEngine.suggestEnglish(ctx.activeWord)
                else -> suggestionEngine.suggestBanglaDirect(ctx.activeWord)
            }
        } else {
            suggestionEngine.suggestNextWord(mode, ctx.previousWord)
        }

        val triplet = suggestionEngine.toTriplet(candidates, isWordCompletion = ctx.isWordTyping)
        val slots = listOf(triplet.left, triplet.center, triplet.right)
        val textSizeSp = if (shouldExpand) 15f else 13f

        slots.forEachIndexed { idx, word ->
            if (idx > 0) {
                row.addView(
                    View(silentContext).apply {
                        setBackgroundColor(theme.borderColor)
                        alpha = 0.45f
                        layoutParams = LinearLayout.LayoutParams(dp(1), dp(18))
                    },
                )
            }
            val isPrimary = idx == 1
            row.addView(
                SilentTextView(silentContext).apply {
                    text = word
                    gravity = Gravity.CENTER
                    isSoundEffectsEnabled = false
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                    typeface = if (isPrimary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setTextColor(if (isPrimary && shouldExpand) theme.accentPrimary else theme.keyText)
                    setPadding(dp(4), 0, dp(4), 0)
                    background = if (word.isNotBlank()) {
                        theme.keyDrawable(dp(8).toFloat(), Color.TRANSPARENT)
                    } else {
                        null
                    }
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    if (word.isNotBlank()) {
                        setOnClickListener {
                            tapHaptic(this)
                            applySuggestion(word, ctx, mode)
                        }
                    }
                },
            )
        }
    }

    private fun setToolbarExpandedForTyping(expand: Boolean) {
        toolsToggleBtn?.visibility = if (expand) View.VISIBLE else View.GONE
        toolsToggleBtn?.setTextColor(if (manualToolsOverride) theme.accentPrimary else theme.keyHintText)
        idleLeftTools?.visibility = if (expand) View.GONE else View.VISIBLE
        idleRightTools?.visibility = if (expand) View.GONE else View.VISIBLE
    }

    private fun applySuggestion(word: String, ctx: ActiveWordContext, mode: String) {
        val ic = currentInputConnection ?: return
        if (!suggestionsDisabled) {
            suggestionEngine.learnWord(mode, ctx.previousWord, word)
        }
        when {
            ctx.isAvroComposing -> {
                ic.commitText("$word ", 1)
                composingRaw.setLength(0)
            }
            ctx.isWordTyping && ctx.activeWord.isNotEmpty() -> {
                ic.beginBatchEdit()
                ic.finishComposingText()
                ic.deleteSurroundingText(ctx.activeWord.length, 0)
                ic.commitText("$word ", 1)
                ic.endBatchEdit()
            }
            else -> {
                val charBefore = ic.getTextBeforeCursor(1, 0)?.lastOrNull()
                val prefix = if (charBefore != null && !charBefore.isWhitespace()) " " else ""
                ic.commitText("$prefix$word ", 1)
            }
        }
        manualToolsOverride = false
        refreshCenterStrip()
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

        val isGemini = state.engine == VoiceTypingController.EngineType.GEMINI_AUDIO
        val isFallback = state.engine == VoiceTypingController.EngineType.WHISPER_FALLBACK ||
            (!isGemini && state.isFallback)
        voiceEngineBadge?.apply {
            text = when {
                isGemini -> "✨ GEMINI"
                isFallback -> "WHISPER"
                else -> "VOICE"
            }
            background = theme.keyDrawable(
                dp(8).toFloat(),
                if (isFallback) theme.accentFallback else theme.accentPrimary,
            )
        }
        voiceLocaleChip?.text = state.localeTag
        voiceStatusText?.apply {
            text = state.partialText.ifBlank { state.statusText }
            setTextColor(if (state.errorMessage != null) 0xFFFCA5A5.toInt() else theme.keyText)
        }
        voiceDoneBtn?.visibility = if (state.isListening) View.VISIBLE else View.GONE

        if (state.isListening) {
            voiceWaveform?.pushRmsLevel(state.rmsDb, isFallback)
        } else {
            voiceWaveform?.reset()
        }

        updateTopBarMode()
        updateToolbarTints()

        // Keep errors visible for 4 full seconds; return cleanly after completion
        if (!state.isListening && !state.isProcessing && showVoiceStrip) {
            val delayMs = if (state.errorMessage != null) 4_000L else 1_600L
            mainHandler.postDelayed(hideVoiceStripRunnable, delayMs)
        }
    }

    // --- Manual Typed-Text Gemini AI Proofread ("✨ বানান") ---

    private fun triggerManualAiProofread() {
        commitPendingComposing()
        val ic = currentInputConnection ?: return
        ic.finishComposingText()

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
        transientStatus = "⏳ Gemini বানান ঠিক করছে..."
        mainHandler.removeCallbacks(clearTransientStatusRunnable)
        refreshCenterStrip()

        proofreadJob = serviceScope.launch {
            val result = GeminiProofreader.proofread(targetText, prefs)
            val corrected = result.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            if (corrected != null) {
                val liveIc = currentInputConnection
                if (liveIc != null) {
                    liveIc.finishComposingText()
                    liveIc.beginBatchEdit()
                    if (replaceSelection) {
                        liveIc.commitText(corrected, 1)
                    } else {
                        val leadingSpaces = targetText.takeWhile { it == ' ' }
                        val trailingSpace = if (targetText.endsWith(" ")) " " else ""
                        liveIc.deleteSurroundingText(replaceCountBeforeCursor, 0)
                        liveIc.commitText("$leadingSpaces$corrected$trailingSpace", 1)
                    }
                    liveIc.endBatchEdit()
                }
                showTransientMessage("✅ লেখা হয়েছে", 1600L)
            } else {
                showTransientMessage(
                    GeminiProofreader.formatShortUiError(result.exceptionOrNull()),
                    4_000L,
                )
            }
        }
    }

    // --- Geometry (Width, Horizontal Alignment, Bottom Offset, Height, Navigation Bar Inset) ---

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

        val fallbackInset = if (navBottomInsetPx == 0) {
            window?.window?.decorView?.let { decor ->
                ViewCompat.getRootWindowInsets(decor)
                    ?.getInsets(WindowInsetsCompat.Type.navigationBars())
                    ?.bottom
            } ?: 0
        } else {
            navBottomInsetPx
        }
        outer.setPadding(0, 0, 0, fallbackInset + dp(prefs.bottomOffsetDp))
        bodyHost?.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            resolveBodyHeightPx(),
        )
    }

    private fun refreshFullUi() {
        outerRoot?.apply {
            isSoundEffectsEnabled = false
            setBackgroundColor(theme.background)
        }
        keyboardFrame?.apply {
            isSoundEffectsEnabled = false
            setBackgroundColor(theme.background)
        }
        topBarHost?.apply {
            isSoundEffectsEnabled = false
            setBackgroundColor(theme.toolbarBackground)
        }
        applyKeyboardFrameGeometry()
        updateToolbarTints()
        renderBodyPanel()
        updateTopBarMode()
        outerRoot?.muteAllClickSoundsRecursively()
    }

    private fun renderBodyPanel() {
        val host = bodyHost ?: return

        if (panelMode == PanelMode.KEYS) {
            clipboardAdapter = null
            val grid = obtainOrUpdateKeysGridView()
            if (host.childCount != 1 || host.getChildAt(0) !== grid) {
                host.removeAllViews()
                host.addView(grid)
            }
            host.muteAllClickSoundsRecursively()
            return
        }

        host.removeAllViews()
        clipboardAdapter = null

        val view: View = when (panelMode) {
            PanelMode.KEYS -> obtainOrUpdateKeysGridView()
            PanelMode.CLIPBOARD -> buildClipboardPanel()
            PanelMode.RESIZE -> ResizePanelView(
                context = silentContext,
                prefs = prefs,
                theme = theme,
                listener = object : ResizePanelListener {
                    override fun onLayoutConfigChanged() {
                        cachedKeysGrid?.updateHapticEnabled(prefs.hapticFeedbackEnabled)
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
                context = silentContext,
                theme = theme,
                hapticEnabled = prefs.hapticFeedbackEnabled,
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
                context = silentContext,
                prefs = prefs,
                theme = theme,
                scope = serviceScope,
                listener = object : EmojiPanelListener {
                    override fun onEmojiSelected(emoji: String) {
                        commitPendingComposing()
                        currentInputConnection?.commitText(emoji, 1)
                    }

                    override fun onStickerSelected(sticker: BanglaSticker) {
                        commitPendingComposing()
                        currentInputConnection?.finishComposingText()
                        val result = StickerSender.sendSticker(
                            context = this@ImeService,
                            editorInfo = currentInputEditorInfo,
                            ic = currentInputConnection,
                            sticker = sticker,
                        )
                        if (result == StickerSender.SendResult.SENT_IMAGE) {
                            showTransientMessage("🎭 স্টিকার পাঠানো হয়েছে", 1300L)
                        }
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
        host.muteAllClickSoundsRecursively()
    }

    // --- Zero Dead-Zone Touch Keyboard Grid (Reused for Instant Reopen) ---

    private fun obtainOrUpdateKeysGridView(): KeyGridTouchView {
        val configKey = "${theme.background}|${theme.keyBackground}|${theme.accentPrimary}|${prefs.keyFontScalePercent}|${prefs.boldKeyLabels}"
        var grid = cachedKeysGrid
        if (grid == null || cachedGridConfigKey != configKey) {
            grid = KeyGridTouchView(
                context = silentContext,
                theme = theme,
                fontScalePercent = prefs.keyFontScalePercent,
                boldLabels = prefs.boldKeyLabels,
                hapticEnabled = prefs.hapticFeedbackEnabled,
                scope = serviceScope,
                listener = object : KeyGridListener {
                    override fun onKeyTap(spec: KeySpec) = handleKeyTap(spec)
                    override fun onKeyLongPress(spec: KeySpec) = handleKeyLongPress(spec)
                    override fun onBackspaceWord() = performBackspaceWord()
                    override fun onSpaceModeSwipe(forward: Boolean) {
                        if (temporaryEnglishOverride) {
                            showTransientMessage("পাসওয়ার্ড/ইমেইল ফিল্ডে English সক্রিয়", 1200L)
                        } else {
                            cycleTypingMode(forward = forward)
                        }
                    }
                    override fun onSpaceCursorSlide(steps: Int) = Unit
                },
            ).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                )
            }
            cachedKeysGrid = grid
            cachedGridConfigKey = configKey
            cachedGridLayoutKey = ""
        } else {
            grid.updateHapticEnabled(prefs.hapticFeedbackEnabled)
        }

        val activeMode = effectiveTypingMode()
        val actionSpec = resolveActionKeySpec(currentInputEditorInfo)
        val enterLongPress = if (actionSpec.mode == ActionKeyMode.NEWLINE) {
            KeyAction.FORCE_EDITOR_ACTION
        } else {
            KeyAction.FORCE_NEWLINE
        }
        val layoutKey = "$activeMode|$keyLayer|$isShifted|$isCapsLocked|${prefs.showNumberRow}|${actionSpec.label}|$enterLongPress|$banglaDigitsActive"
        if (cachedGridLayoutKey != layoutKey) {
            val rows = KeyboardLayoutBuilder.buildRows(
                typingMode = activeMode,
                keyLayer = keyLayer,
                isShifted = isShifted,
                isCapsLocked = isCapsLocked,
                showNumberRow = prefs.showNumberRow,
                actionLabel = actionSpec.label,
                banglaDigitsActive = banglaDigitsActive,
                enterLongPressAction = enterLongPress,
            )
            grid.setRows(rows)
            cachedGridLayoutKey = layoutKey
        }
        return grid
    }

    private fun effectiveTypingMode(): String =
        if (temporaryEnglishOverride) KeyboardPreferences.MODE_ENGLISH else prefs.typingMode

    private fun handleKeyTap(spec: KeySpec) {
        when (spec.action) {
            KeyAction.CHAR -> onKeyChar(spec.commitText, spec.directCommit)
            KeyAction.SHIFT -> handleShiftTap()
            KeyAction.BACKSPACE -> performBackspace()
            KeyAction.SYMBOLS_TOGGLE -> {
                commitPendingComposing()
                keyLayer = if (keyLayer == KeyLayer.LETTERS || keyLayer == KeyLayer.VOWELS) {
                    KeyLayer.SYMBOLS_1
                } else {
                    KeyLayer.LETTERS
                }
                renderBodyPanel()
            }
            KeyAction.SYMBOLS_PAGE -> {
                keyLayer = if (keyLayer == KeyLayer.SYMBOLS_1) KeyLayer.SYMBOLS_2 else KeyLayer.SYMBOLS_1
                renderBodyPanel()
            }
            KeyAction.NUMPAD_OPEN -> {
                commitPendingComposing()
                keyLayer = KeyLayer.NUMPAD
                renderBodyPanel()
            }
            KeyAction.DIGIT_SCRIPT_TOGGLE -> {
                banglaDigitsActive = !banglaDigitsActive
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
            KeyAction.FORCE_NEWLINE -> performForceNewline()
            KeyAction.FORCE_EDITOR_ACTION -> performForceEditorAction()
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
        val activeMode = effectiveTypingMode()
        val isAutoCommitPunctuation = ch.length == 1 && ch[0] in PUNCTUATION_AUTO_COMMIT
        if (activeMode == KeyboardPreferences.MODE_AVRO &&
            !directCommit &&
            !isAutoCommitPunctuation &&
            keyLayer == KeyLayer.LETTERS
        ) {
            composingRaw.append(ch)
            val slot1 = BanglaPhoneticEngine.transliterate(composingRaw.toString())
            ic.setComposingText(slot1, 1)
            refreshCenterStrip()
        } else if (activeMode == KeyboardPreferences.MODE_BANGLA_DIRECT && keyLayer == KeyLayer.LETTERS) {
            commitPendingComposing()
            val charBefore = ic.getTextBeforeCursor(1, 0)?.lastOrNull()
            ic.commitText(resolveProbhatInput(ch, charBefore), 1)
            refreshCenterStrip()
        } else {
            commitPendingComposing()
            ic.commitText(ch, 1)
            refreshCenterStrip()
        }
        if (isShifted && !isCapsLocked) {
            isShifted = false
            renderBodyPanel()
        }
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        val mode = effectiveTypingMode()
        val ctx = resolveActiveWordContext()
        if (composingRaw.isNotEmpty()) {
            val slot1 = BanglaPhoneticEngine.transliterate(composingRaw.toString())
            if (!suggestionsDisabled) {
                suggestionEngine.learnWord(mode, ctx.previousWord, slot1)
            }
            ic.commitText("$slot1 ", 1)
            composingRaw.setLength(0)
        } else {
            if (!suggestionsDisabled && ctx.isWordTyping && ctx.activeWord.isNotEmpty()) {
                suggestionEngine.learnWord(mode, ctx.previousWord, ctx.activeWord)
            }
            ic.commitText(" ", 1)
        }
        manualToolsOverride = false
        refreshCenterStrip()
    }

    // --- Smooth 3-Stage Backspace (Grapheme Cluster + Whole Word) ---

    private fun performBackspace() {
        val ic = currentInputConnection ?: return
        if (composingRaw.isNotEmpty()) {
            composingRaw.deleteCharAt(composingRaw.length - 1)
            val next = if (composingRaw.isEmpty()) {
                ""
            } else {
                BanglaPhoneticEngine.transliterate(composingRaw.toString())
            }
            ic.setComposingText(next, 1)
            refreshCenterStrip()
            return
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }

        val before = ic.getTextBeforeCursor(16, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            ic.deleteSurroundingText(1, 0)
            return
        }
        val deleteCount = lastGraphemeLength(before)
        ic.deleteSurroundingText(deleteCount, 0)
        refreshCenterStrip()
    }

    private fun performBackspaceWord() {
        val ic = currentInputConnection ?: return
        if (composingRaw.isNotEmpty()) {
            composingRaw.setLength(0)
            ic.setComposingText("", 1)
            refreshCenterStrip()
            return
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }

        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (before.isEmpty()) return

        var idx = before.length
        while (idx > 0 && before[idx - 1].isWhitespace()) {
            idx--
        }
        while (idx > 0 && !before[idx - 1].isWhitespace()) {
            idx--
        }
        val deleteCount = (before.length - idx).coerceAtLeast(lastGraphemeLength(before))
        ic.deleteSurroundingText(deleteCount, 0)
    }

    private fun lastGraphemeLength(text: String): Int {
        if (text.isEmpty()) return 0
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val end = iterator.last()
        val prev = iterator.previous()
        return if (prev == BreakIterator.DONE) 1 else (end - prev).coerceAtLeast(1)
    }

    // --- Rock-Solid Direct Paste (V) & Editing Shortcuts (C, X, A, Z) ---

    private fun performEditAction(action: KeyAction) {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        ic.finishComposingText()

        when (action) {
            KeyAction.EDIT_PASTE -> {
                val clipText = resolveBestClipboardText()
                if (!clipText.isNullOrEmpty()) {
                    ic.commitText(clipText, 1)
                    showTransientMessage("পেস্ট হয়েছে", 1300L)
                } else if (ic.performContextMenuAction(android.R.id.paste)) {
                    showTransientMessage("পেস্ট হয়েছে", 1300L)
                } else {
                    showTransientMessage("ক্লিপবোর্ড খালি", 1300L)
                }
            }
            KeyAction.EDIT_COPY -> {
                val selected = ic.getSelectedText(0)?.toString().orEmpty()
                if (selected.isNotEmpty()) {
                    ic.performContextMenuAction(android.R.id.copy)
                    clipboardManager?.setPrimaryClip(ClipData.newPlainText("Copied", selected))
                    saveClipToVault(selected)
                    showTransientMessage("কপি হয়েছে", 1300L)
                } else {
                    val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
                    val after = ic.getTextAfterCursor(40, 0)?.toString().orEmpty()
                    val leftWord = before.takeLastWhile { !it.isWhitespace() }
                    val rightWord = after.takeWhile { !it.isWhitespace() }
                    val word = (leftWord + rightWord).trim()
                    if (word.isNotEmpty()) {
                        clipboardManager?.setPrimaryClip(ClipData.newPlainText("Word", word))
                        saveClipToVault(word)
                        showTransientMessage("কপি হয়েছে: $word", 1400L)
                    } else {
                        showTransientMessage("কপি করার শব্দ নেই", 1200L)
                    }
                }
            }
            KeyAction.EDIT_CUT -> {
                val selected = ic.getSelectedText(0)?.toString().orEmpty()
                val handled = ic.performContextMenuAction(android.R.id.cut)
                if (selected.isNotEmpty()) {
                    clipboardManager?.setPrimaryClip(ClipData.newPlainText("Cut", selected))
                    saveClipToVault(selected)
                    if (!handled) {
                        ic.commitText("", 1)
                    }
                }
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
                showTransientMessage("আনডু", 900L)
            }
            else -> Unit
        }
    }

    private fun resolveBestClipboardText(): String? {
        val systemText = runCatching {
            val clip = clipboardManager?.primaryClip
            if (clip != null && !ClipboardRepository.isSensitiveClip(clip)) {
                ClipboardRepository.extractClipText(this, clip)
            } else {
                null
            }
        }.getOrNull()
        if (!systemText.isNullOrEmpty()) return systemText
        return clipItems.firstOrNull()?.content?.takeIf { it.isNotEmpty() }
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
        currentInputConnection?.finishComposingText()
        prefs.cycleTypingMode(forward)
        keyLayer = KeyLayer.LETTERS
        banglaDigitsActive = prefs.isBanglaMode
        isShifted = false
        isCapsLocked = false
        manualToolsOverride = false
        voiceLocaleChip?.text = voiceController.currentLocale()
        updateToolbarTints()
        renderBodyPanel()
        refreshCenterStrip()
        outerRoot?.muteAllClickSoundsRecursively()
    }

    private fun commitPendingComposing() {
        if (composingRaw.isEmpty()) return
        currentInputConnection?.commitText(BanglaPhoneticEngine.transliterate(composingRaw.toString()), 1)
        composingRaw.setLength(0)
        refreshCenterStrip()
    }

    // --- Context-Aware Dual-Function Bottom-Right Action Key ---

    private fun performEditorActionOrEnter() {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        ic.finishComposingText()
        manualToolsOverride = false

        val spec = resolveActionKeySpec(currentInputEditorInfo)
        when (spec.mode) {
            ActionKeyMode.EDITOR_ACTION -> {
                if (!ic.performEditorAction(spec.imeAction)) {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
            }
            ActionKeyMode.ENTER_KEY_EVENT -> {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
            ActionKeyMode.NEWLINE -> {
                ic.commitText("\n", 1)
            }
        }
        refreshCenterStrip()
    }

    private fun performForceNewline() {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        ic.finishComposingText()
        manualToolsOverride = false
        ic.commitText("\n", 1)
        refreshCenterStrip()
    }

    private fun performForceEditorAction() {
        val ic = currentInputConnection ?: return
        commitPendingComposing()
        ic.finishComposingText()
        manualToolsOverride = false
        val info = currentInputEditorInfo
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_UNSPECIFIED
        val hasAction = action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        if (!hasAction || !ic.performEditorAction(action)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        refreshCenterStrip()
    }

    // --- Inline Clipboard Panel (Room + TTL + Pin) ---

    private fun buildClipboardPanel(): View {
        val wrapper = SilentLinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isSoundEffectsEnabled = false
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        val header = SilentLinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34))
        }
        val ttlLabel = if (prefs.clipboardTtlMinutes % 60 == 0) {
            "${prefs.clipboardTtlMinutes / 60}h"
        } else {
            val hrs = prefs.clipboardTtlMinutes / 60
            val mins = prefs.clipboardTtlMinutes % 60
            if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
        }
        header.addView(
            SilentTextView(this).apply {
                text = "ক্লিপবোর্ড (${clipItems.size}) • TTL $ttlLabel"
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
                currentInputConnection?.finishComposingText()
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
            SilentRecyclerView(this).apply {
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
        SilentTextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            isSoundEffectsEnabled = false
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
        val clip = runCatching { clipboardManager?.primaryClip }.getOrNull() ?: return
        if (ClipboardRepository.isSensitiveClip(clip)) return

        serviceScope.launch(Dispatchers.IO) {
            val raw = ClipboardRepository.extractClipText(this@ImeService, clip)?.trim().orEmpty()
            if (raw.isEmpty() || raw.length > ClipboardRepository.MAX_CLIP_LENGTH) return@launch

            clipboardRepo.saveClip(raw)

            withContext(Dispatchers.Main) {
                val isFresh = raw != lastCapturedClipText
                lastCapturedClipText = raw
                if (isFresh) {
                    quickPasteText = raw
                    quickPasteExpiresAtMs = System.currentTimeMillis() + QUICK_PASTE_TTL_MS
                    mainHandler.removeCallbacks(expireQuickPasteRunnable)
                    mainHandler.postDelayed(expireQuickPasteRunnable, QUICK_PASTE_TTL_MS)
                    refreshCenterStrip()
                }
            }
        }
    }

    private fun saveClipToVault(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > ClipboardRepository.MAX_CLIP_LENGTH) return
        serviceScope.launch(Dispatchers.IO) {
            clipboardRepo.saveClip(trimmed)
        }
    }

    private fun resolveBodyHeightPx(): Int {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return if (landscape) {
            computeLandscapeBodyHeightPx(
                screenHeightPx = resources.displayMetrics.heightPixels,
                desiredBodyHeightPx = dp(prefs.landscapeHeightDp),
                topBarHeightPx = dp(TOP_BAR_HEIGHT_DP),
            )
        } else {
            dp(prefs.portraitHeightDp)
        }
    }

    private fun tapHaptic(v: View) {
        v.performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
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
            val row = SilentLinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isSoundEffectsEnabled = false
                setPadding(dp(10), dp(6), dp(6), dp(6))
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
            }
            val textCol = SilentLinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                isSoundEffectsEnabled = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val bodyTv = SilentTextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val metaTv = SilentTextView(parent.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            }
            textCol.addView(bodyTv)
            textCol.addView(metaTv)
            row.addView(textCol)

            val pinBtn = SilentTextView(parent.context).apply {
                gravity = Gravity.CENTER
                isSoundEffectsEnabled = false
                minWidth = dp(42)
                minHeight = dp(42)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
            }
            val delBtn = SilentImageView(parent.context).apply {
                setImageResource(R.drawable.ic_kb_close)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Delete clip"
                isSoundEffectsEnabled = false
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
            // Preview capped to 400 chars for smooth scrolling on 100k prompts; tap pastes FULL item.content
            holder.bodyTv.text = item.content.take(CLIP_PREVIEW_MAX_CHARS)
            holder.bodyTv.setTextColor(theme.keyText)

            val remainingMs = (item.createdAt + ttlMinutes.toLong() * 60_000L) - System.currentTimeMillis()
            val lengthSuffix = if (item.content.length > CLIP_PREVIEW_MAX_CHARS) " • ${item.content.length} chars" else ""
            val metaText = if (item.isPinned) {
                "Pinned$lengthSuffix"
            } else {
                val mins = (remainingMs / 60_000L).coerceAtLeast(1L)
                val hrs = mins / 60L
                val remM = mins % 60L
                val expiry = if (hrs > 0L) "Expires in ${hrs}h ${remM}m" else "Expires in ${remM}m"
                "$expiry$lengthSuffix"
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

    companion object {
        private const val QUICK_PASTE_TTL_MS = 60_000L
        private const val TOP_BAR_HEIGHT_DP = 42
        private const val CLIP_PREVIEW_MAX_CHARS = 400
        internal const val LANDSCAPE_MAX_HEIGHT_RATIO = 0.46f
        private val PUNCTUATION_AUTO_COMMIT = setOf('.', '।', ',', '?', '!', ';', ':', '—', '-')

        private val PROBHAT_KAR_TO_INDEPENDENT_VOWEL = mapOf(
            "া" to "আ",
            "ি" to "ই",
            "ী" to "ঈ",
            "ু" to "উ",
            "ূ" to "ঊ",
            "ৃ" to "ঋ",
            "ে" to "এ",
            "ৈ" to "ঐ",
            "ো" to "ও",
            "ৌ" to "ঔ",
        )

        internal fun isPasswordField(info: EditorInfo?): Boolean =
            info != null && isPasswordInputType(info.inputType)

        internal fun isPasswordInputType(inputType: Int): Boolean {
            val cls = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return when (cls) {
                InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
        }

        internal fun isEmailOrUrlField(info: EditorInfo?): Boolean =
            info != null && isEmailOrUrlInputType(info.inputType)

        internal fun isEmailOrUrlInputType(inputType: Int): Boolean {
            val cls = inputType and InputType.TYPE_MASK_CLASS
            if (cls != InputType.TYPE_CLASS_TEXT) return false
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI
        }

        internal fun isNumericField(info: EditorInfo?): Boolean =
            info != null && isNumericInputType(info.inputType)

        internal fun isNumericInputType(inputType: Int): Boolean {
            val cls = inputType and InputType.TYPE_MASK_CLASS
            return cls == InputType.TYPE_CLASS_NUMBER ||
                cls == InputType.TYPE_CLASS_PHONE ||
                cls == InputType.TYPE_CLASS_DATETIME
        }

        internal fun shouldClearComposingOnSelection(
            newSelStart: Int,
            newSelEnd: Int,
            candidatesStart: Int,
            candidatesEnd: Int,
        ): Boolean {
            // Editor cleared (e.g. WhatsApp Send button) while composing span existed
            if (newSelStart == 0 && newSelEnd == 0 && candidatesStart >= 0) {
                return true
            }
            // User tapped outside active composing span
            if (candidatesStart >= 0 && candidatesEnd >= candidatesStart) {
                if (newSelStart < candidatesStart || newSelEnd > candidatesEnd) {
                    return true
                }
            } else if (newSelStart == 0 && newSelEnd == 0) {
                return true
            }
            return false
        }

        internal fun resolveProbhatInput(rawChar: String, charBeforeCursor: Char?): String {
            val vowel = PROBHAT_KAR_TO_INDEPENDENT_VOWEL[rawChar] ?: return rawChar
            val startsNewWord = charBeforeCursor == null ||
                charBeforeCursor.isWhitespace() ||
                charBeforeCursor in PUNCTUATION_AUTO_COMMIT ||
                charBeforeCursor == '(' ||
                charBeforeCursor == '[' ||
                charBeforeCursor == '{' ||
                charBeforeCursor == '"' ||
                charBeforeCursor == '\'' ||
                charBeforeCursor == '“' ||
                charBeforeCursor == '‘'
            return if (startsNewWord) vowel else rawChar
        }

        internal fun formatSmartVoiceCommit(rawText: String, charBeforeCursor: Char?): String {
            val clean = rawText.trim()
            if (clean.isEmpty()) return ""
            return if (charBeforeCursor != null && !charBeforeCursor.isWhitespace()) {
                " $clean"
            } else {
                clean
            }
        }

        internal enum class ActionKeyMode {
            EDITOR_ACTION,
            ENTER_KEY_EVENT,
            NEWLINE,
        }

        internal data class ActionKeySpec(
            val label: String,
            val mode: ActionKeyMode,
            val imeAction: Int,
        )

        internal fun resolveActionKeySpec(info: EditorInfo?): ActionKeySpec {
            if (info == null) return ActionKeySpec("↵", ActionKeyMode.NEWLINE, EditorInfo.IME_ACTION_UNSPECIFIED)
            return resolveActionKeySpec(inputType = info.inputType, imeOptions = info.imeOptions)
        }

        internal fun resolveActionKeySpec(inputType: Int, imeOptions: Int): ActionKeySpec {
            val isMultiLine = (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
            val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
            val action = imeOptions and EditorInfo.IME_MASK_ACTION

            if (!noEnterAction && action == EditorInfo.IME_ACTION_SEARCH) {
                return ActionKeySpec("🔍", ActionKeyMode.EDITOR_ACTION, EditorInfo.IME_ACTION_SEARCH)
            }
            if (!noEnterAction && action == EditorInfo.IME_ACTION_GO) {
                return ActionKeySpec("➔", ActionKeyMode.EDITOR_ACTION, EditorInfo.IME_ACTION_GO)
            }
            if (!isMultiLine && !noEnterAction) {
                when (action) {
                    EditorInfo.IME_ACTION_SEND ->
                        return ActionKeySpec("➤", ActionKeyMode.EDITOR_ACTION, EditorInfo.IME_ACTION_SEND)
                    EditorInfo.IME_ACTION_NEXT ->
                        return ActionKeySpec("⇥", ActionKeyMode.EDITOR_ACTION, EditorInfo.IME_ACTION_NEXT)
                    EditorInfo.IME_ACTION_PREVIOUS ->
                        return ActionKeySpec("⇤", ActionKeyMode.EDITOR_ACTION, EditorInfo.IME_ACTION_PREVIOUS)
                    EditorInfo.IME_ACTION_DONE ->
                        return ActionKeySpec("✓", ActionKeyMode.EDITOR_ACTION, EditorInfo.IME_ACTION_DONE)
                }
            }
            // Single-line search/web fields (Chrome/YouTube/WebView) with IME_ACTION_NONE/UNSPECIFIED
            if (!isMultiLine && (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED)) {
                return ActionKeySpec("➔", ActionKeyMode.ENTER_KEY_EVENT, action)
            }
            // Multi-line fields (WhatsApp, Messenger, Notes) insert newline cleanly
            return ActionKeySpec("↵", ActionKeyMode.NEWLINE, action)
        }

        internal fun computeLandscapeBodyHeightPx(
            screenHeightPx: Int,
            desiredBodyHeightPx: Int,
            topBarHeightPx: Int,
        ): Int {
            val maxTotalPx = (screenHeightPx * LANDSCAPE_MAX_HEIGHT_RATIO).toInt()
            val maxBodyPx = (maxTotalPx - topBarHeightPx).coerceAtLeast(1)
            return desiredBodyHeightPx.coerceAtMost(maxBodyPx)
        }
    }
}
