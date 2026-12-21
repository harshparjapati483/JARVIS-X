package com.jarvisx

import android.Manifest
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisx.agent.ActionConfirmationManager
import com.jarvisx.agent.ActionPlanner
import com.jarvisx.agent.AgentEngine
import com.jarvisx.agent.ConversationManager
import com.jarvisx.agent.PermissionManager
import com.jarvisx.ai.AIClient
import com.jarvisx.memory.MemoryDatabase
import com.jarvisx.memory.MemoryManager
import com.jarvisx.security.ApiKeyStore
import com.jarvisx.tools.PlannedAction
import com.jarvisx.tools.ToolRegistry
import com.jarvisx.voice.SpeechInputController
import kotlinx.coroutines.launch
import java.util.Locale

private val Ink = Color(0xFF05090F)
private val Panel = Color(0xFF101A25)
private val Cyan = Color(0xFF37D7FF)
private val Blue = Color(0xFF3977FF)
private val Muted = Color(0xFF91A2B5)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(5, 9, 15)
        window.navigationBarColor = android.graphics.Color.rgb(5, 9, 15)
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale.getDefault()
        }
        setContent { JarvisApp(::speak) }
    }

    private fun speak(text: String, onComplete: () -> Unit) {
        if (!ttsReady || tts == null) {
            onComplete()
            return
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = runOnUiThread { onComplete() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = runOnUiThread { onComplete() }
        })
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_response")
        if (result == TextToSpeech.ERROR) onComplete()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}

private enum class AssistantState(val label: String) {
    STANDBY("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    SPEAKING("SPEAKING")
}

@Composable
private fun JarvisApp(speak: (String, () -> Unit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speechController = remember(context) { SpeechInputController(context) }
    val keyStore = remember { ApiKeyStore(context) }
    val toolRegistry = remember { ToolRegistry(context) }
    val conversation = remember { ConversationManager() }
    val engine = remember { AgentEngine(AIClient(), toolRegistry, conversation) }
    val planner = remember { ActionPlanner(engine) }
    val confirmationManager = remember { ActionConfirmationManager() }
    val permissionManager = remember { PermissionManager(context) }
    val memoryManager = remember { MemoryManager(MemoryDatabase.create(context).memoryDao()) }
    val savedKey = remember { runCatching { keyStore.read() } }

    var status by remember { mutableStateOf(AssistantState.STANDBY) }
    var statusDetail by remember {
        mutableStateOf(
            if (savedKey.isFailure) "Secure key storage could not be read. You can enter a new key in Settings."
            else "Tap the microphone to speak"
        )
    }
    var isError by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf(savedKey.getOrNull().orEmpty()) }
    var settingsOpen by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf("") }
    var pendingAction by remember { mutableStateOf<PlannedAction?>(null) }
    var confirmationText by remember { mutableStateOf("") }
    var memoryOpen by remember { mutableStateOf(false) }
    var listeningRequested by remember { mutableStateOf(false) }
    DisposableEffect(speechController) {
        onDispose { speechController.destroy() }
    }

    fun resetStandby() {
        status = AssistantState.STANDBY
    }

