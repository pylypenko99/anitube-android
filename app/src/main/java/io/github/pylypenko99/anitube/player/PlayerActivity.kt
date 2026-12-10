package io.github.pylypenko99.anitube.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.pylypenko99.anitube.appContainer
import io.github.pylypenko99.anitube.ui.theme.AniTubeTheme

class PlayerActivity : ComponentActivity() {

    private val inPipMode = mutableStateOf(false)

    private val viewModel: PlayerViewModel by viewModels {
        viewModelFactory {
            initializer {
                val req = requireNotNull(appContainer.activePlayback) {
                    "Missing active playback request"
                }
                PlayerViewModel(
                    context = applicationContext,
                    httpClient = appContainer.httpClient,
                    siteClient = appContainer.siteClient,
                    historyStore = appContainer.historyStore,
                    preferences = appContainer.preferences,
                    request = req,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (appContainer.activePlayback == null) {
            finish()
            return
        }
        hideSystemBars()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            AniTubeTheme(forceDark = true) {
                PlayerScreen(
                    viewModel = viewModel,
                    inPipMode = inPipMode.value,
                    onEnterPip = ::enterPip,
                    onBack = ::finish,
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (viewModel.player.isPlaying && !isInPictureInPictureMode) {
            enterPip()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode.value = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            hideSystemBars()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isInPictureInPictureMode) hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        if (appContainer.activePlayback != null && viewModel.state.value.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onStop() {
        super.onStop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        viewModel.saveProgressNow(checkNearEnd = true)
        viewModel.player.pause()
    }

    private fun enterPip() {
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, PlayerActivity::class.java)
    }
}
