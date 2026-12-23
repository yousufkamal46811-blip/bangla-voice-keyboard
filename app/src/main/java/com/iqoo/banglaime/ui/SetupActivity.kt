package com.iqoo.banglaime.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MyApplicationTheme
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.voice.VoiceTypingController

class SetupActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.decorView.muteAllClickSoundsRecursively()

        setContent {
            val vm: SetupViewModel = viewModel()
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val clipboardItems by vm.clipboardItems.collectAsStateWithLifecycle()

            val useDarkTheme = when (uiState.themeMode) {
                KeyboardPreferences.THEME_LIGHT -> false
                KeyboardPreferences.THEME_DARK,
                KeyboardPreferences.THEME_AMOLED,
                -> true
                else -> isSystemInDarkTheme()
            }

            MyApplicationTheme(darkTheme = useDarkTheme, dynamicColor = false) {
                SetupCompanionScreen(
                    viewModel = vm,
                    uiState = uiState,
                    clipboardItems = clipboardItems,
                    onOpenImeSettings = {
                        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    onShowImePicker = {
                        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
                    },
                    onOpenAppInfo = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null),
                        )
                        startActivity(intent)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.decorView.muteAllClickSoundsRecursively()
    }
}

private data class SetupNavDestination(
    val label: String,
    val icon: ImageVector,
    val testTag: String,
)

@Composable
private fun SetupCompanionScreen(
    viewModel: SetupViewModel,
    uiState: SetupUiState,
    clipboardItems: List<com.iqoo.banglaime.clipboard.ClipboardItem>,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var voiceUiState by remember {
        mutableStateOf(
            VoiceTypingController.VoiceUiState(
                localeTag = if (uiState.isBanglaMode) "bn-BD" else "en-US",
                statusText = if (uiState.isBanglaMode) "প্রস্তুত" else "Ready",
            ),
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.refreshSystemStatus()
    }

    val sandboxVoiceController = remember(context) {
        VoiceTypingController(
            context = context,
            prefs = viewModel.prefs,
            onRequestMicPermission = {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onCommitText = { committed ->
                val clean = committed.trim()
                if (clean.isNotEmpty()) {
                    viewModel.appendSandboxText("$clean ")
                }
            },
            onUiStateChanged = { nextState ->
                voiceUiState = nextState
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            } else if (event == Lifecycle.Event.ON_STOP) {
                if (sandboxVoiceController.isActiveSession) {
                    sandboxVoiceController.stopAll()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sandboxVoiceController.destroy()
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        val message = uiState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusBanner()
    }

    val destinations = remember {
        listOf(
            SetupNavDestination("Setup", Icons.Default.Home, "nav_setup"),
            SetupNavDestination("Keyboard", Icons.Default.Keyboard, "nav_keyboard"),
            SetupNavDestination("Voice", Icons.Default.Mic, "nav_voice"),
            SetupNavDestination("Clipboard", Icons.Default.ContentPaste, "nav_clipboard"),
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        destinations.forEachIndexed { index, dest ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        destinations.forEachIndexed { index, dest ->
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                    ) {
                        when (selectedTab) {
                            0 -> SetupDashboardTab(
                                state = uiState,
                                voiceState = voiceUiState,
                                onOpenImeSettings = onOpenImeSettings,
                                onShowImePicker = onShowImePicker,
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onOpenAppInfo = onOpenAppInfo,
                                onSandboxTextChange = viewModel::updateSandboxText,
                                onPhoneticInputChange = viewModel::updatePhoneticInput,
                                onToggleVoice = { forceFallback ->
                                    sandboxVoiceController.toggleListening(forceFallback = forceFallback)
                                },
                                onSwitchVoiceLanguage = {
                                    sandboxVoiceController.switchLanguageAndRestart()
                                    viewModel.refreshSystemStatus()
                                },
                            )
                            1 -> KeyboardSettingsTab(
                                state = uiState,
                                onSetTypingMode = viewModel::setTypingMode,
                                onSetSpacebarSwipeAction = viewModel::setSpacebarSwipeAction,
                                onSetShowNumberRow = viewModel::setShowNumberRow,
                                onSetBoldKeyLabels = viewModel::setBoldKeyLabels,
                                onSetHapticFeedbackEnabled = viewModel::setHapticFeedbackEnabled,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetPortraitHeight = viewModel::setPortraitHeight,
                                onSetLandscapeHeight = viewModel::setLandscapeHeight,
                                onSetKeyboardWidthPercent = viewModel::setKeyboardWidthPercent,
                                onSetKeyboardAlignment = viewModel::setKeyboardAlignment,
                                onSetBottomOffsetDp = viewModel::setBottomOffsetDp,
                                onSetKeyFontScalePercent = viewModel::setKeyFontScalePercent,
                                onResetDefaults = viewModel::resetLayoutDefaults,
                            )
                            2 -> VoiceSettingsTab(
                                state = uiState,
                                onSetSttProvider = viewModel::setSttProvider,
                                onSetPreferBuiltInMic = viewModel::setPreferBuiltInMic,
                                onSaveWhisperConfig = viewModel::saveWhisperConfig,
                                onSetAutoProofreadVoice = viewModel::setAutoProofreadVoice,
                                onSetVoiceAutoStopSeconds = viewModel::setVoiceAutoStopSeconds,
                                onSaveGeminiConfig = viewModel::saveGeminiConfig,
                                onTestGeminiApi = viewModel::testGeminiApi,
                            )
                            3 -> ClipboardVaultTab(
                                state = uiState,
                                items = clipboardItems,
                                onSetTtlMinutes = viewModel::setClipboardTtl,
                                onAddManualClip = viewModel::addManualClip,
                                onCaptureSystemClip = viewModel::captureCurrentClipboard,
                                onCopyClip = viewModel::copyClipToSystem,
                                onTogglePin = viewModel::togglePin,
                                onDeleteClip = viewModel::deleteClip,
                                onClearUnpinned = viewModel::clearUnpinnedClips,
                            )
                        }
                    }
                }
            }
        }
    }
}
