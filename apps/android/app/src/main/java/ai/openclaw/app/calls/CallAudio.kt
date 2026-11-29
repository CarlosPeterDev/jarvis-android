package ai.openclaw.app.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/** Opus utterances: existing tablet STT/TTS are file based. No cloud recognizer. */
class CallAudio(
  private val context: Context,
  private val send: (ByteArray) -> Unit,
  private val failed: (String) -> Unit,
) {
  private val handler = Handler(Looper.getMainLooper())
  private var recorder: MediaRecorder? = null
  private var player: MediaPlayer? = null
  private var input: File? = null
  private var output: File? = null
  private var started = 0L
  private var lastVoice = 0L
  private var heardVoice = false
  private var active = false
  private var waiting = false
  var muted = false
    set(value) {
      field = value
      if (value) discardInput() else listen()
    }
  private val poll =
    object : Runnable {
      override fun run() {
        val current = recorder ?: return
        try {
          val now = SystemClock.elapsedRealtime()
          if (current.maxAmplitude > 1400) {
            heardVoice = true
            lastVoice = now
          }
          if ((heardVoice && now - lastVoice > 900 && now - started > 1200) || now - started > 20_000) {
            val file = input
            current.stop()
            current.release()
            recorder = null
            input = null
            if (heardVoice && file != null) {
              val bytes = try {
                file.readBytes()
              } finally {
                file.delete()
              }
              waiting = true
              if (bytes.size <= 1_000_000) {
                send(bytes)
              } else {
                waiting = false
                failed("Microphone recording failed. End the call and try again.")
              }
            } else {
              file?.delete()
              listen()
            }
          } else {
            handler.postDelayed(this, 100)
          }
        } catch (_: Exception) {
          discardInput()
          failed("Microphone recording failed. End the call and try again.")
        }
      }
    }

  fun start() {
    if (active) return
    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      failed("Microphone permission is required for calls.")
      return
    }
    active = true
    waiting = false
    // Telecom owns focus and communication mode for this self-managed call.
    // A second request is rejected while Telecom holds locked call focus.
    listen()
  }

  private fun listen() {
    if (!active || muted || waiting || player != null || recorder != null) return
    try {
      val file = File.createTempFile("jarvis-mic-", ".ogg", context.cacheDir)
      input = file
      val current = MediaRecorder(context)
      recorder = current
      current.apply {
        setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        setOutputFormat(MediaRecorder.OutputFormat.OGG)
        setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
        setAudioChannels(1)
        setAudioSamplingRate(48000)
        setAudioEncodingBitRate(24000)
        setOutputFile(file.absolutePath)
        prepare()
        start()
      }
      started = SystemClock.elapsedRealtime()
      lastVoice = started
      heardVoice = false
      handler.postDelayed(poll, 100)
    } catch (_: Exception) {
      discardInput()
      failed("Microphone recording failed. End the call and try again.")
    }
  }

  fun play(bytes: ByteArray) {
    if (!active || bytes.size > 4_000_000) return
    discardInput()
    stopPlayer()
    waiting = false
    try {
      val file = File.createTempFile("jarvis-reply-", ".ogg", context.cacheDir)
      output = file
      file.writeBytes(bytes)
      val current = MediaPlayer()
      player = current
      current.apply {
        setAudioAttributes(
          AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
        )
        setDataSource(file.absolutePath)
        setOnCompletionListener {
          stopPlayer()
          listen()
        }
        setOnErrorListener { _, _, _ ->
          stopPlayer()
          failed("Voice playback failed. Check the selected audio route.")
          true
        }
        prepare()
        start()
      }
    } catch (_: Exception) {
      stopPlayer()
      failed("Voice playback failed. Check the selected audio route.")
    }
  }

  fun ready() {
    waiting = false
    listen()
  }

  fun interrupt() {
    stopPlayer()
    waiting = false
    listen()
  }

  private fun discardInput() {
    handler.removeCallbacks(poll)
    val current = recorder
    recorder = null
    runCatching { current?.stop() }
    runCatching { current?.release() }
    input?.delete()
    input = null
  }

  private fun stopPlayer() {
    player?.release()
    player = null
    output?.delete()
    output = null
  }

  fun stop() {
    active = false
    waiting = false
    discardInput()
    stopPlayer()
  }
}
