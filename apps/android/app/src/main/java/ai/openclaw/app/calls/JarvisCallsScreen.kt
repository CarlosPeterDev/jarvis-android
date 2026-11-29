package ai.openclaw.app.calls

import ai.openclaw.app.i18n.nativeString
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** One surface shared by the OpenClaw shell and private incoming-call host. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisCallsScreen(
  onBack: () -> Unit,
  onOpenSidebar: (() -> Unit)? = null,
  onOpenChat: (() -> Unit)? = null,
  onOpenTasks: (() -> Unit)? = null,
  onOpenGateway: (() -> Unit)? = null,
  answerCallId: String? = null,
  onAnswerConsumed: () -> Unit = {},
) {
  val context = LocalContext.current
  val prefs = remember(context) { CallSettings(context) }
  val call by JarvisCallService.snapshot.collectAsState()
  var showSettings by rememberSaveable { mutableStateOf(false) }
  var message by remember { mutableStateOf<String?>(null) }
  var pendingAction by remember { mutableStateOf<String?>(null) }
  var showRoutes by remember { mutableStateOf(false) }
  var elapsed by remember { mutableLongStateOf(0) }

  fun command(action: String) {
    try {
      context.startForegroundService(
        Intent(context, JarvisCallService::class.java).setAction(action).putExtra("callId", call.callId),
      )
    } catch (_: Exception) {
      message = "Android could not start calling. Review microphone and notification permissions in app settings."
    }
  }

  val microphone =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val action = pendingAction
      pendingAction = null
      if (granted && action != null) command(action) else message = "Microphone access is required for calls."
    }
  fun withMicrophone(action: String) {
    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      command(action)
    } else {
      pendingAction = action
      microphone.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  LaunchedEffect(answerCallId) {
    if (answerCallId != null && answerCallId == call.callId && call.ringing) withMicrophone(JarvisCallService.ANSWER)
    onAnswerConsumed()
  }
  LaunchedEffect(call.active, call.started) {
    while (call.active) {
      elapsed = (SystemClock.elapsedRealtime() - call.started).coerceAtLeast(0) / 1000
      delay(1000)
    }
  }
  BackHandler(enabled = showSettings) { showSettings = false }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(nativeString(if (showSettings) "Call settings" else "Calls")) },
        navigationIcon = {
          IconButton(onClick = { if (showSettings) showSettings = false else (onOpenSidebar ?: onBack)() }) {
            Icon(if (!showSettings && onOpenSidebar != null) Icons.Default.Menu else Icons.AutoMirrored.Filled.ArrowBack, nativeString("Back"))
          }
        },
        actions = {
          if (!showSettings) IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, nativeString("Call settings")) }
        },
      )
    },
  ) { padding ->
    if (showSettings) {
      CallSettingsPanel(prefs, Modifier.padding(padding), onMessage = { message = it }, onDisconnect = { command(JarvisCallService.STOP) })
    } else {
      Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        Spacer(Modifier.height(12.dp))
        Box(
          Modifier.size(132.dp).background(
            Brush.radialGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface)),
            CircleShape,
          ),
          contentAlignment = Alignment.Center,
        ) {
          Text("J", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Light)
        }
        Text("Jarvis", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        Text(nativeString(if (call.ringing) "Incoming voice call" else if (call.active) "Private voice call" else "Your assistant, one call away"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(nativeString(call.status), style = MaterialTheme.typography.titleMedium)
            Text(nativeString(if (call.connected) "Private connection to your tablet" else "Connect your tablet to make and receive calls"), style = MaterialTheme.typography.bodyMedium)
            if (call.active) Text(DateUtils.formatElapsedTime(elapsed), style = MaterialTheme.typography.headlineMedium)
            if (call.metrics.isNotEmpty()) Text(call.metrics, style = MaterialTheme.typography.bodySmall)
          }
        }
        when {
          call.ringing -> {
            CallButton("Answer", Icons.Default.Call) { withMicrophone(JarvisCallService.ANSWER) }
            CallButton("Decline", Icons.Default.CallEnd, destructive = true) { command(JarvisCallService.DECLINE) }
          }

          call.active -> {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              FilledTonalButton(onClick = { command(JarvisCallService.MUTE) }) {
                Icon(if (call.muted) Icons.Default.MicOff else Icons.Default.Mic, null)
                Text(nativeString(if (call.muted) "Unmute" else "Mute"), Modifier.padding(start = 8.dp))
              }
              FilledTonalButton(onClick = { showRoutes = true }) {
                Icon(Icons.Default.VolumeUp, null)
                Text(nativeString("Audio"), Modifier.padding(start = 8.dp))
              }
            }
            Text(nativeString(call.audioRoute), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { command(JarvisCallService.INTERRUPT) }) { Text(nativeString("Interrupt Jarvis")) }
            CallButton("End call", Icons.Default.CallEnd, destructive = true) { command(JarvisCallService.HANGUP) }
          }

          call.callId != null || call.calling -> {
            CallButton("Cancel call", Icons.Default.CallEnd, destructive = true) { command(JarvisCallService.HANGUP) }
          }

          else -> {
            CallButton("Call Jarvis", Icons.Default.Call) {
              if (prefs.token.isEmpty()) showSettings = true else withMicrophone(JarvisCallService.OUTGOING)
            }
            FilledTonalButton(onClick = { if (prefs.token.isEmpty()) showSettings = true else command("connect") }, modifier = Modifier.fillMaxWidth()) {
              Text(nativeString(if (call.connected) "Reconnect tablet" else "Receive calls / reconnect"))
            }
            if (onOpenChat != null || onOpenTasks != null) {
              Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                onOpenChat?.let { TextButton(onClick = it) { Text(nativeString("Chat")) } }
                onOpenTasks?.let { TextButton(onClick = it) { Text(nativeString("Tasks & automations")) } }
              }
            }
            onOpenGateway?.let { TextButton(onClick = it) { Text(nativeString("Chat & task connection")) } }
            Text(nativeString("Keep Receive calls connected for incoming calls. Your tablet handles the conversation."), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }
  }
  if (showRoutes) {
    val routes = JarvisCallService.instance?.routes().orEmpty()
    AlertDialog(
      onDismissRequest = { showRoutes = false },
      title = { Text(nativeString("Audio route")) },
      text = {
        Column {
          if (routes.isEmpty()) Text(nativeString("No route is available yet. Wait for call audio to connect."))
          for ((id, label) in routes) TextButton(onClick = { JarvisCallService.instance?.route(id); showRoutes = false }) { Text(label) }
        }
      },
      confirmButton = { TextButton(onClick = { showRoutes = false }) { Text(nativeString("Done")) } },
    )
  }
  message?.let { text ->
    AlertDialog(
      onDismissRequest = { message = null },
      text = { Text(nativeString(text)) },
      confirmButton = { TextButton(onClick = { message = null }) { Text(nativeString("OK")) } },
    )
  }
}

@Composable
private fun CallButton(
  label: String,
  icon: ImageVector,
  destructive: Boolean = false,
  onClick: () -> Unit,
) {
  Button(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().height(56.dp),
    colors = if (destructive) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors(),
  ) {
    Icon(icon, null, Modifier.size(22.dp))
    Text(nativeString(label), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
  }
}
