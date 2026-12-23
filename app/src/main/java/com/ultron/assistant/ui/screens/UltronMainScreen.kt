package com.ultron.assistant.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.ultron.assistant.model.AiProvider
import com.ultron.assistant.model.AssistantState
import com.ultron.assistant.model.ChatMessage
import com.ultron.assistant.model.MessageRole
import com.ultron.assistant.ui.UltronUiEvent
import com.ultron.assistant.ui.UltronUiState
import com.ultron.assistant.ui.components.UltronBridge
import com.ultron.assistant.ui.components.UltronSphere
import com.ultron.assistant.ui.components.buildUltronWebStateScript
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
import kotlinx.coroutines.flow.SharedFlow

private const val HOME_ASSET_URL = "file:///android_asset/ultron_home.html"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun UltronMainScreen(
    uiState: UltronUiState,
    uiEvents: SharedFlow<UltronUiEvent>,
    onInputTextChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onGlobeOrTalkTap: () -> Unit,
    onStepClick: (Int) -> Unit,
    onFeatureClick: (String) -> Unit,
    onFocusTextInput: () -> Unit,
    onPermissionDenied: () -> Unit,
    onToggleAutoVoice: () -> Unit,
    onToggleMuteOrStop: () -> Unit,
    onClearChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    var isTranscriptExpanded by remember { mutableStateOf(false) }
    var lastSeenMessageCount by remember { mutableIntStateOf(0) }
    var isPageLoaded by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val statusText = when (uiState.assistantState) {
        AssistantState.IDLE -> "online. Bolo Boss."
        AssistantState.LISTENING -> "listening... speak now"
        AssistantState.PROCESSING -> "processing..."
        AssistantState.SPEAKING -> "speaking..."
    }

    val latestUiState by rememberUpdatedState(uiState)
    val latestStatusText by rememberUpdatedState(statusText)
    val latestStartListening by rememberUpdatedState(onStartListening)
    val latestStopListening by rememberUpdatedState(onStopListening)
    val latestGlobeOrTalkTap by rememberUpdatedState(onGlobeOrTalkTap)
    val latestOpenSettings by rememberUpdatedState(onOpenSettings)
    val latestToggleAutoVoice by rememberUpdatedState(onToggleAutoVoice)
    val latestToggleMuteOrStop by rememberUpdatedState(onToggleMuteOrStop)
    val latestFocusTextInput by rememberUpdatedState(onFocusTextInput)
    val latestStepClick by rememberUpdatedState(onStepClick)
    val latestFeatureClick by rememberUpdatedState(onFeatureClick)

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            latestStartListening()
        } else {
            onPermissionDenied()
        }
    }

    val requestPermissionOrStartListening = {
        val permissionState = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        )
        if (permissionState == PackageManager.PERMISSION_GRANTED) {
            latestStartListening()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleMicTap = {
        if (uiState.assistantState == AssistantState.LISTENING) {
            latestStopListening()
        } else {
            requestPermissionOrStartListening()
        }
    }

    LaunchedEffect(uiEvents) {
        uiEvents.collect { event ->
            when (event) {
                UltronUiEvent.RequestVoicePermissionAndListen -> {
                    requestPermissionOrStartListening()
                }
                UltronUiEvent.FocusTextInput -> {
                    inputFocusRequester.requestFocus()
                    keyboardController?.show()
                }
            }
        }
    }

    LaunchedEffect(uiState.messages.size) {
        val count = uiState.messages.size
        if (count > lastSeenMessageCount && count > 0) {
            isTranscriptExpanded = true
            listState.animateScrollToItem(count - 1)
        } else if (count == 0) {
            isTranscriptExpanded = false
        }
        lastSeenMessageCount = count
    }

    LaunchedEffect(
        isPageLoaded,
        uiState.assistantState,
        uiState.voiceRms,
        uiState.partialSpeechText,
        uiState.statusHint,
        uiState.isAutoVoiceEnabled,
        uiState.isMuted,
        uiState.hasApiKey,
        uiState.activeModel,
        uiState.activeProvider
    ) {
        if (isPageLoaded) {
            webViewRef?.evaluateJavascript(
                buildUltronWebStateScript(uiState, statusText),
                null
            )
        }
    }

    val bridge = remember {
        UltronBridge(
            onGlobeTap = { latestGlobeOrTalkTap() },
            onStartTalkTap = { latestGlobeOrTalkTap() },
            onOpenSettings = { latestOpenSettings() },
            onToggleAutoVoice = { latestToggleAutoVoice() },
            onToggleMuteOrStop = { latestToggleMuteOrStop() },
            onFocusTextInput = { latestFocusTextInput() },
            onStepTap = { step -> latestStepClick(step) },
            onFeatureTap = { feature -> latestFeatureClick(feature) }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                removeJavascriptInterface("UltronBridge")
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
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
        // Home Page HTML rendered via secure WebView
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        isVerticalScrollBarEnabled = true
                        overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            @Suppress("DEPRECATION")
                            allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            allowUniversalAccessFromFileURLs = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            useWideViewPort = true
                            loadWithOverviewMode = true
                        }

                        addJavascriptInterface(bridge, "UltronBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val uri = request?.url?.toString().orEmpty()
                                return !uri.startsWith(HOME_ASSET_URL)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isPageLoaded = true
                                view?.evaluateJavascript(
                                    buildUltronWebStateScript(latestUiState, latestStatusText),
                                    null
                                )
                            }
                        }

                        loadUrl(HOME_ASSET_URL)
                        webViewRef = this
                    }
                }
            )
        }

        // Sleek Dark-Red Transcript Drawer & Persistent Command Dock
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = UltronSurface,
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = UltronBorder, thickness = 1.dp)

                // Status + Transcript Toggle + Quick Controls Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = hasConversation) {
                            isTranscriptExpanded = !isTranscriptExpanded
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UltronSphere(
                            state = uiState.assistantState,
                            voiceRms = uiState.voiceRms,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = statusText,
                                color = if (uiState.assistantState == AssistantState.IDLE) {
                                    UltronHotCore
                                } else {
                                    UltronRed
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "SYS // ${uiState.activeProvider.name} • ${uiState.activeModel.uppercase()}" +
                                    if (uiState.isAutoVoiceEnabled) " • AUTO ON" else " • AUTO OFF",
                                color = UltronMuted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hasConversation) {
                            Surface(
                                color = UltronSurfaceElevated,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, UltronBorder),
                                modifier = Modifier
                                    .clickable { isTranscriptExpanded = !isTranscriptExpanded }
                                    .padding(end = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${uiState.messages.size}",
                                        color = UltronSilver,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = if (isTranscriptExpanded) {
                                            Icons.Rounded.KeyboardArrowDown
                                        } else {
                                            Icons.Rounded.KeyboardArrowUp
                                        },
                                        contentDescription = if (isTranscriptExpanded) {
                                            "Collapse transcript"
                                        } else {
                                            "Expand transcript"
                                        },
                                        tint = UltronSilver,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = onClearChat,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Clear conversation",
                                    tint = UltronSilver,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        val isSpeaking = uiState.assistantState == AssistantState.SPEAKING
                        IconButton(
                            onClick = onToggleMuteOrStop,
                            modifier = Modifier.size(36.dp)
                        ) {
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
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = UltronWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Expandable Live Conversation Transcript
                AnimatedVisibility(visible = hasConversation && isTranscriptExpanded) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = UltronBorder.copy(alpha = 0.6f), thickness = 1.dp)
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 90.dp, max = 220.dp)
                                .background(UltronBlack.copy(alpha = 0.65f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(uiState.messages, key = { it.id }) { message ->
                                TranscriptBubble(message = message)
                            }
                        }
                    }
                }

                // Missing API key prompt banner
                if (!uiState.hasApiKey) {
                    val missingKeyBannerText = when (uiState.activeProvider) {
                        AiProvider.OPENROUTER ->
                            "OpenRouter API key not configured. Tap to open Settings, Boss."
                        AiProvider.GEMINI ->
                            "Gemini API key not configured. Tap to open Settings, Boss."
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clickable { onOpenSettings() },
                        color = UltronDarkRed.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, UltronRed.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = missingKeyBannerText,
                            color = UltronHotCore,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                // Live partial speech or status/error hint strip
                if (uiState.partialSpeechText.isNotBlank() || !uiState.statusHint.isNullOrBlank()) {
                    val stripText = if (uiState.partialSpeechText.isNotBlank()) {
                        "\"${uiState.partialSpeechText}\""
                    } else {
                        uiState.statusHint.orEmpty()
                    }
                    Text(
                        text = stripText,
                        color = if (uiState.partialSpeechText.isNotBlank()) UltronSilver else UltronHotCore,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UltronSurfaceElevated)
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }

                // Text Input Fallback + Send + Mic Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = uiState.inputText,
                        onValueChange = onInputTextChange,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(inputFocusRequester),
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
