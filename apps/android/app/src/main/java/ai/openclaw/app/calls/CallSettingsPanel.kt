package ai.openclaw.app.calls

import ai.openclaw.app.i18n.nativeString
import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

@Composable
internal fun CallSettingsPanel(
  prefs: CallSettings,
  modifier: Modifier,
  onMessage: (String) -> Unit,
  onDisconnect: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var endpoint by remember { mutableStateOf(prefs.endpoint) }
  var fingerprint by remember { mutableStateOf(prefs.fingerprint) }
  var code by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var paired by remember { mutableStateOf(prefs.token.isNotEmpty()) }
  val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

  fun save(): Boolean =
    try {
      val normalized = CallSettings.normalizeEndpoint(endpoint)
      val pin = fingerprint.replace(":", "").trim().lowercase()
      require(pin.isEmpty() || pin.matches(Regex("[0-9a-f]{64}")))
      if (normalized != prefs.endpoint || pin != prefs.fingerprint) {
        if (JarvisCallService.instance != null) onDisconnect()
        prefs.token = ""
        paired = false
      }
      prefs.fingerprint = pin
      prefs.endpoint = normalized
      true
    } catch (_: Exception) {
      onMessage("Enter an HTTPS host and port, plus an optional valid SHA-256 certificate fingerprint.")
      false
    }

  fun openSettings(intent: Intent) {
    runCatching { context.startActivity(intent) }.onFailure { onMessage("Android could not open this setting. Open Jarvis in Android app settings.") }
  }

  Column(
    modifier.verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text(nativeString("Your tablet"), style = MaterialTheme.typography.headlineSmall)
    Text(nativeString(if (paired) "Paired securely" else "Pair once to connect calls"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text(nativeString("Server address and port")) }, placeholder = { Text("https://tablet-host:port") }, singleLine = true, enabled = !busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    OutlinedTextField(fingerprint, { fingerprint = it }, Modifier.fillMaxWidth(), label = { Text(nativeString("Certificate SHA-256 fingerprint")) }, supportingText = { Text(nativeString("Verify this fingerprint on your tablet before pairing.")) }, enabled = !busy)
    OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text(nativeString("One-time pairing code")) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !busy)
    Button(
      enabled = !busy && code.isNotBlank(),
      modifier = Modifier.fillMaxWidth(),
      onClick = {
        if (!save()) return@Button
        val pairingCode = code
        val target = prefs.endpoint
        val pin = prefs.fingerprint
        val client = prefs.client()
        code = ""
        busy = true
        scope.launch {
          val result = withContext(Dispatchers.IO) {
            runCatching {
              val body = JSONObject().put("name", Build.MODEL).put("code", pairingCode).toString()
              val request = Request.Builder().url(target + "/v1/pair").post(body.toRequestBody("application/json".toMediaType())).build()
              client.newCall(request).execute().use { response ->
                check(response.isSuccessful)
                JSONObject(response.body.string()).getString("token").also { require(it.length >= 40) }
              }
            }
          }
          busy = false
          if (result.isSuccess && prefs.endpoint == target && prefs.fingerprint == pin) {
            prefs.token = result.getOrThrow()
            paired = true
            onMessage("Paired. Turn on Receive calls to connect.")
          } else {
            onMessage("Pairing failed. Check the one-time code, certificate fingerprint, server address and Tailscale connection.")
          }
        }
      },
    ) { Text(nativeString(if (busy) "Connecting…" else "Pair with tablet")) }
    Button(
      enabled = !busy,
      modifier = Modifier.fillMaxWidth(),
      onClick = {
        if (!save()) return@Button
        val request = Request.Builder().url(prefs.endpoint + "/v1/health").header("Authorization", "Bearer " + prefs.token).build()
        val client = prefs.client()
        busy = true
        scope.launch {
          val ok = withContext(Dispatchers.IO) { runCatching { client.newCall(request).execute().use { it.isSuccessful } }.getOrDefault(false) }
          busy = false
          onMessage(if (ok) "Authenticated tablet connection verified." else "Connection failed. Check pairing, Tailscale and the tablet service.")
        }
      },
    ) { Text(nativeString("Save & test connection")) }
    Text(nativeString("Call access"), style = MaterialTheme.typography.titleLarge)
    TextButton(onClick = {
      val wanted = mutableListOf(Manifest.permission.BLUETOOTH_CONNECT)
      if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
      permissions.launch(wanted.toTypedArray())
    }) { Text(nativeString("Notifications & Bluetooth permissions")) }
    TextButton(onClick = { openSettings(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, JarvisCallService.CALLS)) }) { Text(nativeString("Ringtone & call notifications")) }
    if (Build.VERSION.SDK_INT >= 34) {
      val fullScreen = context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
      TextButton(onClick = { openSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:${context.packageName}".toUri())) }) {
        Text(nativeString(if (fullScreen) "Full-screen calls allowed" else "Allow full-screen incoming calls"))
      }
    }
    TextButton(onClick = { openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }) { Text(nativeString("Battery & app settings")) }
    TextButton(enabled = !busy && paired, onClick = {
      val client = prefs.client()
      val request = Request.Builder().url(prefs.endpoint + "/v1/history").header("Authorization", "Bearer " + prefs.token).build()
      scope.launch {
        val history = withContext(Dispatchers.IO) {
          runCatching {
            client.newCall(request).execute().use { response ->
              check(response.isSuccessful)
              val rows = JSONArray(response.body.string())
              (0 until rows.length()).joinToString("\n") { index ->
                val row = rows.getJSONObject(index)
                "${Date(row.getLong("created"))}: ${row.getString("direction")} — ${row.getString("outcome")}"
              }.ifEmpty { "No calls recorded" }
            }
          }.getOrDefault("Could not load call history")
        }
        onMessage(history)
      }
    }) { Text(nativeString("Recent calls")) }
    TextButton(onClick = { if (JarvisCallService.instance != null) onDisconnect() }) { Text(nativeString("Disconnect call listener")) }
    Text(nativeString("Quiet hours and incoming-call policy are controlled on your tablet. Force stop, disabled notifications and battery restrictions can block incoming calls."), style = MaterialTheme.typography.bodySmall)
  }
}
