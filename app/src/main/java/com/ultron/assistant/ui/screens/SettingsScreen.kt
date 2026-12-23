package com.ultron.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.model.AiProvider
import com.ultron.assistant.ui.UltronUiState
import com.ultron.assistant.ui.theme.UltronBlack
import com.ultron.assistant.ui.theme.UltronBorder
import com.ultron.assistant.ui.theme.UltronDarkRed
import com.ultron.assistant.ui.theme.UltronHotCore
import com.ultron.assistant.ui.theme.UltronMuted
import com.ultron.assistant.ui.theme.UltronRed
import com.ultron.assistant.ui.theme.UltronSilver
import com.ultron.assistant.ui.theme.UltronSuccess
import com.ultron.assistant.ui.theme.UltronSurfaceElevated
import com.ultron.assistant.ui.theme.UltronWhite

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: UltronUiState,
    onProviderSelected: (AiProvider) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onPrimaryModelChange: (String) -> Unit,
    onAutoVoiceChange: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSave: () -> Unit,
    onTestApi: () -> Unit,
    onBack: () -> Unit
) {
    val selectedProvider = uiState.selectedProviderInput
    var showApiKey by remember(selectedProvider) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = UltronWhite
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "ULTRON SETTINGS",
                color = UltronWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Provider Switcher
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "AI PROVIDER",
                    color = UltronRed,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AiProvider.entries.forEach { provider ->
                        val selected = selectedProvider == provider
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onProviderSelected(provider) },
                            color = if (selected) UltronDarkRed else UltronSurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) UltronRed else UltronBorder
                            )
                        ) {
                            Text(
                                text = provider.shortLabel,
                                color = if (selected) UltronWhite else UltronSilver,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            // API Key Input
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = when (selectedProvider) {
                        AiProvider.OPENROUTER -> "OPENROUTER API KEY"
                        AiProvider.GEMINI -> "GEMINI API KEY"
                    },
                    color = UltronRed,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )

                OutlinedTextField(
                    value = uiState.apiKeyInput,
                    onValueChange = onApiKeyChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = when (selectedProvider) {
                                AiProvider.OPENROUTER -> "Paste your OpenRouter API key (sk-or-...)"
                                AiProvider.GEMINI -> "Paste your Google Gemini API key"
                            },
                            color = UltronMuted
                        )
                    },
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                tint = UltronSilver
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = UltronWhite,
                        unfocusedTextColor = UltronWhite,
                        cursorColor = UltronRed,
                        focusedBorderColor = UltronRed,
                        unfocusedBorderColor = UltronBorder,
                        focusedContainerColor = UltronSurfaceElevated,
                        unfocusedContainerColor = UltronSurfaceElevated
                    )
                )

                Text(
                    text = when (selectedProvider) {
                        AiProvider.OPENROUTER ->
                            "Free models via OpenRouter. Stored locally via SharedPreferences. Never hardcoded."
                        AiProvider.GEMINI ->
                            "Stored locally via Android SharedPreferences. Never hardcoded."
                    },
                    color = UltronMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Primary Model Selector / Input
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PRIMARY MODEL",
                    color = UltronRed,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )

                OutlinedTextField(
                    value = uiState.primaryModelInput,
                    onValueChange = onPrimaryModelChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = selectedProvider.defaultModel,
                            color = UltronMuted
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = UltronWhite,
                        unfocusedTextColor = UltronWhite,
                        cursorColor = UltronRed,
                        focusedBorderColor = UltronRed,
                        unfocusedBorderColor = UltronBorder,
                        focusedContainerColor = UltronSurfaceElevated,
                        unfocusedContainerColor = UltronSurfaceElevated
                    )
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    selectedProvider.availableModels.forEach { model ->
                        val selected = uiState.primaryModelInput.trim() == model
                        FilterChip(
                            selected = selected,
                            onClick = { onPrimaryModelChange(model) },
                            label = {
                                Text(
                                    text = model,
                                    color = if (selected) UltronWhite else UltronSilver
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = UltronSurfaceElevated,
                                selectedContainerColor = UltronDarkRed,
                                labelColor = UltronSilver,
                                selectedLabelColor = UltronWhite
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = UltronBorder,
                                selectedBorderColor = UltronRed
                            )
                        )
                    }
                }

                val activeChain = SettingsRepository.buildModelChain(
                    primaryModel = uiState.primaryModelInput,
                    provider = selectedProvider
                )
                Surface(
                    color = UltronSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, UltronBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "AUTOMATIC FALLBACK CHAIN",
                            color = UltronSilver,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = activeChain.joinToString("  →  "),
                            color = UltronHotCore,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // Auto Voice Assistant Toggle
            Surface(
                color = UltronSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (uiState.isAutoVoiceEnabled) UltronRed.copy(alpha = 0.65f) else UltronBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "AUTO VOICE ASSISTANT",
                            color = UltronRed,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = "Automatically listen for your next command after ULTRON finishes speaking.",
                            color = UltronSilver,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = uiState.isAutoVoiceEnabled,
                        onCheckedChange = onAutoVoiceChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = UltronWhite,
                            checkedTrackColor = UltronRed,
                            uncheckedThumbColor = UltronSilver,
                            uncheckedTrackColor = UltronBlack,
                            uncheckedBorderColor = UltronBorder
                        )
                    )
                }
            }

            // Full Phone Control (Accessibility) Card
            Surface(
                color = UltronSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (uiState.isAccessibilityEnabled) {
                        UltronSuccess.copy(alpha = 0.7f)
                    } else {
                        UltronBorder
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "FULL PHONE CONTROL (ACCESSIBILITY)",
                            color = UltronRed,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Surface(
                            color = if (uiState.isAccessibilityEnabled) {
                                UltronSuccess.copy(alpha = 0.16f)
                            } else {
                                UltronDarkRed.copy(alpha = 0.55f)
                            },
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.isAccessibilityEnabled) UltronSuccess else UltronRed
                            )
                        ) {
                            Text(
                                text = if (uiState.isAccessibilityEnabled) "ACTIVE" else "NOT ENABLED",
                                color = if (uiState.isAccessibilityEnabled) UltronSuccess else UltronHotCore,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = if (uiState.isAccessibilityEnabled) {
                            "ULTRON Accessibility Service is Active. Voice and text commands can trigger Home, Back, Recents, Notifications, Quick Settings, Lock Screen, and Screenshot."
                        } else {
                            "Optional: Enable \"ULTRON System Control\" in Android Accessibility Settings to unlock system actions (Home, Back, Recents, Notifications, Quick Settings, Lock Screen, Screenshot)."
                        },
                        color = UltronSilver,
                        style = MaterialTheme.typography.bodySmall
                    )

                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (uiState.isAccessibilityEnabled) UltronSuccess else UltronRed
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = UltronWhite
                        )
                    ) {
                        Text(
                            text = if (uiState.isAccessibilityEnabled) {
                                "Open Accessibility Settings"
                            } else {
                                "Enable Accessibility"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onSave,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UltronRed,
                        contentColor = UltronWhite
                    )
                ) {
                    Text(
                        text = "Save",
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onTestApi,
                    enabled = !uiState.isTestingApi,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, UltronRed),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = UltronWhite
                    )
                ) {
                    if (uiState.isTestingApi) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = UltronRed,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Testing...")
                    } else {
                        Text(
                            text = "Test API",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Live API Test Output
            uiState.testResult?.let { result ->
                val accentColor = if (result.success) UltronSuccess else UltronRed
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = UltronSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, accentColor)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = if (result.success) {
                                "TEST PASSED • ${result.modelUsed ?: "UNKNOWN"}"
                            } else {
                                "TEST FAILED"
                            },
                            color = accentColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = result.message,
                            color = UltronWhite,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (!uiState.statusHint.isNullOrBlank()) {
                Text(
                    text = uiState.statusHint,
                    color = UltronHotCore,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
