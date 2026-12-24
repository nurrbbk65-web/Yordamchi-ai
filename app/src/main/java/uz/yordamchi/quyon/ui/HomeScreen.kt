package uz.yordamchi.quyon.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import uz.yordamchi.quyon.MainViewModel
import uz.yordamchi.quyon.Phase
import uz.yordamchi.quyon.UiState
import uz.yordamchi.quyon.gl.BunnyGLView

private val SUGGESTIONS = listOf(
    "Salom",
    "Hazil ayt",
    "Soat necha?",
    "Fakt ayt",
    "Meni motivatsiya qil",
    "12 × 8 nechchi?"
)

@Composable
fun HomeScreen(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by vm.uiState.collectAsStateWithLifecycle()

    val glView = remember { BunnyGLView(context, vm.bunnyController) }

    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glView.onResume()
                    vm.onAppForegrounded()
                }
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                Lifecycle.Event.ON_STOP -> vm.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var input by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.startListening() else vm.onMicrophonePermissionDenied()
    }

    val sendMessage: () -> Unit = {
        val text = input.trim()
        if (text.isNotEmpty() && state.phase != Phase.LISTENING && state.phase != Phase.THINKING) {
            input = ""
            focusManager.clearFocus()
            vm.submit(text)
        }
    }

    val onMicClick: () -> Unit = {
        when (state.phase) {
            Phase.LISTENING -> vm.cancelListening()
            Phase.THINKING -> Unit
            Phase.SPEAKING -> vm.stopSpeaking()
            Phase.IDLE -> {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    focusManager.clearFocus()
                    vm.startListening()
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { glView },
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            TopBar(
                state = state,
                onHistory = { showHistory = true },
                onSettings = { showSettings = true }
            )

            Spacer(Modifier.weight(1f))

            ReplyBubble(state = state, onReplay = { vm.replayLast() })

            AnimatedVisibility(
                visible = state.phase == Phase.IDLE || state.phase == Phase.SPEAKING
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    items(SUGGESTIONS) { suggestion ->
                        SuggestionChip(
                            text = suggestion,
                            enabled = state.phase != Phase.LISTENING && state.phase != Phase.THINKING,
                            onClick = {
                                focusManager.clearFocus()
                                vm.submit(suggestion)
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            InputRow(
                input = input,
                onInputChange = { input = it.replace("\n", " ").take(400) },
                state = state,
                onSend = sendMessage,
                onMicClick = onMicClick
            )
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showHistory) {
        HistoryDialog(
            messages = state.messages,
            onDismiss = { showHistory = false },
            onClear = {
                vm.clearHistory()
                showHistory = false
            }
        )
    }

    if (showSettings) {
        SettingsDialog(
            tts = state.tts,
            speakReplies = state.speakReplies,
            onDismiss = { showSettings = false },
            onToggleSpeakReplies = { vm.toggleSpeakReplies(it) },
            onTestVoice = { vm.previewVoice() },
            onClearHistory = {
                vm.clearHistory()
                showSettings = false
            }
        )
    }
}

// -------------------------------------------------------------------------
// Top bar
// -------------------------------------------------------------------------

@Composable
private fun TopBar(
    state: UiState,
    onHistory: () -> Unit,
    onSettings: () -> Unit
) {
    val statusText = when (state.phase) {
        Phase.IDLE -> if (state.tts.ready) "Oflayn rejim • Tayyor" else "Oflayn rejim"
        Phase.LISTENING -> "Tinglayapman..."
        Phase.THINKING -> "O‘ylayapman..."
        Phase.SPEAKING -> "Gapiryapman..."
    }
    val statusColor = when (state.phase) {
        Phase.IDLE -> QuyonColors.Teal
        Phase.LISTENING -> QuyonColors.Coral
        Phase.THINKING -> QuyonColors.Amber
        Phase.SPEAKING -> QuyonColors.Teal
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.84f))
                .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "🐰", fontSize = 24.sp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Yordamchi quyon",
                    color = QuyonColors.Ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = statusText,
                        color = QuyonColors.MutedInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))
        RoundIconButton(
            icon = Icons.Rounded.History,
            contentDescription = "Suhbat tarixi",
            onClick = onHistory
        )
        Spacer(Modifier.width(8.dp))
        RoundIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Sozlamalar",
            onClick = onSettings
        )
    }
}

@Composable
private fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.88f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = QuyonColors.Ink,
            modifier = Modifier.size(22.dp)
        )
    }
}

// -------------------------------------------------------------------------
// Reply bubble
// -------------------------------------------------------------------------

