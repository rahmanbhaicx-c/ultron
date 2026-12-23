package com.ultron.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.assistant.data.SettingsRepository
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
    onApiKeyChange: (String) -> Unit,
    onPrimaryModelChange: (String) -> Unit,
    onSave: () -> Unit,
    onTestApi: () -> Unit,
    onBack: () -> Unit
) {
    var showApiKey by remember { mutableStateOf(false) }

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
            // API Key Input
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "GEMINI API KEY",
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
                            text = "Paste your Google Gemini API key",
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
                    text = "Stored locally via Android SharedPreferences. Never hardcoded.",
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
                            text = SettingsRepository.DEFAULT_PRIMARY_MODEL,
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
                    SettingsRepository.AVAILABLE_MODELS.forEach { model ->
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

                val activeChain = SettingsRepository.buildModelChain(uiState.primaryModelInput)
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
