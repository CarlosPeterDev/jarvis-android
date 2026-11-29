package ai.openclaw.app.ui

import ai.openclaw.app.MainViewModel
import ai.openclaw.app.calls.JarvisCallsScreen
import ai.openclaw.app.i18n.nativeString
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Chooses onboarding or the authenticated app shell from persisted app state. */
@Composable
fun RootScreen(
  viewModel: MainViewModel,
  openCallsRequested: Boolean = false,
  onCallsOpened: () -> Unit = {},
) {
  val onboardingCompleted by viewModel.onboardingCompleted.collectAsState()
  val features = rememberWindowDisplayFeatures()
  var setupCalls by rememberSaveable { mutableStateOf(false) }

  if (!onboardingCompleted) {
    LaunchedEffect(openCallsRequested) {
      if (openCallsRequested) {
        setupCalls = true
        onCallsOpened()
      }
    }
    if (setupCalls) {
      JarvisCallsScreen(onBack = { setupCalls = false })
    } else {
      Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.weight(1f)) {
          FoldAwareContent(features = features) {
            OnboardingFlow(viewModel = viewModel, modifier = Modifier.fillMaxSize())
          }
        }
        TextButton(onClick = { setupCalls = true }, modifier = Modifier.navigationBarsPadding()) {
          Text(nativeString("Calls"))
        }
      }
    }
  } else {
    ShellScreen(
      viewModel = viewModel,
      modifier = Modifier.fillMaxSize(),
      features = features,
      openCallsRequested = openCallsRequested,
      onCallsOpened = onCallsOpened,
    )
  }
}
