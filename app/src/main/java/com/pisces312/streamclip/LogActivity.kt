package com.pisces312.streamclip

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.ui.app.LcStandaloneScaffold
import com.pisces312.streamclip.ui.components.LcVectorIconButton
import com.pisces312.streamclip.ui.components.rememberLcUiState
import com.pisces312.streamclip.ui.screens.log.LogScreen
import com.pisces312.streamclip.ui.state.LogState
import kotlinx.coroutines.launch

/** 日志查看页（Compose）。 */
class LogActivity : BaseActivity() {

    override val drawsBehindStatusBar: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val title = stringResource(R.string.title_logs)
            val ui = rememberLcUiState()
            val state = remember { LogState() }
            val scope = rememberCoroutineScope()
            LcStandaloneScaffold(
                title = title,
                onBack = { finish() },
                ui = ui,
                actions = {
                    // 异步读取完成前不显示操作按钮（对齐上游禁用菜单项的时序）
                    if (state.loaded) {
                        LcVectorIconButton(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.copy_logs),
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("StreamClip Logs", state.logText))
                                ui.toast(context.getString(R.string.logs_copied))
                            },
                        )
                        LcVectorIconButton(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.share_logs),
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_logs_subject))
                                    putExtra(Intent.EXTRA_TEXT, state.logText)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_logs)))
                            },
                        )
                        LcVectorIconButton(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.clear_logs_title),
                            onClick = {
                                ui.alert(
                                    title = context.getString(R.string.clear_logs_title),
                                    message = context.getString(R.string.clear_logs_confirm),
                                    positive = context.getString(R.string.yes),
                                    negative = context.getString(R.string.no),
                                    onPositive = {
                                        scope.launch {
                                            state.clear(context)
                                            ui.toast(context.getString(R.string.logs_cleared))
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
            ) {
                LogScreen(state)
            }
        }
    }
}
