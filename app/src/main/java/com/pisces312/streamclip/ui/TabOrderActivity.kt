package com.pisces312.streamclip.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.screens.log.TabOrderScreen
import com.pisces312.streamclip.ui.state.TabOrderState

/** 功能排序页（Compose）。 */
class TabOrderActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val title = stringResource(R.string.tab_order_title)
            LcStandaloneScaffold(title = title, onBack = { finish() }) {
                val state = remember { TabOrderState() }
                TabOrderScreen(state)
            }
        }
    }
}
