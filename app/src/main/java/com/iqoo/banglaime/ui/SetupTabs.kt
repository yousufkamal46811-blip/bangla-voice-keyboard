package com.iqoo.banglaime.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.iqoo.banglaime.clipboard.ClipboardItem
import com.iqoo.banglaime.prefs.KeyboardPreferences
import com.iqoo.banglaime.voice.VoiceTypingController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SetupDashboardTab(
    state: SetupUiState,
    voiceState: VoiceTypingController.VoiceUiState,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onSandboxTextChange: (String) -> Unit,
    onPhoneticInputChange: (String) -> Unit,
    onToggleVoice: (Boolean) -> Unit,
    onSwitchVoiceLanguage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Hero Banner Card
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_keyboard_hero_1797959590350),
                    contentDescription = stringResource(id = R.string.cd_hero_banner),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x660A1012),
                                    Color(0xE80A1012),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = if (state.isImeEnabled) "IME Enabled" else "IME Off",
                            active = state.isImeEnabled,
                        )
                        StatusPill(
                            text = if (state.isImeSelected) "Active" else "Not Default",
                            active = state.isImeSelected,
                        )
                        StatusPill(
                            text = if (state.hasMicPermission) "Mic Ready" else "Mic Needed",
                            active = state.hasMicPermission,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Bangla Voice Keyboard",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                        )
                        Text(
                            text = stringResource(id = R.string.setup_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB5CEC8),
                        )
                    }
                }
            }
        }

        // 3-Step Activation Checklist
        Text(
            text = "Activation Checklist",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )

        SetupStepCard(
            title = stringResource(id = R.string.step_enable_title),
            subtitle = stringResource(id = R.string.step_enable_desc),
            completed = state.isImeEnabled,
            actionLabel = if (state.isImeEnabled) "Manage" else "Enable",
            testTag = "step_enable_ime_button",
            onClick = onOpenImeSettings,
        )

        SetupStepCard(
            title = stringResource(id = R.string.step_select_title),
            subtitle = stringResource(id = R.string.step_select_desc),
            completed = state.isImeSelected,
            actionLabel = if (state.isImeSelected) "Switch" else "Select",
            testTag = "step_select_ime_button",
            onClick = onShowImePicker,
        )

        SetupStepCard(
            title = stringResource(id = R.string.step_mic_title),
            subtitle = stringResource(id = R.string.step_mic_desc),
            completed = state.hasMicPermission,
            actionLabel = if (state.hasMicPermission) "Granted" else "Allow",
            testTag = "step_mic_permission_button",
            onClick = onRequestMicPermission,
        )

        // Live Voice + Keyboard Sandbox
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Live Keyboard & Voice Sandbox",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }

                OutlinedTextField(
                    value = state.sandboxText,
                    onValueChange = onSandboxTextChange,
                    label = { Text("Tap here to test Bangla Voice Keyboard") },
                    placeholder = { Text("এখানে বাংলা বা English টাইপ করুন...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sandbox_text_input"),
                )

                // Embedded VoiceWaveformView + Live Controls
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AndroidView(
                                factory = { ctx -> VoiceWaveformView(ctx) },
                                update = { view ->
                                    if (voiceState.isListening) {
                                        view.pushRmsLevel(voiceState.rmsDb, voiceState.isFallback)
                                    } else {
                                        view.reset()
                                    }
                                },
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(38.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (voiceState.partialText.isNotBlank()) {
                                        voiceState.partialText
                                    } else {
                                        voiceState.statusText
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${voiceState.localeTag} • ${voiceState.engine.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { onToggleVoice(false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sandbox_mic_button"),
                            ) {
                                Icon(
                                    imageVector = if (voiceState.isListening) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = stringResource(id = R.string.cd_mic_toggle),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (voiceState.isListening) "Stop" else "Speak")
                            }

                            OutlinedButton(
                                onClick = onSwitchVoiceLanguage,
                                modifier = Modifier.testTag("sandbox_lang_switch_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Translate,
                                    contentDescription = stringResource(id = R.string.cd_switch_lang),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (state.isBanglaMode) "BN" else "EN")
                            }

                            OutlinedButton(
                                onClick = { onToggleVoice(true) },
                                modifier = Modifier.testTag("sandbox_whisper_button"),
                            ) {
                                Text("Whisper")
                            }
                        }
                    }
                }
            }
        }

        // Live Bangla Phonetic Engine Preview
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Bangla Phonetic Engine Test",
                    style = MaterialTheme.typography.titleLarge,
                )
                OutlinedTextField(
                    value = state.phoneticInput,
                    onValueChange = onPhoneticInputChange,
                    label = { Text("Type English phonetics (e.g. ami bangla bhalobashi)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phonetic_test_input"),
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.phoneticOutput.ifEmpty { "—" },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
                if (state.phoneticSuggestions.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.phoneticSuggestions.forEach { chipText ->
                            SuggestionChip(
                                onClick = { onSandboxTextChange(state.sandboxText + "$chipText ") },
                                label = { Text(chipText) },
                            )
                        }
                    }
                }
            }
        }

        // iQOO Z11 Turbo / OriginOS Reliability Note
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "iQOO Z11 Turbo • OriginOS Tip",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Set Battery Usage to Unrestricted & enable Auto-Start so clipboard sync and low-latency voice typing never sleep.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = onOpenAppInfo,
                    modifier = Modifier.testTag("open_app_info_button"),
                ) {
                    Text("App Info")
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun KeyboardSettingsTab(
    state: SetupUiState,
    onSetTypingMode: (String) -> Unit,
    onSetSpacebarSwipeAction: (String) -> Unit,
    onSetShowNumberRow: (Boolean) -> Unit,
    onSetBoldKeyLabels: (Boolean) -> Unit,
    onSetKeySoundEnabled: (Boolean) -> Unit,
    onSetThemeMode: (String) -> Unit,
    onSetPortraitHeight: (Int) -> Unit,
    onSetLandscapeHeight: (Int) -> Unit,
    onSetKeyboardWidthPercent: (Int) -> Unit,
    onSetKeyboardAlignment: (String) -> Unit,
    onSetBottomOffsetDp: (Int) -> Unit,
    onSetKeyFontScalePercent: (Int) -> Unit,
    onResetDefaults: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Keyboard & Layout",
                style = MaterialTheme.typography.headlineSmall,
            )
            OutlinedButton(
                onClick = onResetDefaults,
                modifier = Modifier.testTag("reset_layout_defaults_button"),
            ) {
                Text("ডিফল্ট রিসেট")
            }
        }

        // 3 Typing Modes + Spacebar Swipe
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Active Typing Mode", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        KeyboardPreferences.MODE_AVRO to "অভ্র (Phonetic)",
                        KeyboardPreferences.MODE_BANGLA_DIRECT to "বাংলা (Probhat)",
                        KeyboardPreferences.MODE_ENGLISH to "English",
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = state.typingMode == mode,
                            onClick = { onSetTypingMode(mode) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("typing_mode_chip_$mode"),
                        )
                    }
                }

                Text("Spacebar Horizontal Swipe", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.spacebarSwipeAction == KeyboardPreferences.SWIPE_MODE_SWITCH,
                        onClick = { onSetSpacebarSwipeAction(KeyboardPreferences.SWIPE_MODE_SWITCH) },
                        label = { Text("Mode Switch") },
                        modifier = Modifier.testTag("swipe_mode_switch_chip"),
                    )
                    FilterChip(
                        selected = state.spacebarSwipeAction == KeyboardPreferences.SWIPE_CURSOR_SLIDE,
                        onClick = { onSetSpacebarSwipeAction(KeyboardPreferences.SWIPE_CURSOR_SLIDE) },
                        label = { Text("Cursor Slide") },
                        modifier = Modifier.testTag("swipe_cursor_slide_chip"),
                    )
                }

                ToggleSettingRow(
                    title = "Dedicated Number Row",
                    subtitle = "Show ১–০ / 1–0 row above letters (default OFF)",
                    checked = state.showNumberRow,
                    testTag = "toggle_number_row",
                    onCheckedChange = onSetShowNumberRow,
                )
                ToggleSettingRow(
                    title = "Bold Key Letters",
                    subtitle = "Render primary keycap labels in bold weight",
                    checked = state.boldKeyLabels,
                    testTag = "toggle_bold_labels",
                    onCheckedChange = onSetBoldKeyLabels,
                )
                ToggleSettingRow(
                    title = "Key Click Sound",
                    subtitle = "Muted by default for silent typing; toggle ON to hear system key clicks",
                    checked = state.keySoundEnabled,
                    testTag = "toggle_key_sound",
                    onCheckedChange = onSetKeySoundEnabled,
                )
            }
        }

        // Theme Picker
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Keyboard Theme", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        KeyboardPreferences.THEME_DARK to "Charcoal Dark",
                        KeyboardPreferences.THEME_LIGHT to "Light",
                        KeyboardPreferences.THEME_AMOLED to "AMOLED",
                        KeyboardPreferences.THEME_SYSTEM to "System",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = state.themeMode == key,
                            onClick = { onSetThemeMode(key) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("theme_chip_$key"),
                        )
                    }
                }
            }
        }

        // Size, Font & Position Customizer
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Size, Font & Position", style = MaterialTheme.typography.titleMedium)

                LabeledSlider(
                    title = "Portrait Height",
                    valueLabel = "${state.portraitHeightDp} dp",
                    value = state.portraitHeightDp.toFloat(),
                    range = KeyboardPreferences.MIN_PORTRAIT_HEIGHT_DP.toFloat()..
                        KeyboardPreferences.MAX_PORTRAIT_HEIGHT_DP.toFloat(),
                    testTag = "portrait_height_slider",
                    onChange = { onSetPortraitHeight(it.roundToInt()) },
                )

                LabeledSlider(
                    title = "Landscape Height",
                    valueLabel = "${state.landscapeHeightDp} dp",
                    value = state.landscapeHeightDp.toFloat(),
                    range = KeyboardPreferences.MIN_LANDSCAPE_HEIGHT_DP.toFloat()..
                        KeyboardPreferences.MAX_LANDSCAPE_HEIGHT_DP.toFloat(),
                    testTag = "landscape_height_slider",
                    onChange = { onSetLandscapeHeight(it.roundToInt()) },
                )

                LabeledSlider(
                    title = "Keyboard Width",
                    valueLabel = "${state.keyboardWidthPercent}%",
                    value = state.keyboardWidthPercent.toFloat(),
                    range = KeyboardPreferences.MIN_WIDTH_PERCENT.toFloat()..
                        KeyboardPreferences.MAX_WIDTH_PERCENT.toFloat(),
                    testTag = "keyboard_width_slider",
                    onChange = { onSetKeyboardWidthPercent(it.roundToInt()) },
                )

                Text("Horizontal Alignment", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        KeyboardPreferences.ALIGN_LEFT to "বামে (Left)",
                        KeyboardPreferences.ALIGN_CENTER to "মাঝে (Center)",
                        KeyboardPreferences.ALIGN_RIGHT to "ডানে (Right)",
                    ).forEach { (align, label) ->
                        FilterChip(
                            selected = state.keyboardAlignment == align,
                            onClick = { onSetKeyboardAlignment(align) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("align_chip_$align"),
                        )
                    }
                }

                LabeledSlider(
                    title = "Vertical Bottom Offset",
                    valueLabel = "${state.bottomOffsetDp} dp",
                    value = state.bottomOffsetDp.toFloat(),
                    range = KeyboardPreferences.MIN_BOTTOM_OFFSET_DP.toFloat()..
                        KeyboardPreferences.MAX_BOTTOM_OFFSET_DP.toFloat(),
                    testTag = "bottom_offset_slider",
                    onChange = { onSetBottomOffsetDp(it.roundToInt()) },
                )

                LabeledSlider(
                    title = "Key Font Size Scale",
                    valueLabel = "${state.keyFontScalePercent}%",
                    value = state.keyFontScalePercent.toFloat(),
                    range = KeyboardPreferences.MIN_FONT_SCALE_PERCENT.toFloat()..
                        KeyboardPreferences.MAX_FONT_SCALE_PERCENT.toFloat(),
                    testTag = "font_scale_slider",
                    onChange = { onSetKeyFontScalePercent(it.roundToInt()) },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun LabeledSlider(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
fun VoiceSettingsTab(
    state: SetupUiState,
    onSetSttProvider: (String) -> Unit,
    onSetPreferBuiltInMic: (Boolean) -> Unit,
    onSaveWhisperConfig: (endpoint: String, model: String, apiKey: String) -> Unit,
    onSetAutoProofreadVoice: (Boolean) -> Unit,
    onSetVoiceAutoStopSeconds: (Int) -> Unit,
    onSaveGeminiConfig: (model: String, apiKey: String) -> Unit,
    onTestGeminiApi: (model: String, apiKey: String) -> Unit,
) {
    var endpointDraft by remember(state.whisperEndpoint) { mutableStateOf(state.whisperEndpoint) }
    var modelDraft by remember(state.whisperModel) { mutableStateOf(state.whisperModel) }
    var apiKeyDraft by remember(state.sttApiKey) { mutableStateOf(state.sttApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    var geminiModelDraft by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var geminiKeyDraft by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Voice Typing & AI Proofreader",
            style = MaterialTheme.typography.headlineSmall,
        )

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Primary Speech Engine", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.sttProvider == KeyboardPreferences.PROVIDER_GEMINI,
                        onClick = { onSetSttProvider(KeyboardPreferences.PROVIDER_GEMINI) },
                        label = { Text("✨ Direct Gemini Audio") },
                        modifier = Modifier.testTag("provider_gemini_chip"),
                    )
                    FilterChip(
                        selected = state.sttProvider == KeyboardPreferences.PROVIDER_WHISPER,
                        onClick = { onSetSttProvider(KeyboardPreferences.PROVIDER_WHISPER) },
                        label = { Text("Groq / Whisper") },
                        modifier = Modifier.testTag("provider_whisper_chip"),
                    )
                    FilterChip(
                        selected = state.sttProvider == KeyboardPreferences.PROVIDER_ANDROID,
                        onClick = { onSetSttProvider(KeyboardPreferences.PROVIDER_ANDROID) },
                        label = { Text("Android Speech") },
                        modifier = Modifier.testTag("provider_android_chip"),
                    )
                    FilterChip(
                        selected = state.sttProvider == KeyboardPreferences.PROVIDER_GOOGLE_STT,
                        onClick = { onSetSttProvider(KeyboardPreferences.PROVIDER_GOOGLE_STT) },
                        label = { Text("Google Cloud STT") },
                        modifier = Modifier.testTag("provider_google_stt_chip"),
                    )
                }

                ToggleSettingRow(
                    title = "Prefer Built-in Microphone",
                    subtitle = "Routes Whisper capture to internal mic to avoid Bluetooth SCO lag on OriginOS",
                    checked = state.preferBuiltInMic,
                    testTag = "toggle_builtin_mic",
                    onCheckedChange = onSetPreferBuiltInMic,
                )

                Text("Voice Auto-Stop (Complete Silence Timeout)", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.voiceAutoStopSeconds == KeyboardPreferences.DEFAULT_VOICE_AUTO_STOP_SECONDS,
                        onClick = { onSetVoiceAutoStopSeconds(KeyboardPreferences.DEFAULT_VOICE_AUTO_STOP_SECONDS) },
                        label = { Text("18s • Continuous (Default)") },
                        modifier = Modifier.testTag("voice_autostop_18_chip"),
                    )
                    FilterChip(
                        selected = state.voiceAutoStopSeconds == KeyboardPreferences.VOICE_AUTO_STOP_HANDS_FREE_SECONDS,
                        onClick = { onSetVoiceAutoStopSeconds(KeyboardPreferences.VOICE_AUTO_STOP_HANDS_FREE_SECONDS) },
                        label = { Text("6s • Hands-Free") },
                        modifier = Modifier.testTag("voice_autostop_6_chip"),
                    )
                }
            }
        }

        // Groq / Whisper Configuration
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Groq / Whisper STT Configuration", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Pre-configured for Groq Whisper Large v3 with Bangla prompt conditioning. Long-press the mic icon anytime to force AudioRecord Whisper capture.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = endpointDraft,
                    onValueChange = { endpointDraft = it },
                    label = { Text("Whisper Endpoint (HTTPS)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whisper_endpoint_input"),
                )

                OutlinedTextField(
                    value = modelDraft,
                    onValueChange = { modelDraft = it },
                    label = { Text("Whisper Model") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whisper_model_input"),
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SuggestionChip(
                        onClick = {
                            endpointDraft = KeyboardPreferences.DEFAULT_WHISPER_ENDPOINT
                            modelDraft = KeyboardPreferences.DEFAULT_WHISPER_MODEL
                        },
                        label = { Text("Groq whisper-large-v3") },
                    )
                    SuggestionChip(
                        onClick = {
                            endpointDraft = "https://api.openai.com/v1/audio/transcriptions"
                            modelDraft = "whisper-1"
                        },
                        label = { Text("OpenAI whisper-1") },
                    )
                }

                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = { Text("Groq / Whisper API Key") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = stringResource(id = R.string.cd_toggle_key_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whisper_apikey_input"),
                )

                Button(
                    onClick = { onSaveWhisperConfig(endpointDraft, modelDraft, apiKeyDraft) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_whisper_config_button"),
                ) {
                    Text("Save Whisper Settings")
                }
            }
        }

        // Gemini AI Auto-Proofreader Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("✨ Gemini AI Auto-Proofreader", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Automatically fixes Bangla & English spelling, juktoborno, and punctuation after voice typing, or tap ✨ বানান on the keyboard toolbar to proofread typed text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ToggleSettingRow(
                    title = "Auto-Proofread Voice Output",
                    subtitle = "Run Gemini spelling cleanup before committing dictated text",
                    checked = state.autoProofreadVoice,
                    testTag = "toggle_auto_proofread_voice",
                    onCheckedChange = onSetAutoProofreadVoice,
                )

                OutlinedTextField(
                    value = geminiModelDraft,
                    onValueChange = { geminiModelDraft = it },
                    label = { Text("Gemini Model") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_model_input"),
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "gemini-3.5-flash-lite",
                        "gemini-2.5-flash-lite",
                        "gemini-flash-latest",
                    ).forEach { preset ->
                        SuggestionChip(
                            onClick = { geminiModelDraft = preset },
                            label = { Text(preset) },
                        )
                    }
                }

                OutlinedTextField(
                    value = geminiKeyDraft,
                    onValueChange = { geminiKeyDraft = it },
                    label = { Text("Gemini API Key") },
                    singleLine = true,
                    visualTransformation = if (showGeminiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                            Icon(
                                imageVector = if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = stringResource(id = R.string.cd_toggle_key_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_apikey_input"),
                )

                Button(
                    onClick = { onSaveGeminiConfig(geminiModelDraft, geminiKeyDraft) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_gemini_config_button"),
                ) {
                    Text("Save Gemini AI Settings")
                }

                OutlinedButton(
                    onClick = { onTestGeminiApi(geminiModelDraft, geminiKeyDraft) },
                    enabled = !state.isTestingGemini,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_gemini_api_button"),
                ) {
                    if (state.isTestingGemini) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Testing Gemini API...")
                    } else {
                        Text("Test Gemini API")
                    }
                }

                val testResult = state.geminiTestResult
                if (!testResult.isNullOrBlank()) {
                    val containerColor = when (state.geminiTestSuccess) {
                        true -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        false -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
                        null -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val contentColor = when (state.geminiTestSuccess) {
                        true -> MaterialTheme.colorScheme.onPrimaryContainer
                        false -> MaterialTheme.colorScheme.onErrorContainer
                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = containerColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_test_result_banner"),
                    ) {
                        Text(
                            text = testResult,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun ClipboardVaultTab(
    state: SetupUiState,
    items: List<ClipboardItem>,
    onSetTtlMinutes: (Int) -> Unit,
    onAddManualClip: (String) -> Unit,
    onCaptureSystemClip: () -> Unit,
    onCopyClip: (String) -> Unit,
    onTogglePin: (ClipboardItem) -> Unit,
    onDeleteClip: (Long) -> Unit,
    onClearUnpinned: () -> Unit,
) {
    var quickClipText by remember { mutableStateOf("") }
    val timeFormatter = remember { SimpleDateFormat("MMM d • HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Clipboard Vault (${items.size})",
                style = MaterialTheme.typography.headlineSmall,
            )
            OutlinedButton(
                onClick = onClearUnpinned,
                modifier = Modifier.testTag("clear_unpinned_clips_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Clear Unpinned")
            }
        }

        // TTL Retention Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Auto-Expire Unpinned Clips (WorkManager)",
                    style = MaterialTheme.typography.titleMedium,
                )
                val ttlChoices = listOf(
                    60 to "1h",
                    360 to "6h",
                    390 to "6.5h",
                    420 to "7h",
                    1440 to "24h",
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ttlChoices.forEach { (minutes, label) ->
                        FilterChip(
                            selected = state.clipboardTtlMinutes == minutes,
                            onClick = { onSetTtlMinutes(minutes) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("ttl_chip_$minutes"),
                        )
                    }
                }
            }
        }

        // Quick Add / Capture
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = quickClipText,
                        onValueChange = { quickClipText = it },
                        label = { Text("Save snippet to keyboard clipboard") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_clip_input"),
                    )
                    Button(
                        onClick = {
                            if (quickClipText.isNotBlank()) {
                                onAddManualClip(quickClipText)
                                quickClipText = ""
                            }
                        },
                        modifier = Modifier.testTag("add_clip_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add clip",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = onCaptureSystemClip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("capture_system_clipboard_button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Current System Clipboard")
                }
            }
        }

        if (items.isEmpty()) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = "No Clipboard History Yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Anything you copy while using Bangla Voice Keyboard will appear here automatically. Pin important clips to keep them forever.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items.forEach { clip ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (clip.isPinned) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = clip.content,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    if (clip.isPinned) append("Pinned • ")
                                    append(timeFormatter.format(Date(clip.createdAt)))
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (clip.isPinned) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        IconButton(onClick = { onCopyClip(clip.content) }) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = stringResource(id = R.string.cd_copy_clip),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onTogglePin(clip) }) {
                            Icon(
                                imageVector = if (clip.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = stringResource(id = R.string.cd_pin_clip),
                                tint = if (clip.isPinned) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onDeleteClip(clip.id) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(id = R.string.cd_delete_clip),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun StatusPill(text: String, active: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) Color(0xFF10B981).copy(alpha = 0.25f) else Color(0xFFF59E0B).copy(alpha = 0.25f),
        border = BorderStroke(
            width = 1.dp,
            color = if (active) Color(0xFF34D399) else Color(0xFFFBBF24),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (active) Color(0xFF34D399) else Color(0xFFFBBF24)),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun SetupStepCard(
    title: String,
    subtitle: String,
    completed: Boolean,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (completed) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (completed) Icons.Default.CheckCircle else Icons.Default.Tune,
                contentDescription = null,
                tint = if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(26.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onClick,
                colors = if (completed) {
                    ButtonDefaults.filledTonalButtonColors()
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag(testTag),
            ) {
                Text(actionLabel)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
