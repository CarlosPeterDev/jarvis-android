package ai.openclaw.app.calls

import ai.openclaw.app.MainActivity
import ai.openclaw.app.ui.OpenClawTheme
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Private lock-screen host; the normal launcher opens the OpenClaw shell. */
class JarvisCallsActivity : ComponentActivity() {
  private var answerCallId by mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    acceptIntent(intent)
    setContent {
      val call by JarvisCallService.snapshot.collectAsState()
      setShowWhenLocked(call.callId != null)
      setTurnScreenOn(call.ringing)
      OpenClawTheme {
        JarvisCallsScreen(
          answerCallId = answerCallId,
          onAnswerConsumed = { answerCallId = null },
          onBack = {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
          },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    acceptIntent(intent)
  }

  private fun acceptIntent(intent: Intent) {
    answerCallId =
      if (intent.action == JarvisCallService.ANSWER && intent.component?.className == javaClass.name) {
        intent.getStringExtra("callId")?.takeIf { it == JarvisCallService.snapshot.value.callId }
      } else {
        null
      }
  }
}
