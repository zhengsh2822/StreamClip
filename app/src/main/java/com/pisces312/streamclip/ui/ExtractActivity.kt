package com.pisces312.streamclip.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.screens.audio.ExtractScreen
import com.pisces312.streamclip.ui.state.ExtractState

/**
 * 独立的音频提取 Activity，用于接收外部"用音频提取打开"Intent（Compose）。
 */
class ExtractActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val title = stringResource(R.string.title_extract)
            LcStandaloneScaffold(title = title, onBack = { finish() }) {
                val state = remember { ExtractState() }
                DisposableEffect(Unit) {
                    onDispose { state.dispose() }
                }
                ExtractScreen(state = state, externalUri = intent?.data)
            }
        }
    }

    companion object {
        const val ARG_EXTERNAL_VIDEO_URI = "external_video_uri"
    }
}
