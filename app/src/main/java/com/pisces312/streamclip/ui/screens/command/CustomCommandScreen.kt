package com.pisces312.streamclip.ui.screens.command

import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.pisces312.streamclip.R
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.app.LocalLcPagePadding
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcFfmpegLogState
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcProgressBar
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcFfmpegLog
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.ui.state.CustomCommandState
import com.pisces312.streamclip.ui.state.CustomCommandType
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val COMMAND_PLACEHOLDER = "-i /sdcard/input.mp4 -c:v libx264 -crf 23 /sdcard/output.mp4"

/** 自定义命令页（Compose 版，对齐原 CustomCommandFragment）。 */
@Composable
fun CustomCommandScreen(
    state: CustomCommandState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val logState = LocalLcFfmpegLog.current
    val page = LocalLcPagePadding.current

    LaunchedEffect(Unit) { state.restore(context) }
    LcPersistOnPause { state.persist(context) }

    val type = state.type
    val mono = typography.body.copy(fontFamily = FontFamily.Monospace)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = page.horizontal,
                end = page.horizontal,
                top = page.top + 4.dp,
                bottom = page.bottom + 16.dp,
            ),
    ) {
        LcCard(modifier = Modifier.fillMaxWidth()) {
            LcParamRow(
                label = stringResource(R.string.command_type),
                value = type.displayName,
                hint = stringResource(type.hintRes),
                onClick = {
                    val title = context.getString(
                        R.string.compress_pick_title,
                        context.getString(R.string.command_type),
                    )
                    val options = CustomCommandType.entries.map { it.displayName }
                    ui.picker(title = title, options = options, selectedIndex = state.typeIndex) { idx ->
                        state.selectType(context, idx)
                    }
                },
            )
        }

        LcText(
            text = stringResource(type.paramsRes),
            style = typography.groupLabel,
            color = colors.inkMuted,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp),
        )

        LcCard(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(12.dp),
        ) {
            BasicTextField(
                value = state.command,
                onValueChange = { state.command = it },
                modifier = Modifier.fillMaxSize(),
                textStyle = mono.copy(color = colors.inkPrimary),
                cursorBrush = SolidColor(colors.blue),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (state.command.isEmpty()) {
                            LcText(
                                text = COMMAND_PLACEHOLDER,
                                style = mono,
                                color = colors.inkMuted,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }

        Spacer(Modifier.height(12.dp))
        LcPrimaryButton(
            text = stringResource(R.string.execute_command),
            onClick = { executeCommand(state, context, ui, logState) },
            enabled = !state.executing,
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.showProgress) {
            LcProgressBar(
                progress = state.progressPercent / 100f,
                modifier = Modifier.padding(top = 8.dp),
            )
            LcText(
                text = state.progressMessage,
                style = typography.caption,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun executeCommand(
    state: CustomCommandState,
    context: android.content.Context,
    ui: com.pisces312.streamclip.ui.components.LcUiState,
    logState: LcFfmpegLogState,
) {
    val command = state.command.trim()
    if (command.isEmpty()) {
        ui.toast(context.getString(R.string.enter_ffmpeg_command))
        return
    }
    val type = state.type
    state.executing = true
    state.showProgress = true
    state.progressPercent = 0
    state.progressMessage = context.getString(R.string.executing)

    val activity = context.findActivity()
    if (SettingsManager.isKeepScreenOn(context)) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    val inputPath = parseInputPath(command)
    val outputPath = if (type == CustomCommandType.FFMPEG) parseOutputPath(command) else null
    logState.show("${type.displayName}: $command", type.titleRes)
    logState.onCancel = {
        FFmpegService.cancelCurrentSession()
        ui.toast(context.getString(R.string.cancelled))
    }

    state.scope.launch {
        val totalTimeMs = if (inputPath != null && type == CustomCommandType.FFMPEG) {
            withContext(Dispatchers.IO) { FFmpegService.probeMediaInfo(inputPath)?.durationMs ?: -1L }
        } else {
            -1L
        }
        if (type == CustomCommandType.FFMPEG) {
            logState.updateProgress(FFmpegService.Progress(percent = 0, totalTimeMs = totalTimeMs))
        }
        LogCollector.d("CustomCommand", "Type=$type, Command: $command")

        val result = when (type) {
            CustomCommandType.FFMPEG -> FFmpegService.executeCommand(
                command = command,
                outputPath = outputPath,
                totalTimeMs = totalTimeMs,
                onProgress = { progress ->
                    state.scope.launch {
                        val percent = if (progress.percent >= 0) progress.percent else 0
                        state.progressPercent = percent
                        state.progressMessage = if (progress.percent >= 0) {
                            "${progress.percent}% - ${progress.message}"
                        } else {
                            progress.message
                        }
                        logState.updateProgress(progress)
                    }
                },
                onLog = { line ->
                    state.scope.launch { logState.addLog(line.text) }
                },
            )

            CustomCommandType.FFPROBE -> withContext(Dispatchers.IO) {
                val session = FFprobeKit.execute(command)
                val success = ReturnCode.isSuccess(session.getReturnCode())
                val output = session.getOutput()
                val logs = session.getAllLogsAsString()
                withContext(Dispatchers.Main) {
                    logState.addLog("ReturnCode: ${session.getReturnCode()}")
                    if (output.isNotEmpty()) {
                        logState.addLog("=== OUTPUT ===")
                        output.lines().forEach { logState.addLog(it) }
                    }
                    if (logs.isNotEmpty() && logs != output) {
                        logState.addLog("=== LOGS ===")
                        logs.lines().forEach { logState.addLog(it) }
                    }
                }
                FFmpegService.Result(
                    success = success,
                    outputPath = null,
                    error = if (!success) logs.ifEmpty { "FFprobe failed" } else null,
                )
            }
        }

        withContext(Dispatchers.Main) {
            state.executing = false
            state.showProgress = false
            state.progressPercent = 100
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            logState.updateProgress(
                FFmpegService.Progress(
                    percent = 100,
                    processedTimeMs = totalTimeMs.coerceAtLeast(0),
                    totalTimeMs = totalTimeMs,
                    outputSizeBytes = if (outputPath != null) java.io.File(outputPath).length() else 0L,
                )
            )
            logState.onComplete(result.success)
            if (result.success) {
                ui.toast(context.getString(R.string.command_complete))
            } else {
                ui.toast(context.getString(R.string.command_failed, result.error))
            }
        }
    }
}

private fun parseInputPath(command: String): String? {
    val regex = "-i\\s+\"?([^\"\\s]+)\"?".toRegex()
    return regex.find(command)?.groupValues?.get(1)
}

private fun parseOutputPath(command: String): String? {
    val trimmed = command.trim()
    val lastQuote = trimmed.lastIndexOf('"')
    return if (lastQuote > 0 && trimmed.count { it == '"' } % 2 == 0) {
        val start = trimmed.lastIndexOf('"', lastQuote - 1)
        trimmed.substring(start + 1, lastQuote)
    } else {
        trimmed.substringAfterLast(' ').takeIf { it.isNotEmpty() && !it.startsWith("-") }
    }
}
