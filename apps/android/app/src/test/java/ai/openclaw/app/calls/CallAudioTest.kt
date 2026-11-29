package ai.openclaw.app.calls

import android.Manifest
import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaRecorder

/** Captures platform recorder startup, without replacing any CallAudio behavior. */
@Implements(MediaRecorder::class)
class CallRecorderShadow : ShadowMediaRecorder() {
  companion object {
    var starts = 0
  }

  @Implementation
  override fun start() {
    super.start()
    starts++
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [CallRecorderShadow::class])
class CallAudioTest {
  @Test
  fun telecomOwnedFocusDoesNotRejectMicrophoneStartupOrResetTelecomMode() {
    val context = RuntimeEnvironment.getApplication()
    shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    manager.mode = AudioManager.MODE_IN_COMMUNICATION
    shadowOf(manager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
    CallRecorderShadow.starts = 0
    val failures = mutableListOf<String>()
    val audio = CallAudio(context, {}, { failures += "failure" })
    try {
      audio.start()
      assertEquals(emptyList<String>(), failures)
      assertEquals(1, CallRecorderShadow.starts)
      assertNull(shadowOf(manager).lastAudioFocusRequest)
    } finally {
      audio.stop()
    }
    assertEquals(AudioManager.MODE_IN_COMMUNICATION, manager.mode)
  }
}
