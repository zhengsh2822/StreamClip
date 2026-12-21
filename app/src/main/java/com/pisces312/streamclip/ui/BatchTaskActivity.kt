package com.pisces312.streamclip.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.screens.log.BatchTaskScreen

/** 批量任务列表页（Compose）。 */
class BatchTaskActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val title = stringResource(R.string.batch_tasks)
            LcStandaloneScaffold(title = title, onBack = { finish() }) {
                BatchTaskScreen()
            }
        }
    }
}
