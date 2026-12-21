package com.pisces312.streamclip.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.screens.video.TrimScreen
import com.pisces312.streamclip.ui.state.TrimState

/**
 * 独立的视频剪辑 Activity，用于接收外部"用视频剪辑打开"Intent（Compose）。
 */
class TrimActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val title = stringResource(R.string.title_trim)
            LcStandaloneScaffold(title = title, onBack = { finish() }) {
                val state = remember { TrimState() }
                DisposableEffect(Unit) {
                    onDispose { state.dispose() }
                }
                TrimScreen(state = state, externalUri = intent?.data)
            }
        }
    }

    companion object {
        const val ARG_EXTERNAL_VIDEO_URI = "external_video_uri"
    }
}