    suspend fun handleTranscript(transcript: String) {
        if (transcript.isBlank()) {
            statusDetail = "I didn't catch that. Tap to try again."
            isError = true
            resetStandby()
            return
        }
        status = AssistantState.THINKING
        statusDetail = transcript
        isError = false
        if (apiKey.isBlank()) {
            settingsOpen = true
            statusDetail = "Add your OpenAI API key in Settings to use the assistant."
            isError = true
            resetStandby()
            return
        }
        try {
            val result = planner.plan(apiKey, transcript, memoryManager.commands())
            if (result.action != null) {
                if (confirmationManager.requiresConfirmation(result.action)) {
                    pendingAction = result.action
                    confirmationText = result.speech
                    statusDetail = result.speech
                    status = AssistantState.SPEAKING
                    speak(result.speech) {
                        if (pendingAction != null) status = AssistantState.THINKING
                    }
                } else {
                    val toolResult = toolRegistry.execute(result.action)
                    val spoken = runCatching { planner.report(apiKey, result.action, toolResult) }
                        .getOrElse { "$toolResult The assistant service did not return a follow-up." }
                    status = AssistantState.SPEAKING
                    statusDetail = spoken
                    speak(spoken) { resetStandby() }
                }
            } else {
                status = AssistantState.SPEAKING
                statusDetail = result.speech
                speak(result.speech) { resetStandby() }
            }
        } catch (error: Exception) {
            statusDetail = when {
                error.message?.contains("401") == true -> "The API key was rejected. Check it in Settings."
                error.message?.contains("429") == true -> "The service is busy or rate-limited. Try again shortly."
                else -> error.message?.takeIf(String::isNotBlank) ?: "I couldn't reach the assistant. Check your connection and try again."
            }
            isError = true
            resetStandby()
        }
    }

    fun startListening() {
        isError = false
        status = AssistantState.LISTENING
        statusDetail = "Listening now… Tap the microphone again to stop."
        listeningRequested = true
        if (!speechController.start(
                onResult = { phrase ->
                    listeningRequested = false
                    scope.launch { handleTranscript(phrase) }
                },
                onFailure = { message ->
                    listeningRequested = false
                    statusDetail = message
                    isError = true
                    resetStandby()
                }
            )
        ) {
            listeningRequested = false
            statusDetail = "Speech recognition is not available on this device."
            isError = true
            resetStandby()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startListening()
        } else {
            statusDetail = "Microphone permission is required for tap-to-speak."
            isError = true
            resetStandby()
        }
    }

    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(
        background = Ink,
        surface = Panel,
        primary = Cyan,
        onPrimary = Ink,
        onBackground = Color.White,
        onSurface = Color.White
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Ink) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("JARVIS", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                        Text("X  /  PERSONAL ASSISTANT", color = Muted, fontSize = 9.sp, letterSpacing = 1.8.sp)
                    }
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Cyan)
                    }
                }

                Spacer(Modifier.weight(0.7f))
                Text(status.label, color = Cyan, fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                VoiceOrb(status)
                Spacer(Modifier.height(26.dp))
                Text(
                    text = statusDetail,
                    color = if (isError) Color(0xFFFF8E8E) else Color(0xFFDCE7F2),
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
                Spacer(Modifier.weight(0.65f))
                Box(
                    modifier = Modifier.size(82.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Cyan, Blue)))
                        .clickable(enabled = status != AssistantState.THINKING && status != AssistantState.SPEAKING) {
                            isError = false
                            if (listeningRequested) {
                                speechController.cancel()
                                listeningRequested = false
                                statusDetail = "Listening stopped."
                                resetStandby()
                                return@clickable
                            }
                            if (permissionManager.hasMicrophonePermission()) {
                                startListening()
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (status == AssistantState.LISTENING) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (status == AssistantState.LISTENING) "Listening" else "Start speaking",
                        tint = Ink,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(if (listeningRequested) "TAP TO STOP" else "TAP TO SPEAK", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                Spacer(Modifier.height(28.dp))
                Text(
                    "Voice is processed by your Android speech provider. JARVIS X does not listen in the background.",
                    color = Muted.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 20.dp)
                )
            }
        }

        if (settingsOpen) {
            AlertDialog(
                onDismissRequest = { settingsOpen = false },
                containerColor = Panel,
                title = { Text("Assistant settings", color = Color.White) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("OpenAI API key (encrypted on this device)", color = Muted, fontSize = 13.sp)
                        SecureInput(keyInput, "sk-…") { keyInput = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    runCatching { keyStore.save(keyInput.trim()) }
                                        .onSuccess {
                                            apiKey = keyInput.trim()
                                            keyInput = ""
                                            statusDetail = "API key saved securely on this device."
                                            isError = false
                                            settingsOpen = false
                                        }
                                        .onFailure {
                                            statusDetail = it.message ?: "Could not save API key."
                                            isError = true
                                        }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Ink),
                                enabled = keyInput.isNotBlank()
                            ) { Text("Save key") }
                            TextButton(onClick = {
                                keyStore.clear()
                                apiKey = ""
                                keyInput = ""
                                statusDetail = "API key removed from this device."
                            }) { Text("Remove key", color = Color(0xFFFF8E8E)) }
                        }
                        TextButton(onClick = {
                            settingsOpen = false
                            memoryOpen = true
                        }) { Text("Manage local memory", color = Cyan) }
                        Text(
                            "A key stored in an Android app can still be extracted from its APK or runtime. Use a secure backend proxy for production deployments.",
                            color = Muted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { settingsOpen = false }) { Text("Close", color = Cyan) } }
            )
        }

        if (memoryOpen) {
            MemoryDialog(
                manager = memoryManager,
                onDismiss = { memoryOpen = false }
            )
        }

        val action = pendingAction
        if (action != null) {
            AlertDialog(
                onDismissRequest = { pendingAction = null; resetStandby() },
                containerColor = Panel,
                title = { Text("Confirm action", color = Color.White) },
                text = { Text(confirmationText, color = Muted) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingAction = null
                        scope.launch {
                            try {
                                status = AssistantState.THINKING
                                val toolResult = toolRegistry.execute(action)
                                val answer = runCatching { planner.report(apiKey, action, toolResult) }
                                    .getOrElse {
                                        "$toolResult The assistant service did not return a follow-up."
                                    }
                                statusDetail = answer
                                status = AssistantState.SPEAKING
                                speak(answer) { resetStandby() }
                            } catch (error: Exception) {
                                statusDetail = error.message ?: "The action could not be completed."
                                isError = true
                                resetStandby()
                            }
                        }
                    }) { Text("Continue", color = Cyan) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        pendingAction = null
                        statusDetail = "Action cancelled."
                        resetStandby()
                    }) { Text("Cancel", color = Muted) }
                }
            )
        }
    }
}

