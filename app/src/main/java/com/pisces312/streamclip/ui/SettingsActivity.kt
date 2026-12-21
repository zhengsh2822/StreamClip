package com.pisces312.streamclip.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.screens.settings.SettingsScreen
import com.pisces312.streamclip.ui.state.SettingsState

/**
 * 设置页容器（Compose）。
 *
 * 设计规范：「设置」不放进顶部胶囊导航，改由主界面右上角齿轮按钮打开，
 * 避免导航栏出现与功能模块并列的「设置」标签。
 */
class SettingsActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LcStandaloneScaffold(
                title = stringResource(R.string.title_menu),
                onBack = { finish() },
            ) {
                val state = remember { SettingsState() }
                DisposableEffect(Unit) {
                    onDispose { state.dispose() }
                }
                SettingsScreen(state)
            }
        }
    }
}
