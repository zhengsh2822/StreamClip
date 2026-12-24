package com.pisces312.streamclip.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.theme.LcTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * FFmpeg 实时日志弹层状态（对应 View 版 FfmpegLogSheet + FfmpegLogDialog）。
 *
 * 由根界面创建并通过 [LocalLcFfmpegLog] 下发，弹层挂在根层，
 * 切换模块 tab 不会中断正在运行的任务与日志显示。
 */
@Stable
class LcFfmpegLogState {
    internal var session by mutableStateOf<LcLogSession?>(null)

    /** 取消回调（运行中主按钮触发；完成后自动清空）。 */
    var onCancel: (() -> Unit)? = null

    val isShowing: Boolean get() = session?.open == true

    fun show(command: String, @StringRes titleRes: Int = R.string.ffmpeg_command_title, totalTimeMs: Long = -1) {
        onCancel = null
        session = LcLogSession(
            id = ++sequence,
            command = command,
            titleRes = titleRes,
            totalTimeMs = totalTimeMs,
        )
    }

    fun addLog(text: String) {
        session?.takeIf { it.open }?.addLog(text)
    }

    fun addLog(line: FFmpegService.LogLine) {
        addLog(line.text)
    }

    /** 压缩重试（如 nv12 / 软编降级）时刷新弹层展示的命令。 */
    fun updateCommand(command: String) {
        session?.takeIf { it.open }?.updateCommand(command)
    }

    fun updateProgress(progress: FFmpegService.Progress) {
        session?.takeIf { it.open }?.updateProgress(progress.percent, progress.outputSizeBytes)
    }

    fun updateProgress(percent: Int, outputSizeBytes: Long) {
        session?.takeIf { it.open }?.updateProgress(percent, outputSizeBytes)
    }

    fun onComplete(success: Boolean) {
        val current = session?.takeIf { it.open } ?: return
        onCancel = null
        current.complete(success)
    }

    private var sequence = 0
}

@Stable
internal class LcLogSession(
    val id: Int,
    command: String,
    @StringRes val titleRes: Int,
    val totalTimeMs: Long,
) {
    var command by mutableStateOf(command)
    var open by mutableStateOf(true)
    var logs by mutableStateOf("")
    var percent by mutableIntStateOf(-1)
    var outputSizeBytes by mutableLongStateOf(0L)
    val startedAtMs: Long = System.currentTimeMillis()
    var completed by mutableStateOf(false)
    var success by mutableStateOf(false)
    var cancelling by mutableStateOf(false)

    private val builder = StringBuilder()

    fun addLog(text: String) {
        builder.append(text).append('\n')
        logs = builder.toString()
    }

    fun updateCommand(command: String) {
        this.command = command
    }

    fun updateProgress(p: Int, size: Long) {
        percent = p
        outputSizeBytes = size
    }

    fun complete(ok: Boolean) {
        completed = true
        success = ok
        cancelling = false
    }
}

val LocalLcFfmpegLog = staticCompositionLocalOf<LcFfmpegLogState> {
    error("LcFfmpegLogState not provided")
}

@Composable
fun rememberLcFfmpegLogState(): LcFfmpegLogState = remember { LcFfmpegLogState() }

/** 日志弹层宿主：挂根层，随任务持续显示 / 关闭。 */
@Composable
fun LcFfmpegLogHost(state: LcFfmpegLogState) {
    state.session?.let { session ->
        key(session.id) {
            LogOverlay(state = state, session = session)
        }
    }
}

@Composable
private fun LogOverlay(state: LcFfmpegLogState, session: LcLogSession) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    val contentH = (screenH * 0.84f).coerceAtMost(screenH * 0.92f - 70.dp)
    val logScroll = rememberScrollState()
    LaunchedEffect(session.logs) {
        logScroll.scrollTo(logScroll.maxValue)
    }

    val now = System.currentTimeMillis()
    val elapsedMs = (now - session.startedAtMs).coerceAtLeast(0L)
    val remainingMs = if (session.percent > 0 && session.percent < 100) {
        (elapsedMs.toDouble() / session.percent * (100 - session.percent)).toLong()
    } else {
        null
    }
    val timeInfo = "${stringResource(R.string.progress_elapsed)}: ${formatLogTime(elapsedMs / 1000)} | " +
        "${stringResource(R.string.progress_remaining)}: " +
        (remainingMs?.let { formatLogTime(it / 1000) } ?: "--:--")
    val outputText = "${stringResource(R.string.progress_output)}: " +
        String.format(Locale.US, "%.1f MB", session.outputSizeBytes / (1024.0 * 1024.0))
    val percentText = if (session.percent >= 0) "${session.percent}%" else "--%"
    val monoCaption = typography.caption.copy(fontFamily = FontFamily.Monospace)

    LcSheetFrame(
        open = session.open,
        onRequestClose = { session.open = false },
        onHidden = { if (state.session?.id == session.id) state.session = null },
        cancelable = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(contentH),
        ) {
            LcText(
                text = stringResource(session.titleRes),
                style = typography.section,
                color = colors.inkPrimary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            LcInset(
                modifier = Modifier.fillMaxWidth().height(100.dp),
                contentPadding = PaddingValues(10.dp),
            ) {
                val cmdScroll = rememberScrollState()
                SelectionContainer {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(cmdScroll)) {
                        LcText(
                            text = session.command,
                            style = monoCaption,
                            color = colors.inkPrimary,
                        )
                    }
                }
            }
            LcText(
                text = stringResource(R.string.task_monitor),
                style = typography.section,
                color = colors.inkPrimary,
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
            )
            LcInset(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LcProgressBar(
                            progress = if (session.percent >= 0) session.percent / 100f else 0f,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        LcText(
                            text = percentText,
                            style = typography.display,
                            color = colors.inkPrimary,
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        LcText(
                            text = timeInfo,
                            style = typography.caption,
                            color = colors.inkMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        LcText(
                            text = outputText,
                            style = typography.caption,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
            LcText(
                text = stringResource(R.string.realtime_logs),
                style = typography.section,
                color = colors.inkPrimary,
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
            )
            LcInset(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(10.dp),
            ) {
                SelectionContainer {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(logScroll)) {
                        LcText(
                            text = session.logs,
                            style = monoCaption,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LcSecondaryButton(
                    text = stringResource(R.string.copy_logs),
                    onClick = {
                        clipboard.setText(
                            AnnotatedString("Command:\n${session.command}\n\nLogs:\n${session.logs}")
                        )
                        ui.toast(context.getString(R.string.copied_to_clipboard))
                    },
                    modifier = Modifier.weight(1f),
                )
                val cancelLabel = when {
                    session.cancelling -> stringResource(R.string.cancelling)
                    session.completed -> stringResource(if (session.success) R.string.done else R.string.close)
                    else -> stringResource(R.string.cancel)
                }
                LcPrimaryButton(
                    text = cancelLabel,
                    onClick = {
                        val callback = state.onCancel
                        if (!session.completed && callback != null) {
                            callback()
                            state.onCancel = null
                            session.cancelling = true
                            scope.launch {
                                delay(500)
                                session.cancelling = false
                            }
                        } else {
                            session.open = false
                        }
                    },
                    enabled = !session.cancelling,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun formatLogTime(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
