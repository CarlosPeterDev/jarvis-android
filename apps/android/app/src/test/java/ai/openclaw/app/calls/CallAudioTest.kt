package ai.openclaw.app.calls

import android.Manifest
import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaRecorder
import java.time.Duration

/** Captures platform recorder startup, without replacing any CallAudio behavior. */
@Implements(MediaRecorder::class)
class CallRecorderShadow : ShadowMediaRecorder() {
  companion object {
    var starts = 0
    var releases = 0
    var failStop = false
  }

  @Implementation
  override fun start() {
    super.start()
    starts++
  }

  @Implementation
  override fun stop() {
    if (failStop) throw RuntimeException("Fixture recorder stop failure")
    super.stop()
  }

  @Implementation
  override fun release() {
    releases++
    super.release()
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
    CallRecorderShadow.failStop = false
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

  @Test
  fun recorderStopFailureReleasesTheRecorderAndDeletesTheTemporaryClip() {
    val context = RuntimeEnvironment.getApplication()
    shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
    CallRecorderShadow.failStop = true
    CallRecorderShadow.releases = 0
    val failures = mutableListOf<String>()
    val audio = CallAudio(context, {}, { failures += "failure" })
    try {
      audio.start()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(21))
      assertEquals(1, failures.size)
      assertEquals(1, CallRecorderShadow.releases)
      assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("jarvis-mic-") })
    } finally {
      audio.stop()
      CallRecorderShadow.failStop = false
    }
  }

}