@Composable
private fun ReplyBubble(
    state: UiState,
    onReplay: () -> Unit
) {
    val lastAssistant = state.messages.lastOrNull { !it.fromUser }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = Color.White.copy(alpha = 0.90f),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 11.dp)
        ) {
            if (state.lastUserText.isNotBlank()) {
                Text(
                    text = "SIZ",
                    color = QuyonColors.CoralDark,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = state.lastUserText,
                    color = QuyonColors.MutedInk,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(9.dp))
            }

            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(QuyonColors.Lavender),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🐰", fontSize = 18.sp)
                }
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    when (state.phase) {
                        Phase.LISTENING -> {
                            val partial = state.partialText
                            Text(
                                text = if (partial.isBlank()) {
                                    "Tinglayapman... Gapiring, sizni eshityapman."
                                } else {
                                    partial
                                },
                                color = if (partial.isBlank()) QuyonColors.MutedInk else QuyonColors.Ink,
                                fontSize = 16.sp,
                                lineHeight = 23.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Phase.THINKING -> ThinkingDots()
                        else -> {
                            if (lastAssistant != null) {
                                val scrollState = rememberScrollState()
                                TypewriterText(
                                    text = lastAssistant.text,
                                    messageId = lastAssistant.id,
                                    modifier = Modifier
                                        .heightIn(max = 140.dp)
                                        .verticalScroll(scrollState)
                                )
                            }
                        }
                    }
                }
            }

            if (state.phase == Phase.IDLE && lastAssistant != null && state.tts.ready) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onReplay)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = QuyonColors.TealDark,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Qayta eshitish",
                            color = QuyonColors.TealDark,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TypewriterText(
    text: String,
    messageId: Long,
    modifier: Modifier = Modifier
) {
    var visibleChars by remember(messageId) { mutableIntStateOf(0) }

    LaunchedEffect(messageId) {
        visibleChars = 0
        val total = text.length
        while (visibleChars < total) {
            delay(16L)
            visibleChars = (visibleChars + 3).coerceAtMost(total)
        }
    }

    val shown = buildAnnotatedString {
        append(text)
        if (visibleChars < text.length) {
            withStyle(SpanStyle(color = Color.Transparent)) {
                append(text.substring(visibleChars))
            }
        }
    }

    Text(
        text = shown,
        modifier = modifier,
        color = QuyonColors.Ink,
        fontSize = 16.sp,
        lineHeight = 23.sp
    )
}

@Composable
private fun ThinkingDots() {
    val transition = rememberInfiniteTransition(label = "thinking")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "thinkingPhase"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(24.dp)
    ) {
        Text(
            text = "O‘ylayapman",
            color = QuyonColors.MutedInk,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.width(6.dp))
        repeat(3) { index ->
            val phase = (progress + index * 0.22f) % 1f
            val dotAlpha = 0.25f + 0.75f * (1f - kotlin.math.abs(phase * 2f - 1f)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .size(7.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .clip(CircleShape)
                    .background(QuyonColors.TealDark)
            )
        }
    }
}

// -------------------------------------------------------------------------
// Suggestions, input and mic button
// -------------------------------------------------------------------------

@Composable
private fun SuggestionChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.84f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            color = QuyonColors.Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun InputRow(
    input: String,
    onInputChange: (String) -> Unit,
    state: UiState,
    onSend: () -> Unit,
    onMicClick: () -> Unit
) {
    val canSend = input.isNotBlank() &&
        state.phase != Phase.LISTENING &&
        state.phase != Phase.THINKING

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(50),
            color = Color.White.copy(alpha = 0.93f),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 14.dp),
                    textStyle = TextStyle(
                        color = QuyonColors.Ink,
                        fontSize = 16.sp
                    ),
                    cursorBrush = SolidColor(QuyonColors.Teal),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (input.isEmpty()) {
                                Text(
                                    text = "Savolingizni yozing...",
                                    color = QuyonColors.MutedInk.copy(alpha = 0.85f),
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                if (input.isNotBlank()) {
                    IconButton(onClick = onSend, enabled = canSend) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Yuborish",
                            tint = if (canSend) {
                                QuyonColors.Teal
                            } else {
                                QuyonColors.MutedInk.copy(alpha = 0.4f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        MicButton(phase = state.phase, onClick = onMicClick)
    }
}

@Composable
private fun MicButton(
    phase: Phase,
    onClick: () -> Unit
) {
    val listening = phase == Phase.LISTENING
    val enabled = phase != Phase.THINKING

    val transition = rememberInfiniteTransition(label = "micPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )

    Box(
        modifier = Modifier.size(58.dp),
        contentAlignment = Alignment.Center
    ) {
        if (listening) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .graphicsLayer {
                        val scale = 1f + pulse * 0.42f
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - pulse) * 0.55f
                    }
                    .clip(CircleShape)
                    .background(QuyonColors.Coral)
            )
        }

        Box(
            modifier = Modifier
                .size(58.dp)
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    if (listening) {
                        Brush.linearGradient(listOf(QuyonColors.Coral, QuyonColors.CoralDark))
                    } else {
                        Brush.linearGradient(listOf(QuyonColors.Teal, QuyonColors.TealDark))
                    }
                )
                .alpha(if (enabled) 1f else 0.45f)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = if (listening) {
                    "Tinglashni to‘xtatish"
                } else {
                    "Ovoz bilan gapirish"
                },
                tint = Color.White,
                modifier = Modifier.size(27.dp)
            )
        }
    }
}