@Composable
private fun VoiceOrb(state: AssistantState) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = if (state == AssistantState.LISTENING || state == AssistantState.SPEAKING) 1.06f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-pulse"
    )
    Canvas(Modifier.size(248.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val base = size.minDimension * 0.29f * pulse
        drawCircle(Cyan.copy(alpha = 0.045f), radius = base * 1.75f, center = center)
        drawCircle(Blue.copy(alpha = 0.08f), radius = base * 1.38f, center = center)
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFF1F5A87), Color(0xFF0D2038), Ink), center, base * 1.08f),
            radius = base * 1.08f,
            center = center
        )
        drawCircle(Cyan.copy(alpha = 0.38f), radius = base * 1.18f, center = center, style = Stroke(width = 1.4.dp.toPx()))
        drawCircle(Cyan.copy(alpha = 0.12f), radius = base * 1.38f, center = center, style = Stroke(width = 1.dp.toPx()))
        for (index in 0 until 48) {
            val angle = (index * 7.5) * (Math.PI / 180)
            val active = state == AssistantState.LISTENING || state == AssistantState.SPEAKING
            val modulation = if (active) ((index * 17 % 13) / 100f) else 0f
            val inner = base * (1.38f + modulation)
            val outer = inner + if (index % 4 == 0) 8.dp.toPx() else 3.dp.toPx()
            val start = Offset(center.x + kotlin.math.cos(angle).toFloat() * inner, center.y + kotlin.math.sin(angle).toFloat() * inner)
            val end = Offset(center.x + kotlin.math.cos(angle).toFloat() * outer, center.y + kotlin.math.sin(angle).toFloat() * outer)
            drawLine(Cyan.copy(alpha = if (index % 4 == 0) 0.75f else 0.23f), start, end, strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(Color.White.copy(alpha = 0.42f), radius = 3.dp.toPx(), center = Offset(center.x - base * 0.3f, center.y - base * 0.38f))
    }
}

