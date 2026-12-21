package com.pisces312.streamclip.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.screens.video.CompressScreen
import com.pisces312.streamclip.ui.state.CompressState

/**
 * 独立的视频压缩 Activity，用于接收外部"用视频压缩打开"Intent（Compose）。
 */
class CompressActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val title = stringResource(R.string.title_compress)
            LcStandaloneScaffold(title = title, onBack = { finish() }) {
                val state = remember { CompressState() }
                DisposableEffect(Unit) {
                    onDispose { state.dispose() }
                }
                CompressScreen(state = state, externalUri = intent?.data)
            }
        }
    }

    companion object {
        const val ARG_EXTERNAL_VIDEO_URI = "external_video_uri"
    }
}
