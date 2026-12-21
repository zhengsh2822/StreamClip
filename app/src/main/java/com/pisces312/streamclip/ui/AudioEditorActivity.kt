package com.pisces312.streamclip.ui

import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.screens.audioeditor.AudioEditorScreen
import com.pisces312.streamclip.ui.state.AudioEditorState

/**
 * 音频编辑主界面（Compose 外壳 + AndroidView 包装 WaveformView）。
 */
class AudioEditorActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_EDIT
        if (mode == MODE_RECORD) {
            finish()
            return
        }
        val audioUriStr = intent.getStringExtra(EXTRA_AUDIO_URI)
        if (audioUriStr == null) {
            finish()
            return
        }
        val loadMode = intent.getStringExtra(EXTRA_LOAD_MODE) ?: LOAD_MODE_C

        setContent {
            val title = stringResource(R.string.title_audio_editor)
            LcStandaloneScaffold(title = title, onBack = { finish() }) {
                val context = LocalContext.current
                val ui = LocalLcUi.current
                val state = remember { AudioEditorState() }
                LaunchedEffect(Unit) {
                    state.init(context, ui)
                    state.loadAudio(Uri.parse(audioUriStr), loadMode)
                }
                DisposableEffect(Unit) {
                    onDispose { state.dispose() }
                }
                AudioEditorScreen(state)
            }
        }
    }

    companion object {
        const val EXTRA_AUDIO_URI = "audio_uri"
        const val EXTRA_MODE = "mode"
        const val EXTRA_LOAD_MODE = "load_mode"
        const val MODE_EDIT = "edit"
        const val MODE_RECORD = "record"
        const val LOAD_MODE_A = "a"
        const val LOAD_MODE_B = "b"
        const val LOAD_MODE_C = "c"
        const val LOAD_MODE_D = "d"
    }
}
