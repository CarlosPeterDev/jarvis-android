package ai.openclaw.app.calls

import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import androidx.annotation.RequiresApi

class JarvisConnectionService : ConnectionService() {
  override fun onConnectionServiceFocusGained() {
    JarvisCallService.instance?.telecomFocusGained()
  }

  override fun onConnectionServiceFocusLost() {
    JarvisCallService.instance?.telecomFocusLost()
    connectionServiceFocusReleased()
  }

  override fun onCreateIncomingConnection(
    account: PhoneAccountHandle?,
    request: ConnectionRequest,
  ): Connection {
    val owner = JarvisCallService.instance ?: return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
    if (request.extras?.getString("callId") != JarvisCallService.snapshot.value.callId) return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
    return JarvisConnection().also {
      owner.connection = it
      it.setRinging()
    }
  }

  override fun onCreateOutgoingConnection(
    account: PhoneAccountHandle?,
    request: ConnectionRequest,
  ): Connection {
    val owner = JarvisCallService.instance ?: return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
    if (JarvisCallService.snapshot.value.callId == null) return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
    return JarvisConnection().also {
      owner.connection = it
      it.setDialing()
      owner.activate()
    }
  }

  override fun onCreateIncomingConnectionFailed(
    account: PhoneAccountHandle?,
    request: ConnectionRequest,
  ) {
    JarvisCallService.instance?.hangup()
  }

  override fun onCreateOutgoingConnectionFailed(
    account: PhoneAccountHandle?,
    request: ConnectionRequest,
  ) {
    JarvisCallService.instance?.hangup()
  }
}

class JarvisConnection : Connection() {
  private var endpoints: List<CallEndpoint> = emptyList()
  private var legacyRoutes = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER

  init {
    connectionProperties = PROPERTY_SELF_MANAGED
    setAudioModeIsVoip(true)
    setCallerDisplayName("Jarvis", android.telecom.TelecomManager.PRESENTATION_ALLOWED)
    connectionCapabilities = CAPABILITY_MUTE
  }

  override fun onShowIncomingCallUi() {
    JarvisCallService.instance?.showIncoming()
  }

  @RequiresApi(34)
  override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
    endpoints = availableEndpoints
  }

  @RequiresApi(34)
  override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
    JarvisCallService.instance?.audioRouteChanged(callEndpoint.endpointName.toString())
  }

  // Android 12/13 use CallAudioState; Android 14+ owns routes through endpoints.
  @Suppress("DEPRECATION")
  override fun onCallAudioStateChanged(state: CallAudioState) {
    if (Build.VERSION.SDK_INT < 34) {
      legacyRoutes = state.supportedRouteMask
      JarvisCallService.instance?.audioRouteChanged(routes().firstOrNull { it.first == state.route.toString() }?.second ?: "Phone audio")
    }
  }

  @Suppress("DEPRECATION")
  fun routes(): List<Pair<String, String>> =
    if (Build.VERSION.SDK_INT >= 34) {
      endpoints.map { it.identifier.toString() to it.endpointName.toString() }
    } else {
      listOf(
        CallAudioState.ROUTE_EARPIECE to "Earpiece",
        CallAudioState.ROUTE_SPEAKER to "Speaker",
        CallAudioState.ROUTE_WIRED_HEADSET to "Wired headset",
        CallAudioState.ROUTE_BLUETOOTH to "Bluetooth",
      ).filter { legacyRoutes and it.first != 0 }.map { it.first.toString() to it.second }
    }

  @Suppress("DEPRECATION")
  fun selectRoute(id: String) {
    val owner = JarvisCallService.instance ?: return
    if (Build.VERSION.SDK_INT >= 34) {
      val endpoint = endpoints.firstOrNull { it.identifier.toString() == id } ?: return
      requestCallEndpointChange(
        endpoint,
        owner.mainExecutor,
        object : OutcomeReceiver<Void, CallEndpointException> {
          override fun onResult(result: Void?) = Unit

          override fun onError(error: CallEndpointException) {
            owner.audioRouteChanged("Route unavailable; choose another device")
          }
        },
      )
    } else {
      id.toIntOrNull()?.takeIf { legacyRoutes and it != 0 }?.let(::setAudioRoute)
    }
  }

  override fun onAnswer() {
    JarvisCallService.instance?.answer()
  }

  override fun onAnswer(videoState: Int) {
    onAnswer()
  }

  override fun onReject() {
    JarvisCallService.instance?.let { owner ->
      owner.startService(
        android.content
          .Intent(owner, JarvisCallService::class.java)
          .setAction(JarvisCallService.DECLINE)
          .putExtra("callId", JarvisCallService.snapshot.value.callId),
      )
    }
  }

  override fun onDisconnect() {
    JarvisCallService.instance?.hangup()
  }

  override fun onAbort() {
    onDisconnect()
  }
}
