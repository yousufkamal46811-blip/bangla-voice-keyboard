package com.iqoo.banglaime.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import androidx.core.content.ContextCompat
import com.iqoo.banglaime.prefs.KeyboardPreferences
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class VoiceTypingController(
    private val context: Context,
    private val prefs: KeyboardPreferences,
    private val onRequestMicPermission: () -> Unit,
    private val onCommitText: (String) -> Unit,
    private val onUiStateChanged: (VoiceUiState) -> Unit,
) {

    enum class EngineType {
        IDLE,
        ANDROID_SPEECH,
        WHISPER_FALLBACK,
        GEMINI_AUDIO,
    }

    data class VoiceUiState(
        val isListening: Boolean = false,
        val isProcessing: Boolean = false,
        val engine: EngineType = EngineType.IDLE,
        val localeTag: String = "bn-BD",
        val statusText: String = "প্রস্তুত",
        val partialText: String = "",
        val rmsDb: Float = 0f,
        val isFallback: Boolean = false,
        val errorMessage: String? = null,
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager: AudioManager? = appContext.getSystemService(AudioManager::class.java)

    private var audioFocusRequest: AudioFocusRequest? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var fallbackCaptureJob: Job? = null
    private var uploadJob: Job? = null
    private var activeChunkChannel: Channel<ByteArray>? = null

    private val isRecordingFallback = AtomicBoolean(false)
    private val activeFlag = AtomicBoolean(false)
    private val destroyedFlag = AtomicBoolean(false)
    private val cancelledSessionFlag = AtomicBoolean(false)
    private val sessionCounter = AtomicInteger(0)
    private val primarySawLiveAudio = AtomicBoolean(false)
    private val primarySessionId = AtomicBoolean(false)

    @Volatile
    private var currentState: VoiceUiState = VoiceUiState(
        localeTag = currentLocale(),
        statusText = idleLabel(),
    )

    private val silentStreamWatchdog = Runnable {
        if (destroyedFlag.get() || !activeFlag.get()) return@Runnable
        if (currentState.engine == EngineType.ANDROID_SPEECH && !primarySawLiveAudio.get()) {
            releaseSpeechRecognizer()
            if (prefs.sttApiKey.isNotBlank()) {
                startFallbackCapture(reason = if (prefs.isBanglaMode) "অডিও সাইলেন্ট — Fallback চালু" else "Silent stream — switching to Fallback")
            } else {
                abandonVoiceAudioFocus()
                emitError(
                    if (prefs.isBanglaMode) {
                        "সিস্টেম মাইক সাইলেন্ট (সেটিংসে Whisper/Google API কী দিন)"
                    } else {
                        "Primary mic stream silent (set Whisper/Google API key in Setup)"
                    },
                )
            }
        }
    }

    val isActiveSession: Boolean
        get() = activeFlag.get() || currentState.isListening || currentState.isProcessing

    fun currentLocale(): String = if (prefs.isBanglaMode) "bn-BD" else "en-US"

    fun stopAndTranscribe() {
        if (destroyedFlag.get()) return
        if (isRecordingFallback.get()) {
            // Stop AudioRecord cleanly so the coroutine immediately uploads & transcribes
            isRecordingFallback.set(false)
            return
        }
        if (currentState.engine == EngineType.ANDROID_SPEECH && currentState.isListening) {
            mainHandler.post {
                runCatching { speechRecognizer?.stopListening() }
            }
        }
    }

    fun toggleListening(forceFallback: Boolean = false) {
        if (destroyedFlag.get()) return

        if (isRecordingFallback.get() || currentState.isListening) {
            // Tapping Mic while recording ALWAYS stops & transcribes (never cancels)
            stopAndTranscribe()
            return
        }

        if (currentState.isProcessing) {
            // Do not cancel an in-flight transcription on accidental Mic tap (only ✕ cancels)
            return
        }

        if (!hasRecordAudioPermission()) {
            emitState(
                VoiceUiState(
                    isListening = false,
                    isProcessing = false,
                    engine = EngineType.IDLE,
                    localeTag = currentLocale(),
                    statusText = if (prefs.isBanglaMode) "মাইক্রোফোন অনুমতি দিন" else "Grant mic permission",
                    errorMessage = "Microphone permission required",
                ),
            )
            mainHandler.post { onRequestMicPermission() }
            return
        }

        resetBluetoothScoConflict()
        requestVoiceAudioFocus()

        val provider = prefs.sttProvider
        val hasGeminiKey = prefs.geminiApiKey.isNotBlank()
        val hasSttKey = prefs.sttApiKey.isNotBlank()

        val useGeminiDirect = !forceFallback && hasGeminiKey && (
            provider == KeyboardPreferences.PROVIDER_GEMINI || !hasSttKey
            )
        val useFallbackDirectly = forceFallback ||
            useGeminiDirect ||
            (hasSttKey && (provider == KeyboardPreferences.PROVIDER_WHISPER || provider == KeyboardPreferences.PROVIDER_GOOGLE_STT))

        if (useFallbackDirectly) {
            val forceGemini = useGeminiDirect || (forceFallback && !hasSttKey && hasGeminiKey)
            startFallbackCapture(useGeminiAudio = forceGemini)
        } else {
            startPrimarySpeechRecognizer()
        }
    }

    fun switchLanguageAndRestart() {
        if (destroyedFlag.get()) return
        val wasActive = isActiveSession
        val wasFallback = currentState.engine == EngineType.WHISPER_FALLBACK ||
            currentState.engine == EngineType.GEMINI_AUDIO
        prefs.isBanglaMode = !prefs.isBanglaMode
        if (wasActive) {
            stopAll(finalStatus = if (prefs.isBanglaMode) "বাংলায় সুইচ হচ্ছে..." else "Switching to English...")
            mainHandler.postDelayed({
                if (!destroyedFlag.get()) {
                    toggleListening(forceFallback = wasFallback)
                }
            }, 200L)
        } else {
            emitState(
                currentState.copy(
                    localeTag = currentLocale(),
                    statusText = idleLabel(),
                    errorMessage = null,
                ),
            )
        }
    }

    fun stopAll(finalStatus: String = "বন্ধ") {
        sessionCounter.incrementAndGet()
        cancelledSessionFlag.set(true)
        activeFlag.set(false)
        isRecordingFallback.set(false)
        primarySawLiveAudio.set(false)
        mainHandler.removeCallbacks(silentStreamWatchdog)

        activeChunkChannel?.cancel()
        activeChunkChannel = null
        fallbackCaptureJob?.cancel()
        fallbackCaptureJob = null
        uploadJob?.cancel()
        uploadJob = null

        mainHandler.post {
            releaseSpeechRecognizer()
            abandonVoiceAudioFocus()
            emitState(
                VoiceUiState(
                    isListening = false,
                    isProcessing = false,
                    engine = EngineType.IDLE,
                    localeTag = currentLocale(),
                    statusText = finalStatus,
                    partialText = "",
                    rmsDb = 0f,
                    isFallback = false,
                    errorMessage = null,
                ),
            )
        }
    }

    fun destroy() {
        if (destroyedFlag.getAndSet(true)) return
        sessionCounter.incrementAndGet()
        cancelledSessionFlag.set(true)
        activeFlag.set(false)
        isRecordingFallback.set(false)
        mainHandler.removeCallbacksAndMessages(null)
        activeChunkChannel?.cancel()
        activeChunkChannel = null
        fallbackCaptureJob?.cancel()
        uploadJob?.cancel()
        mainHandler.post {
            releaseSpeechRecognizer()
            abandonVoiceAudioFocus()
        }
        scope.cancel()
    }

    private fun startPrimarySpeechRecognizer() {
        mainHandler.post {
            if (destroyedFlag.get()) return@post
            val googleComponent = resolveGoogleRecognitionService()
            val recognitionAvailable = googleComponent != null || SpeechRecognizer.isRecognitionAvailable(appContext)

            if (!recognitionAvailable) {
                if (prefs.sttApiKey.isNotBlank()) {
                    startFallbackCapture()
                } else {
                    abandonVoiceAudioFocus()
                    emitError(
                        if (prefs.isBanglaMode) {
                            "Google Speech সার্ভিস নেই (Fallback API কী দিন)"
                        } else {
                            "Speech service unavailable (configure Fallback API key)"
                        },
                    )
                }
                return@post
            }

            releaseSpeechRecognizer()
            activeFlag.set(true)
            primarySawLiveAudio.set(false)
            primarySessionId.set(true)

            val locale = currentLocale()
            val recognizer = if (googleComponent != null) {
                SpeechRecognizer.createSpeechRecognizer(appContext, googleComponent)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    primarySawLiveAudio.set(false)
                    mainHandler.removeCallbacks(silentStreamWatchdog)
                    mainHandler.postDelayed(silentStreamWatchdog, SILENT_WATCHDOG_MS)

                    emitState(
                        VoiceUiState(
                            isListening = true,
                            isProcessing = false,
                            engine = EngineType.ANDROID_SPEECH,
                            localeTag = locale,
                            statusText = if (prefs.isBanglaMode) "শুনছি (বাংলা)..." else "Listening (English)...",
                            partialText = "",
                            rmsDb = 0f,
                            isFallback = false,
                        ),
                    )
                }

                override fun onBeginningOfSpeech() {
                    primarySawLiveAudio.set(true)
                    mainHandler.removeCallbacks(silentStreamWatchdog)
                    emitState(
                        currentState.copy(
                            isListening = true,
                            statusText = if (prefs.isBanglaMode) "কথা বলুন..." else "Speak now...",
                        ),
                    )
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (!activeFlag.get()) return
                    if (rmsdB > 1.5f) {
                        primarySawLiveAudio.set(true)
                        mainHandler.removeCallbacks(silentStreamWatchdog)
                    }
                    emitState(
                        currentState.copy(
                            rmsDb = rmsdB,
                            isFallback = false,
                        ),
                    )
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    mainHandler.removeCallbacks(silentStreamWatchdog)
                    emitState(
                        currentState.copy(
                            isListening = false,
                            isProcessing = true,
                            statusText = if (prefs.isBanglaMode) "প্রসেসিং হচ্ছে..." else "Processing...",
                        ),
                    )
                }

                override fun onError(error: Int) {
                    mainHandler.removeCallbacks(silentStreamWatchdog)
                    releaseSpeechRecognizer()
                    activeFlag.set(false)

                    val shouldFallback = prefs.sttApiKey.isNotBlank() && (
                        error == SpeechRecognizer.ERROR_AUDIO ||
                            error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_SERVER ||
                            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_NO_MATCH
                        )

                    if (shouldFallback && !destroyedFlag.get()) {
                        startFallbackCapture(
                            reason = if (prefs.isBanglaMode) "Fallback ভয়েস চালু হচ্ছে..." else "Switching to Fallback STT...",
                        )
                        return
                    }

                    abandonVoiceAudioFocus()
                    emitError(mapSpeechError(error))
                }

                override fun onResults(results: Bundle?) {
                    mainHandler.removeCallbacks(silentStreamWatchdog)
                    val best = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()

                    releaseSpeechRecognizer()
                    abandonVoiceAudioFocus()

                    if (best.isNotEmpty()) {
                        finalizeTranscriptAndCommit(best, locale, fromFallback = false)
                    } else {
                        activeFlag.set(false)
                        emitState(
                            VoiceUiState(
                                isListening = false,
                                isProcessing = false,
                                engine = EngineType.IDLE,
                                localeTag = locale,
                                statusText = if (prefs.isBanglaMode) "কোনো কথা শনাক্ত হয়নি" else "No speech detected",
                                partialText = "",
                                rmsDb = 0f,
                                isFallback = false,
                            ),
                        )
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        primarySawLiveAudio.set(true)
                        mainHandler.removeCallbacks(silentStreamWatchdog)
                        emitState(currentState.copy(partialText = partial))
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }

            try {
                emitState(
                    VoiceUiState(
                        isListening = true,
                        isProcessing = false,
                        engine = EngineType.ANDROID_SPEECH,
                        localeTag = locale,
                        statusText = if (prefs.isBanglaMode) "মাইক চালু হচ্ছে..." else "Starting mic...",
                        isFallback = false,
                    ),
                )
                recognizer.startListening(intent)
            } catch (e: Exception) {
                releaseSpeechRecognizer()
                activeFlag.set(false)
                if (prefs.sttApiKey.isNotBlank()) {
                    startFallbackCapture()
                } else {
                    abandonVoiceAudioFocus()
                    emitError(e.localizedMessage ?: "Failed to start SpeechRecognizer")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startFallbackCapture(reason: String? = null, useGeminiAudio: Boolean = false) {
        val locale = currentLocale()
        val isBangla = prefs.isBanglaMode
        val geminiKey = prefs.geminiApiKey.trim()
        val sttKey = prefs.sttApiKey.trim()

        val resolvedGemini = useGeminiAudio ||
            (prefs.sttProvider == KeyboardPreferences.PROVIDER_GEMINI && geminiKey.isNotBlank())

        if (resolvedGemini && geminiKey.isEmpty()) {
            abandonVoiceAudioFocus()
            emitError(
                if (isBangla) "Gemini API কী সেট করা নেই (Setup দেখুন)" else "Gemini API key missing (configure in Setup)",
            )
            return
        }

        if (!resolvedGemini && sttKey.isEmpty()) {
            abandonVoiceAudioFocus()
            emitError(
                if (isBangla) {
                    "API কী সেট করা নেই (Setup-এ Gemini বা Whisper কী দিন)"
                } else {
                    "API key missing (configure Gemini or Whisper key in Setup)"
                },
            )
            return
        }

        val isGoogleStt = !resolvedGemini && prefs.sttProvider == KeyboardPreferences.PROVIDER_GOOGLE_STT
        val endpoint = when {
            resolvedGemini -> "https://generativelanguage.googleapis.com"
            isGoogleStt -> GOOGLE_STT_ENDPOINT
            else -> prefs.whisperEndpoint.trim()
        }

        if (!isAllowedEndpoint(endpoint)) {
            abandonVoiceAudioFocus()
            emitError(
                if (isBangla) "সঠিক HTTPS Endpoint দিন" else "STT endpoint must use HTTPS",
            )
            return
        }

        activeChunkChannel?.cancel()
        fallbackCaptureJob?.cancel()
        uploadJob?.cancel()

        val mySessionId = sessionCounter.incrementAndGet()
        cancelledSessionFlag.set(false)
        activeFlag.set(true)
        isRecordingFallback.set(true)

        val activeEngine = if (resolvedGemini) EngineType.GEMINI_AUDIO else EngineType.WHISPER_FALLBACK
        val listeningStatus = reason ?: continuousListeningLabel(isBangla)

        emitState(
            VoiceUiState(
                isListening = true,
                isProcessing = false,
                engine = activeEngine,
                localeTag = locale,
                statusText = listeningStatus,
                partialText = "",
                rmsDb = 0f,
                isFallback = !resolvedGemini,
            ),
        )

        val chunkQueue = Channel<ByteArray>(Channel.UNLIMITED)
        activeChunkChannel = chunkQueue

        val inFlightChunks = AtomicInteger(0)
        val committedAnyChunk = AtomicBoolean(false)
        val captureInitFailed = AtomicBoolean(false)
        val lastChunkError = AtomicReference<Throwable?>(null)
        val apiKey = if (resolvedGemini) geminiKey else sttKey
        val model = if (resolvedGemini) prefs.geminiModel else prefs.whisperModel

        // Sequential FIFO consumer: guarantees chunks commit in exact spoken order while mic stays hot
        uploadJob = scope.launch {
            try {
                for (rawChunkPcm in chunkQueue) {
                    if (destroyedFlag.get() || cancelledSessionFlag.get() || sessionCounter.get() != mySessionId) {
                        break
                    }
                    try {
                        val normalizedPcm = normalizePcm16(rawChunkPcm)
                        val rawTranscript = transcribePcmChunk(
                            pcmBytes = normalizedPcm,
                            useGeminiAudio = resolvedGemini,
                            isGoogleStt = isGoogleStt,
                            endpoint = endpoint,
                            apiKey = apiKey,
                            model = model,
                            localeTag = locale,
                            isBangla = isBangla,
                        )
                        val normalizedText = GeminiProofreader.normalizeBanglaVoiceText(rawTranscript).trim()
                        if (normalizedText.isNotEmpty()) {
                            val shouldProofread = !resolvedGemini &&
                                prefs.autoProofreadVoice &&
                                prefs.geminiApiKey.isNotBlank()
                            val finalText = if (shouldProofread) {
                                GeminiProofreader.proofread(normalizedText, prefs)
                                    .getOrNull()
                                    ?.trim()
                                    ?.takeIf { it.isNotEmpty() }
                                    ?: normalizedText
                            } else {
                                normalizedText
                            }

                            if (!destroyedFlag.get() && !cancelledSessionFlag.get() && sessionCounter.get() == mySessionId) {
                                withContext(Dispatchers.Main) {
                                    if (!destroyedFlag.get() && !cancelledSessionFlag.get() && sessionCounter.get() == mySessionId) {
                                        onCommitText(finalText)
                                    }
                                }
                                committedAnyChunk.set(true)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastChunkError.set(e)
                    } finally {
                        val remaining = inFlightChunks.decrementAndGet().coerceAtLeast(0)
                        if (isRecordingFallback.get() &&
                            !cancelledSessionFlag.get() &&
                            !destroyedFlag.get() &&
                            sessionCounter.get() == mySessionId
                        ) {
                            emitState(
                                currentState.copy(
                                    isListening = true,
                                    isProcessing = false,
                                    statusText = if (remaining > 0) {
                                        backgroundTranscribingLabel(isBangla)
                                    } else {
                                        continuousListeningLabel(isBangla)
                                    },
                                ),
                            )
                        }
                    }
                }
            } finally {
                if (activeChunkChannel === chunkQueue) {
                    activeChunkChannel = null
                }
                if (sessionCounter.get() == mySessionId) {
                    abandonVoiceAudioFocus()
                    activeFlag.set(false)
                    if (!destroyedFlag.get() && !cancelledSessionFlag.get()) {
                        when {
                            committedAnyChunk.get() -> {
                                emitState(
                                    VoiceUiState(
                                        isListening = false,
                                        isProcessing = false,
                                        engine = EngineType.IDLE,
                                        localeTag = locale,
                                        statusText = if (isBangla) "✅ লেখা হয়েছে" else "✅ Committed",
                                        partialText = "",
                                        rmsDb = 0f,
                                        isFallback = false,
                                    ),
                                )
                            }
                            lastChunkError.get() != null -> {
                                emitError(GeminiProofreader.formatShortUiError(lastChunkError.get()!!))
                            }
                            !captureInitFailed.get() -> {
                                emitError(if (isBangla) "⚠️ অডিও শোনা যায়নি" else "⚠️ No audible speech")
                            }
                        }
                    }
                }
            }
        }

        // Continuous producer: keeps AudioRecord open uninterrupted across multi-minute dictation
        fallbackCaptureJob = scope.launch {
            try {
                recordContinuousChunksToQueue(
                    sessionId = mySessionId,
                    chunkQueue = chunkQueue,
                    inFlightChunks = inFlightChunks,
                    captureInitFailed = captureInitFailed,
                    activeEngine = activeEngine,
                    localeTag = locale,
                    isBangla = isBangla,
                    isFallback = !resolvedGemini,
                )
            } finally {
                chunkQueue.close()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun recordContinuousChunksToQueue(
        sessionId: Int,
        chunkQueue: Channel<ByteArray>,
        inFlightChunks: AtomicInteger,
        captureInitFailed: AtomicBoolean,
        activeEngine: EngineType,
        localeTag: String,
        isBangla: Boolean,
        isFallback: Boolean,
    ) {
        val sampleRate = SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(sampleRate / 5)

        val builtInMic = if (prefs.preferBuiltInMic) findBuiltInMic() else null
        var currentSource = MediaRecorder.AudioSource.VOICE_RECOGNITION
        var initialRecord = createAudioRecord(currentSource, sampleRate, minBuf * 2, builtInMic)

        if (initialRecord == null) {
            currentSource = MediaRecorder.AudioSource.MIC
            initialRecord = createAudioRecord(currentSource, sampleRate, minBuf * 2, builtInMic)
        }
        if (initialRecord == null) {
            captureInitFailed.set(true)
            emitError(if (isBangla) "অডিও রেকর্ডার চালু হয়নি" else "Failed to init AudioRecord")
            return
        }

        var audioRecord: AudioRecord = initialRecord
        var agc: AutomaticGainControl? = null
        var noiseSuppressor: NoiseSuppressor? = null

        fun attachAudioEffects(audioSessionId: Int) {
            runCatching {
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(audioSessionId)?.apply { enabled = true }
                }
            }
            runCatching {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
                }
            }
        }

        fun releaseAudioEffects() {
            runCatching { agc?.release() }
            runCatching { noiseSuppressor?.release() }
            agc = null
            noiseSuppressor = null
        }

        val chunkBuffer = ByteArrayOutputStream(sampleRate * 4)
        val shortChunk = ShortArray(1024)
        val byteChunk = ByteArray(shortChunk.size * 2)
        val totalSilenceTimeoutMs = prefs.voiceAutoStopSeconds.coerceIn(
            KeyboardPreferences.MIN_VOICE_AUTO_STOP_SECONDS,
            KeyboardPreferences.MAX_VOICE_AUTO_STOP_SECONDS,
        ) * 1_000L

        var hasSpokenInChunk = false

        try {
            attachAudioEffects(audioRecord.audioSessionId)
            audioRecord.startRecording()

            var probeWindowStartMs = System.currentTimeMillis()
            var probeMaxAbs = 0
            var switchedToMicFallback = (currentSource == MediaRecorder.AudioSource.MIC)

            // Skip first 200ms after Mic tap (or failover) so key-tap / haptic vibration never inflates ambient floor
            var ambientRmsSum = 0.0
            var ambientRmsCount = 0
            var ambientCalibrated = false
            var thresholds = computeSpeechThresholds(DEFAULT_AMBIENT_RMS)

            var chunkStartMs = probeWindowStartMs
            var lastSpeechInChunkMs = 0L
            var lastAnySpeechMs = probeWindowStartMs
            var lastRmsEmitMs = 0L

            while (scope.isActive &&
                isRecordingFallback.get() &&
                !cancelledSessionFlag.get() &&
                sessionCounter.get() == sessionId
            ) {
                val readSamples = audioRecord.read(shortChunk, 0, shortChunk.size)
                if (readSamples <= 0) continue

                val now = System.currentTimeMillis()
                var sumSquares = 0.0
                var chunkPeak = 0
                for (i in 0 until readSamples) {
                    val sample = shortChunk[i]
                    val absVal = abs(sample.toInt())
                    if (absVal > chunkPeak) chunkPeak = absVal
                    sumSquares += sample.toDouble() * sample.toDouble()
                    val bIdx = i * 2
                    byteChunk[bIdx] = (sample.toInt() and 0xFF).toByte()
                    byteChunk[bIdx + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
                }

                if (chunkPeak > probeMaxAbs) probeMaxAbs = chunkPeak

                // Auto-switch from VOICE_RECOGNITION to MIC if stream stays all-zero on OriginOS
                if (!switchedToMicFallback && now - probeWindowStartMs >= ZERO_STREAM_PROBE_MS && probeMaxAbs == 0) {
                    switchedToMicFallback = true
                    releaseAudioEffects()
                    try {
                        audioRecord.stop()
                    } catch (_: Exception) {
                    }
                    audioRecord.release()

                    val micRecord = createAudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, minBuf * 2, builtInMic)
                    if (micRecord == null) {
                        captureInitFailed.set(true)
                        emitError(if (isBangla) "⚠️ মাইক সোর্স ব্যর্থ" else "⚠️ MIC source fallback failed")
                        return
                    }
                    audioRecord = micRecord
                    attachAudioEffects(audioRecord.audioSessionId)
                    audioRecord.startRecording()
                    chunkBuffer.reset()
                    hasSpokenInChunk = false
                    probeWindowStartMs = System.currentTimeMillis()
                    chunkStartMs = probeWindowStartMs
                    lastSpeechInChunkMs = 0L
                    lastAnySpeechMs = probeWindowStartMs
                    ambientRmsSum = 0.0
                    ambientRmsCount = 0
                    ambientCalibrated = false
                    thresholds = computeSpeechThresholds(DEFAULT_AMBIENT_RMS)
                    continue
                }

                chunkBuffer.write(byteChunk, 0, readSamples * 2)

                val rms = sqrt(sumSquares / readSamples).coerceAtLeast(1.0)
                val dbfs = (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-55f, 0f)
                val sinceProbeStartMs = now - probeWindowStartMs

                // Calibrate ambient noise ONLY after skipping the first 200ms haptic/tap transient
                if (!ambientCalibrated && sinceProbeStartMs >= CALIBRATION_SKIP_MS) {
                    ambientRmsSum += rms
                    ambientRmsCount++
                    if (sinceProbeStartMs >= CALIBRATION_SKIP_MS + CALIBRATION_WINDOW_MS && ambientRmsCount > 0) {
                        val avgAmbientRms = ambientRmsSum / ambientRmsCount
                        thresholds = computeSpeechThresholds(avgAmbientRms)
                        ambientCalibrated = true
                    }
                }

                val isActiveSpeech = rms > thresholds.speechThresholdRms || rms > SPEECH_RMS_CEILING
                val isQuietFrame = rms <= thresholds.silenceThresholdRms

                if (isActiveSpeech) {
                    if (!hasSpokenInChunk) {
                        chunkStartMs = now
                    }
                    hasSpokenInChunk = true
                    lastSpeechInChunkMs = now
                    lastAnySpeechMs = now
                }

                // Seamless background chunk flush while AudioRecord stays continuously open
                if (hasSpokenInChunk) {
                    val pauseAfterSpeechMs = if (lastSpeechInChunkMs > 0L) now - lastSpeechInChunkMs else 0L
                    val activeChunkDurationMs = now - chunkStartMs

                    val pauseFlushReady = isQuietFrame && pauseAfterSpeechMs >= CHUNK_PAUSE_FLUSH_MS
                    val longChunkFlushReady = activeChunkDurationMs >= CHUNK_MAX_SOFT_MS &&
                        (!isActiveSpeech || activeChunkDurationMs >= CHUNK_MAX_HARD_MS)

                    if (pauseFlushReady || longChunkFlushReady) {
                        val completedPcm = chunkBuffer.toByteArray()
                        chunkBuffer.reset()
                        hasSpokenInChunk = false
                        chunkStartMs = now
                        lastSpeechInChunkMs = 0L

                        if (completedPcm.size >= MIN_VALID_PCM_BYTES && measurePeakAbs(completedPcm) >= MIN_AUDIBLE_PEAK) {
                            inFlightChunks.incrementAndGet()
                            chunkQueue.trySend(completedPcm)
                            if (sessionCounter.get() == sessionId && !cancelledSessionFlag.get()) {
                                emitState(
                                    currentState.copy(
                                        isListening = true,
                                        isProcessing = false,
                                        statusText = backgroundTranscribingLabel(isBangla),
                                    ),
                                )
                            }
                        }
                    }
                } else if (chunkBuffer.size() > IDLE_ROLLING_CAP_BYTES) {
                    // Keep 1 second of pre-roll audio during long silent gaps without unbounded RAM growth
                    val currentBytes = chunkBuffer.toByteArray()
                    chunkBuffer.reset()
                    val keepFrom = (currentBytes.size - IDLE_PREROLL_KEEP_BYTES).coerceAtLeast(0)
                    chunkBuffer.write(currentBytes, keepFrom, currentBytes.size - keepFrom)
                }

                // Auto-stop ONLY after prolonged complete silence (default 18s continuous, or 6s hands-free)
                if (now - lastAnySpeechMs >= totalSilenceTimeoutMs) {
                    isRecordingFallback.set(false)
                    break
                }

                if (now - lastRmsEmitMs >= 45L && sessionCounter.get() == sessionId && !cancelledSessionFlag.get()) {
                    lastRmsEmitMs = now
                    val normalizedDb = ((dbfs + 55f) / 55f) * 12f - 2f
                    emitState(
                        currentState.copy(
                            rmsDb = normalizedDb,
                        ),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!cancelledSessionFlag.get() && sessionCounter.get() == sessionId) {
                captureInitFailed.set(true)
                emitError("⚠️ ${e.localizedMessage?.take(32) ?: "Audio capture failed"}")
            }
            return
        } finally {
            releaseAudioEffects()
            try {
                audioRecord.stop()
            } catch (_: Exception) {
            }
            audioRecord.release()
            isRecordingFallback.set(false)
        }

        // Clean manual finish (✓ / Mic tap) or silence-timeout finish: enqueue remaining spoken tail
        if (!cancelledSessionFlag.get() && !destroyedFlag.get() && sessionCounter.get() == sessionId) {
            val remainingPcm = chunkBuffer.toByteArray()
            val remainingDurationMs = (remainingPcm.size.toLong() * 1_000L) / (SAMPLE_RATE_HZ * 2L)
            val shouldEnqueueTail = (hasSpokenInChunk || remainingDurationMs >= MIN_MANUAL_FLUSH_DURATION_MS) &&
                remainingPcm.size >= MIN_VALID_PCM_BYTES &&
                measurePeakAbs(remainingPcm) >= MIN_AUDIBLE_PEAK

            if (shouldEnqueueTail) {
                inFlightChunks.incrementAndGet()
                chunkQueue.trySend(remainingPcm)
            }

            if (inFlightChunks.get() > 0) {
                emitState(
                    VoiceUiState(
                        isListening = false,
                        isProcessing = true,
                        engine = activeEngine,
                        localeTag = localeTag,
                        statusText = if (isBangla) "⏳ শেষ অংশ লেখা হচ্ছে..." else "⏳ Finishing final part...",
                        partialText = "",
                        rmsDb = 0f,
                        isFallback = isFallback,
                    ),
                )
            }
        }
    }

    private fun transcribePcmChunk(
        pcmBytes: ByteArray,
        useGeminiAudio: Boolean,
        isGoogleStt: Boolean,
        endpoint: String,
        apiKey: String,
        model: String,
        localeTag: String,
        isBangla: Boolean,
    ): String {
        return when {
            useGeminiAudio -> {
                val wavBytes = buildWavBytes(pcmBytes, SAMPLE_RATE_HZ)
                postToGeminiAudio(wavBytes, apiKey, model, isBangla = isBangla)
            }
            isGoogleStt -> postToGoogleCloudStt(pcmBytes, apiKey, localeTag)
            else -> {
                val wavBytes = buildWavBytes(pcmBytes, SAMPLE_RATE_HZ)
                val langCode = if (isBangla) "bn" else "en"
                postToWhisperApi(wavBytes, endpoint, apiKey, model, langCode)
            }
        }
    }

    private fun continuousListeningLabel(isBangla: Boolean): String = if (isBangla) {
        "🎙️ শুনছি... (থামাতে ✓ বা মাইক চাপুন)"
    } else {
        "🎙️ Listening... (tap ✓ or mic to finish)"
    }

    private fun backgroundTranscribingLabel(isBangla: Boolean): String = if (isBangla) {
        "🎙️ শুনছি • আগের অংশ লেখা হচ্ছে..."
    } else {
        "🎙️ Listening • writing previous part..."
    }

    private fun measurePeakAbs(pcmBytes: ByteArray): Int {
        val sampleCount = pcmBytes.size / 2
        var peak = 0
        for (i in 0 until sampleCount) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val absVal = abs((hi shl 8) or lo)
            if (absVal > peak) peak = absVal
        }
        return peak
    }

    internal fun normalizePcm16(pcmBytes: ByteArray): ByteArray {
        val sampleCount = pcmBytes.size / 2
        if (sampleCount == 0) return pcmBytes
        var peak = 0
        for (i in 0 until sampleCount) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val sample = (hi shl 8) or lo
            val absVal = abs(sample)
            if (absVal > peak) peak = absVal
        }
        // Smoothly boost quiet voice peaks between 350..18000 toward 24000
        if (peak !in 350..18_000) return pcmBytes
        val gain = (24_000f / peak.toFloat()).coerceAtMost(8f)
        val boosted = ByteArray(pcmBytes.size)
        for (i in 0 until sampleCount) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val sample = (hi shl 8) or lo
            val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            boosted[i * 2] = (scaled and 0xFF).toByte()
            boosted[i * 2 + 1] = ((scaled shr 8) and 0xFF).toByte()
        }
        return boosted
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(
        audioSource: Int,
        sampleRate: Int,
        bufferSize: Int,
        preferredMic: AudioDeviceInfo?,
    ): AudioRecord? {
        return try {
            val record = AudioRecord(
                audioSource,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                null
            } else {
                if (preferredMic != null) {
                    record.preferredDevice = preferredMic
                }
                record
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun postToGeminiAudio(
        wavBytes: ByteArray,
        apiKey: String,
        model: String,
        isBangla: Boolean,
    ): String {
        val prompt = if (isBangla) {
            "নিচের অডিওটি মনোযোগ দিয়ে শুনে প্রমিত ও স্বাভাবিক বাংলায় (সঠিক বানান, যুক্তবর্ণ ও যতিচিহ্নসহ) হুবহু লিখে দিন। বাংলার ভেতরে প্রচলিত ইংরেজি শব্দ বাংলা হরফেই স্বাভাবিক বানানে লিখুন। অতিরিক্ত কোনো ব্যাখ্যা বা উদ্ধৃতি চিহ্ন ছাড়া শুধু মূল কথাটুকু লিখুন।"
        } else {
            "Listen carefully to the audio and transcribe it accurately in natural, well-punctuated English. Output ONLY the spoken text without any quotes, markdown, or extra commentary."
        }
        val base64Wav = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val parts = JSONArray()
            .put(JSONObject().apply { put("text", prompt) })
            .put(
                JSONObject().apply {
                    put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", "audio/wav")
                            put("data", base64Wav)
                        },
                    )
                },
            )

        val response = GeminiProofreader.callGenerateContentWithFallback(
            preferredModel = model,
            apiKey = apiKey,
            parts = parts,
            connectTimeoutMs = GEMINI_AUDIO_CONNECT_TIMEOUT_MS,
            readTimeoutMs = GEMINI_AUDIO_READ_TIMEOUT_MS,
        )
        if (response.modelUsed != prefs.geminiModel) {
            prefs.geminiModel = response.modelUsed
        }
        return response.text
    }

    private fun finalizeTranscriptAndCommit(
        rawTranscript: String,
        localeTag: String,
        fromFallback: Boolean,
        alreadyGeminiTranscribed: Boolean = false,
    ) {
        val normalized = GeminiProofreader.normalizeBanglaVoiceText(rawTranscript).trim()
        if (normalized.isEmpty()) {
            activeFlag.set(false)
            emitError(if (prefs.isBanglaMode) "⚠️ অডিও শোনা যায়নি" else "⚠️ No speech detected")
            return
        }

        val shouldProofread = !alreadyGeminiTranscribed && prefs.autoProofreadVoice && prefs.geminiApiKey.isNotBlank()
        if (!shouldProofread) {
            activeFlag.set(false)
            mainHandler.post {
                if (!destroyedFlag.get()) {
                    onCommitText(normalized)
                }
            }
            emitState(
                VoiceUiState(
                    isListening = false,
                    isProcessing = false,
                    engine = EngineType.IDLE,
                    localeTag = localeTag,
                    statusText = if (prefs.isBanglaMode) "✅ লেখা হয়েছে" else "✅ Committed",
                    partialText = "",
                    rmsDb = 0f,
                    isFallback = false,
                ),
            )
            return
        }

        emitState(
            VoiceUiState(
                isListening = false,
                isProcessing = true,
                engine = if (fromFallback) EngineType.WHISPER_FALLBACK else EngineType.ANDROID_SPEECH,
                localeTag = localeTag,
                statusText = "⏳ Gemini বানান ঠিক করছে...",
                partialText = "",
                rmsDb = 0f,
                isFallback = fromFallback,
            ),
        )

        uploadJob = scope.launch {
            val proofreadResult = GeminiProofreader.proofread(normalized, prefs)
            val finalText = proofreadResult.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: normalized
            activeFlag.set(false)
            if (!destroyedFlag.get()) {
                mainHandler.post {
                    if (!destroyedFlag.get()) {
                        onCommitText(finalText)
                    }
                }
                emitState(
                    VoiceUiState(
                        isListening = false,
                        isProcessing = false,
                        engine = EngineType.IDLE,
                        localeTag = localeTag,
                        statusText = if (prefs.isBanglaMode) "✅ লেখা হয়েছে" else "✅ Committed",
                        partialText = "",
                        rmsDb = 0f,
                        isFallback = false,
                    ),
                )
            }
        }
    }

    private fun postToWhisperApi(
        wavBytes: ByteArray,
        endpoint: String,
        apiKey: String,
        model: String,
        langCode: String,
    ): String {
        val boundary = "----BanglaVoiceBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            useCaches = false
            connectTimeout = 15_000
            readTimeout = 35_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }

        try {
            DataOutputStream(connection.outputStream).use { out ->
                fun writeField(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.writeBytes("\r\n")
                }

                writeField("model", model)
                writeField("language", langCode)
                writeField("temperature", "0")
                if (langCode == "bn") {
                    writeField(
                        "prompt",
                        "শুদ্ধ বাংলা বানান, সঠিক যুক্তবর্ণ ও যতিচিহ্ন (। , ?) সহ স্বাভাবিক বাংলা বাক্য।",
                    )
                }

                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"voice_input.wav\"\r\n")
                out.writeBytes("Content-Type: audio/wav\r\n\r\n")
                out.write(wavBytes)
                out.writeBytes("\r\n")
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Whisper HTTP $code")
            }

            val trimmed = body.trim()
            if (trimmed.isEmpty()) return ""
            return try {
                JSONObject(trimmed).optString("text", "").trim()
            } catch (_: Exception) {
                trimmed
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun postToGoogleCloudStt(
        pcmBytes: ByteArray,
        apiKey: String,
        localeTag: String,
    ): String {
        val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
        val url = URL("$GOOGLE_STT_ENDPOINT?key=$encodedKey")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 15_000
            readTimeout = 35_000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        val configJson = JSONObject().apply {
            put("encoding", "LINEAR16")
            put("sampleRateHertz", SAMPLE_RATE_HZ)
            put("languageCode", localeTag)
            put("alternativeLanguageCodes", JSONArray(listOf(if (localeTag == "bn-BD") "en-US" else "bn-BD")))
            put("enableAutomaticPunctuation", true)
        }
        val audioJson = JSONObject().apply {
            put("content", Base64.encodeToString(pcmBytes, Base64.NO_WRAP))
        }
        val payload = JSONObject().apply {
            put("config", configJson)
            put("audio", audioJson)
        }

        try {
            connection.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
                os.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Google STT HTTP $code")
            }

            val root = JSONObject(body)
            val results = root.optJSONArray("results") ?: return ""
            val sb = StringBuilder()
            for (idx in 0 until results.length()) {
                val alternatives = results.optJSONObject(idx)?.optJSONArray("alternatives") ?: continue
                val transcript = alternatives.optJSONObject(0)?.optString("transcript", "")?.trim().orEmpty()
                if (transcript.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append(' ')
                    sb.append(transcript)
                }
            }
            return sb.toString().trim()
        } finally {
            connection.disconnect()
        }
    }

    private fun buildWavBytes(pcmData: ByteArray, sampleRate: Int): ByteArray {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val dataSize = pcmData.size
        val chunkSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        return ByteArray(header.size + pcmData.size).also { out ->
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(pcmData, 0, out, header.size, pcmData.size)
        }
    }

    private fun resolveGoogleRecognitionService(): ComponentName? {
        val intent = Intent(RecognitionService.SERVICE_INTERFACE)
        val services = try {
            appContext.packageManager.queryIntentServices(intent, 0)
        } catch (_: Exception) {
            emptyList()
        }
        val preferredPackages = listOf(
            "com.google.android.tts",
            "com.google.android.as",
            "com.google.android.googlequicksearchbox",
        )
        for (pkg in preferredPackages) {
            val match = services.firstOrNull { it.serviceInfo?.packageName == pkg }
            if (match?.serviceInfo != null) {
                return ComponentName(match.serviceInfo.packageName, match.serviceInfo.name)
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun resetBluetoothScoConflict() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (prefs.preferBuiltInMic) {
                    am.clearCommunicationDevice()
                }
            } else {
                if (am.isBluetoothScoOn) {
                    am.stopBluetoothSco()
                    am.isBluetoothScoOn = false
                }
            }
            if (am.mode != AudioManager.MODE_NORMAL) {
                am.mode = AudioManager.MODE_NORMAL
            }
        } catch (_: Exception) {
        }
    }

    private fun requestVoiceAudioFocus() {
        val am = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { }
            .build()

        audioFocusRequest = focusReq
        try {
            am.requestAudioFocus(focusReq)
        } catch (_: Exception) {
        }
    }

    private fun abandonVoiceAudioFocus() {
        val am = audioManager ?: return
        val focusReq = audioFocusRequest ?: return
        audioFocusRequest = null
        try {
            am.abandonAudioFocusRequest(focusReq)
        } catch (_: Exception) {
        }
    }

    private fun findBuiltInMic(): AudioDeviceInfo? {
        val am = audioManager ?: return null
        return am.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun isAllowedEndpoint(url: String): Boolean {
        return url.startsWith("https://") ||
            url.startsWith("http://127.0.0.1") ||
            url.startsWith("http://localhost")
    }

    private fun releaseSpeechRecognizer() {
        val sr = speechRecognizer
        speechRecognizer = null
        if (sr != null) {
            try {
                sr.cancel()
            } catch (_: Exception) {
            }
            try {
                sr.destroy()
            } catch (_: Exception) {
            }
        }
    }

    private fun emitError(message: String) {
        activeFlag.set(false)
        emitState(
            VoiceUiState(
                isListening = false,
                isProcessing = false,
                engine = EngineType.IDLE,
                localeTag = currentLocale(),
                statusText = message,
                partialText = "",
                rmsDb = 0f,
                isFallback = false,
                errorMessage = message,
            ),
        )
    }

    private fun emitState(state: VoiceUiState) {
        currentState = state
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onUiStateChanged(state)
        } else {
            mainHandler.post {
                if (!destroyedFlag.get()) {
                    onUiStateChanged(state)
                }
            }
        }
    }

    private fun idleLabel(): String = if (prefs.isBanglaMode) "বন্ধ" else "Idle"

    private fun mapSpeechError(error: Int): String {
        val bn = prefs.isBanglaMode
        return when (error) {
            SpeechRecognizer.ERROR_NO_MATCH -> if (bn) "কথা বোঝা যায়নি" else "No speech matched"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (bn) "সময় শেষ, আবার বলুন" else "Speech timeout"
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            -> if (bn) "নেটওয়ার্ক ত্রুটি" else "Network error"
            SpeechRecognizer.ERROR_AUDIO -> if (bn) "মাইক্রোফোন অডিও ত্রুটি" else "Audio capture error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> if (bn) "মাইক্রোফোন অনুমতি নেই" else "Mic permission denied"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (bn) "ভয়েস ইঞ্জিন ব্যস্ত" else "Recognizer busy"
            else -> if (bn) "ভয়েস ত্রুটি ($error)" else "Voice error ($error)"
        }
    }

    internal data class SpeechThresholds(
        val ambientRms: Double,
        val speechThresholdRms: Double,
        val silenceThresholdRms: Double,
    )

    companion object {
        private const val SAMPLE_RATE_HZ = 16_000
        private const val SILENT_WATCHDOG_MS = 3_000L
        private const val ZERO_STREAM_PROBE_MS = 450L
        internal const val CALIBRATION_SKIP_MS = 200L
        internal const val CALIBRATION_WINDOW_MS = 300L
        internal const val AMBIENT_RMS_FLOOR = 40.0
        internal const val AMBIENT_RMS_CEILING = 400.0
        private const val DEFAULT_AMBIENT_RMS = 140.0
        internal const val MIN_SPEECH_RMS = 260.0
        internal const val SPEECH_RMS_CEILING = 520.0
        internal const val CHUNK_PAUSE_FLUSH_MS = 2_600L
        internal const val CHUNK_MAX_SOFT_MS = 26_000L
        internal const val CHUNK_MAX_HARD_MS = 30_000L
        internal const val MIN_MANUAL_FLUSH_DURATION_MS = 450L
        private const val IDLE_ROLLING_CAP_BYTES = SAMPLE_RATE_HZ * 2 * 5
        private const val IDLE_PREROLL_KEEP_BYTES = SAMPLE_RATE_HZ * 2 * 1
        private const val MIN_VALID_PCM_BYTES = 3_200
        private const val MIN_AUDIBLE_PEAK = 120
        private const val GEMINI_AUDIO_CONNECT_TIMEOUT_MS = 12_000
        private const val GEMINI_AUDIO_READ_TIMEOUT_MS = 22_000
        private const val GOOGLE_STT_ENDPOINT = "https://speech.googleapis.com/v1/speech:recognize"

        internal fun computeSpeechThresholds(rawAmbientRms: Double): SpeechThresholds {
            val clampedAmbient = rawAmbientRms.coerceIn(AMBIENT_RMS_FLOOR, AMBIENT_RMS_CEILING)
            val speechThreshold = maxOf(clampedAmbient * 1.3, MIN_SPEECH_RMS).coerceAtMost(SPEECH_RMS_CEILING)
            val silenceThreshold = maxOf(clampedAmbient * 1.15, speechThreshold * 0.78)
                .coerceAtMost(speechThreshold - 30.0)
            return SpeechThresholds(
                ambientRms = clampedAmbient,
                speechThresholdRms = speechThreshold,
                silenceThresholdRms = silenceThreshold,
            )
        }
    }
}