@Composable
private fun SecureInput(value: String, hint: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink).padding(14.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(hint, color = Muted)
                inner()
            }
        }
    )
}

@Composable
private fun MemoryDialog(manager: MemoryManager, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var preferences by remember { mutableStateOf(emptyList<com.jarvisx.memory.UserPreference>()) }
    var commands by remember { mutableStateOf(emptyList<com.jarvisx.memory.CustomCommand>()) }
    var summaries by remember { mutableStateOf(emptyList<com.jarvisx.memory.ConversationSummary>()) }
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var phrase by remember { mutableStateOf("") }
    var instruction by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        preferences = manager.preferences()
        commands = manager.commands()
        summaries = manager.summaries()
    }
    LaunchedEffect(manager) { runCatching { reload() }.onFailure { error = it.message } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("Local memory", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preferences", color = Cyan, fontWeight = FontWeight.SemiBold)
                preferences.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.name}: ${item.value}", color = Muted, modifier = Modifier.weight(1f), fontSize = 12.sp)
                        Text("Delete", color = Color(0xFFFF8E8E), modifier = Modifier.clickable {
                            scope.launch { manager.deletePreference(item.name); reload() }
                        }, fontSize = 11.sp)
                    }
                }
                Row {
                    BasicTextField(name, { name = it }, modifier = Modifier.weight(1f).background(Ink).padding(8.dp), textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White), decorationBox = { inner -> Box { if (name.isEmpty()) Text("Name", color = Muted); inner() } })
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(value, { value = it }, modifier = Modifier.weight(1f).background(Ink).padding(8.dp), textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White), decorationBox = { inner -> Box { if (value.isEmpty()) Text("Value", color = Muted); inner() } })
                }
                Button(onClick = {
                    scope.launch {
                        runCatching { manager.savePreference(name, value); name = ""; value = ""; reload() }
                            .onFailure { error = it.message }
                    }
                }, enabled = name.isNotBlank() && value.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Ink)) { Text("Save preference") }
                Text("Custom commands", color = Cyan, fontWeight = FontWeight.SemiBold)
                commands.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.phrase} → ${item.instruction}", color = Muted, modifier = Modifier.weight(1f), fontSize = 12.sp)
                        Text("Delete", color = Color(0xFFFF8E8E), modifier = Modifier.clickable {
                            scope.launch { manager.deleteCommand(item.phrase); reload() }
                        }, fontSize = 11.sp)
                    }
                }
                Row {
                    BasicTextField(phrase, { phrase = it }, modifier = Modifier.weight(1f).background(Ink).padding(8.dp), textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White), decorationBox = { inner -> Box { if (phrase.isEmpty()) Text("Phrase", color = Muted); inner() } })
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(instruction, { instruction = it }, modifier = Modifier.weight(1f).background(Ink).padding(8.dp), textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White), decorationBox = { inner -> Box { if (instruction.isEmpty()) Text("Instruction", color = Muted); inner() } })
                }
                Button(onClick = {
                    scope.launch {
                        runCatching { manager.saveCommand(phrase, instruction); phrase = ""; instruction = ""; reload() }
                            .onFailure { error = it.message }
                    }
                }, enabled = phrase.isNotBlank() && instruction.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Ink)) { Text("Save command") }
                Text("Conversation summaries (${summaries.size})", color = Cyan, fontWeight = FontWeight.SemiBold)
                if (summaries.isEmpty()) Text("No summaries stored.", color = Muted, fontSize = 12.sp)
                summaries.forEach { summary ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(summary.summary, color = Muted, modifier = Modifier.weight(1f), fontSize = 12.sp)
                        Text("Delete", color = Color(0xFFFF8E8E), modifier = Modifier.clickable {
                            scope.launch { manager.deleteSummary(summary.id); reload() }
                        }, fontSize = 11.sp)
                    }
                }
                if (error != null) Text(error.orEmpty(), color = Color(0xFFFF8E8E), fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Cyan) } }
    )
}

