package com.ultron.assistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ultron.assistant.model.AssistantState
import com.ultron.assistant.model.ChatMessage
import com.ultron.assistant.model.MessageRole
import com.ultron.assistant.ui.UltronUiState
import com.ultron.assistant.ui.components.UltronSphere
import com.ultron.assistant.ui.theme.UltronBlack
import com.ultron.assistant.ui.theme.UltronBorder
import com.ultron.assistant.ui.theme.UltronDarkRed
import com.ultron.assistant.ui.theme.UltronHotCore
import com.ultron.assistant.ui.theme.UltronMuted
import com.ultron.assistant.ui.theme.UltronRed
import com.ultron.assistant.ui.theme.UltronSilver
import com.ultron.assistant.ui.theme.UltronSurface
import com.ultron.assistant.ui.theme.UltronSurfaceElevated
import com.ultron.assistant.ui.theme.UltronUserBubble
import com.ultron.assistant.ui.theme.UltronWhite

@Composable
fun UltronMainScreen(
    uiState: UltronUiState,
    onInputTextChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onPermissionDenied: () -> Unit,
    onToggleMuteOrStop: () -> Unit,
    onClearChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartListening()
        } else {
            onPermissionDenied()
        }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val handleMicTap = {
        if (uiState.assistantState == AssistantState.LISTENING) {
            onStopListening()
        } else {
            val permissionState = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            )
            if (permissionState == PackageManager.PERMISSION_GRANTED) {
                onStartListening()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val statusText = when (uiState.assistantState) {
        AssistantState.IDLE -> "online. Bolo Boss."
        AssistantState.LISTENING -> "listening... speak now"
        AssistantState.PROCESSING -> "processing..."
        AssistantState.SPEAKING -> "speaking..."
    }

    val hasConversation = uiState.messages.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Command Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(UltronRed)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SYS // ${uiState.activeModel.uppercase()}",
                    color = UltronSilver,
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.2.sp
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasConversation) {
                    IconButton(onClick = onClearChat) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Clear conversation",
                            tint = UltronSilver
                        )
                    }
                }

                IconButton(onClick = onToggleMuteOrStop) {
                    val isSpeaking = uiState.assistantState == AssistantState.SPEAKING
                    Icon(
                        imageVector = when {
                            isSpeaking -> Icons.Rounded.Stop
                            uiState.isMuted -> Icons.Rounded.VolumeOff
                            else -> Icons.Rounded.VolumeUp
                        },
                        contentDescription = when {
                            isSpeaking -> "Stop speaking"
                            uiState.isMuted -> "Unmute voice"
                            else -> "Mute voice"
                        },
                        tint = when {
                            isSpeaking -> UltronRed
                            uiState.isMuted -> UltronMuted
                            else -> UltronWhite
                        }
                    )
                }

                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = UltronWhite
                    )
                }
            }
        }

        // Missing API Key Prompt Banner
        if (!uiState.hasApiKey) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable(onClick = onOpenSettings),
                color = UltronSurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, UltronRed.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "Gemini API key not configured. Tap here to open Settings, Boss.",
                    color = UltronHotCore,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        // Hero Sphere + Transcript Area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .padding(top = if (hasConversation) 4.dp else 28.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                UltronSphere(
                    state = uiState.assistantState,
                    voiceRms = uiState.voiceRms,
                    modifier = Modifier.size(if (hasConversation) 168.dp else 248.dp)
                )

                Spacer(modifier = Modifier.height(if (hasConversation) 6.dp else 14.dp))

                Text(
                    text = "ULTRON",
                    color = UltronWhite,
                    fontSize = if (hasConversation) 24.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = statusText,
                    color = UltronRed,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp
                )

                if (uiState.partialSpeechText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "\"${uiState.partialSpeechText}\"",
                        color = UltronSilver,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }

                if (!uiState.statusHint.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = uiState.statusHint,
                        color = UltronHotCore.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }

            if (hasConversation) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { message ->
                        TranscriptBubble(message = message)
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Tap the mic or type a command below, Boss.",
                    color = UltronMuted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 14.dp)
                )
            }
        }

        // Bottom Input + Mic Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(UltronSurface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = uiState.inputText,
                onValueChange = onInputTextChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = "Command Ultron...",
                        color = UltronMuted
                    )
                },
                maxLines = 3,
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSendClick() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = UltronWhite,
                    unfocusedTextColor = UltronWhite,
                    cursorColor = UltronRed,
                    focusedBorderColor = UltronRed,
                    unfocusedBorderColor = UltronBorder,
                    focusedContainerColor = UltronBlack,
                    unfocusedContainerColor = UltronBlack
                )
            )

            Spacer(modifier = Modifier.width(8.dp))

            val canSend = uiState.inputText.isNotBlank() &&
                uiState.assistantState != AssistantState.PROCESSING

            IconButton(
                onClick = onSendClick,
                enabled = canSend,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (canSend) UltronDarkRed else UltronUserBubble,
                    contentColor = if (canSend) UltronWhite else UltronMuted,
                    disabledContainerColor = UltronUserBubble,
                    disabledContentColor = UltronMuted
                ),
                modifier = Modifier.size(46.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send command"
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            val isListening = uiState.assistantState == AssistantState.LISTENING
            IconButton(
                onClick = handleMicTap,
                enabled = uiState.assistantState != AssistantState.PROCESSING,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (isListening) UltronWhite else UltronRed,
                    contentColor = if (isListening) UltronRed else UltronWhite,
                    disabledContainerColor = UltronDarkRed,
                    disabledContentColor = UltronMuted
                ),
                modifier = Modifier.size(50.dp)
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Start voice input"
                )
            }
        }
    }
}

@Composable
private fun TranscriptBubble(message: ChatMessage) {
    val isUser = message.role == MessageRole.USER
    val isError = message.role == MessageRole.SYSTEM_ERROR

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = when {
                isUser -> UltronUserBubble
                isError -> Color(0xFF220508)
                else -> UltronSurfaceElevated
            },
            border = when {
                isUser -> BorderStroke(1.dp, Color(0xFF2A2A2E))
                isError -> BorderStroke(1.dp, UltronRed)
                else -> BorderStroke(1.dp, UltronBorder)
            }
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (!isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isError) "SYSTEM ALERT" else "ULTRON",
                            color = UltronRed,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        if (!message.modelUsed.isNullOrBlank()) {
                            Text(
                                text = message.modelUsed,
                                color = UltronMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                Text(
                    text = message.text,
                    color = if (isError) UltronHotCore else UltronWhite,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
