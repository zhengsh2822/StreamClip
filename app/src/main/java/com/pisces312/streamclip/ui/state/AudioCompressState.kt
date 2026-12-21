package com.pisces312.streamclip.ui.state

import android.content.Context
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.components.LcFfmpegLogState
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.attribute.FileTime
import java.util.Locale

/** 音频压缩页状态（模块级保活 + SessionStore 恢复）。 */
@Stable
class AudioCompressState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var loaded by mutableStateOf(false)
    var videoPath by mutableStateOf<String?>(null)
    var originalMediaInfo by mutableStateOf<MediaInfo?>(null)
    var isAudioOnlyInput by mutableStateOf(false)
    private var sourceFileTimes: Pair<FileTime?, FileTime?>? = null

    var encoderIndex by mutableIntStateOf(2)
    var bitrateIndex by mutableIntStateOf(3)
    var sampleRateIndex by mutableIntStateOf(0)

    var infoPath by mutableStateOf<String?>(null)
    var infoText by mutableStateOf<String?>(null)

    var executing by mutableStateOf(false)
    var showProgress by mutableStateOf(false)
    var progressPercent by mutableIntStateOf(0)
    var progressMessage by mutableStateOf("")

    val encoder: String
        get() = CompressConfig.AUDIO_ENCODERS.getOrElse(encoderIndex) { CompressConfig.AUDIO_ENCODERS[0] }.first
    val bitrate: String
        get() = CompressConfig.AUDIO_BITRATES.getOrElse(bitrateIndex) { CompressConfig.AUDIO_BITRATES[0] }.first
    val sampleRate: String
        get() = CompressConfig.AUDIO_SAMPLE_RATES.getOrElse(sampleRateIndex) { CompressConfig.AUDIO_SAMPLE_RATES[0] }.first

    val showAudioOptions: Boolean get() = encoder != "copy" && encoder != "none"

    fun restore(ctx: Context) {
        if (loaded) return
        loaded = true
        SessionStore.string(ctx, PAGE, KEY_POSITIONS)
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?.let { saved ->
                saved.getOrNull(0)?.takeIf { it in CompressConfig.AUDIO_ENCODERS.indices }?.let { encoderIndex = it }
                saved.getOrNull(1)?.takeIf { it in CompressConfig.AUDIO_BITRATES.indices }?.let { bitrateIndex = it }
                saved.getOrNull(2)?.takeIf { it in CompressConfig.AUDIO_SAMPLE_RATES.indices }?.let { sampleRateIndex = it }
            }
        SessionStore.string(ctx, PAGE, KEY_PATH)?.let { path ->
            if (File(path).exists()) applySelectedPath(ctx, path) else SessionStore.clearPage(ctx, PAGE)
        }
    }

    fun persist(ctx: Context) {
        SessionStore.putString(ctx, PAGE, KEY_PATH, videoPath)
        val positions = listOf(encoderIndex, bitrateIndex, sampleRateIndex).joinToString(",")
        SessionStore.putString(ctx, PAGE, KEY_POSITIONS, positions)
    }

    fun handleUri(ctx: Context, ui: LcUiState, uri: Uri) {
        val path = FileUtils.getPathFromUri(ctx, uri)
        if (path != null) {
            SettingsManager.setLastVideoDir(ctx, uri)
            SessionStore.takeUriPermission(ctx, uri)
            applySelectedPath(ctx, path)
            persist(ctx)
        } else {
            ui.toast(ctx.getString(R.string.cannot_get_path))
        }
    }

    private fun applySelectedPath(ctx: Context, path: String) {
        videoPath = path
        sourceFileTimes = FileUtils.readFileTimes(path)
        isAudioOnlyInput = false
        originalMediaInfo = null
        scope.launch {
            val info = withContext(Dispatchers.IO) { FFmpegService.probeMediaInfo(path) }
            if (info != null) {
                originalMediaInfo = info
                isAudioOnlyInput = info.video == null
                if (info.video != null) {
                    buildVideoInfo(ctx, info)
                } else if (info.audio != null) {
                    buildAudioInfo(ctx, path, info)
                } else {
                    // 无法识别格式：保持信息卡隐藏
                }
            }
        }
    }

    private fun buildAudioInfo(ctx: Context, path: String, info: MediaInfo) {
        infoPath = path
        val fileSizeMB = File(path).let { f ->
            if (f.exists()) String.format(Locale.US, "%.1f MB", f.length() / (1024.0 * 1024.0)) else "N/A"
        }
        val lines = mutableListOf<String>()
        lines.add("${ctx.getString(R.string.info_size)}: $fileSizeMB")
        val audio = info.audio
        lines.add("${ctx.getString(R.string.info_audio)}: ${audio?.codec ?: ""} ${info.audioSampleRate}Hz ${audio?.channelLayout ?: ""}")
        if (info.creationTime.isNotEmpty()) {
            lines.add("${ctx.getString(R.string.info_creation_time)}: ${info.creationTime}")
        }
        infoText = lines.joinToString("\n")
    }

    private fun buildVideoInfo(ctx: Context, info: MediaInfo) {
        infoPath = info.path
        val fileSizeMB = File(info.path).let { f ->
            if (f.exists()) String.format(Locale.US, "%.1f MB", f.length() / (1024.0 * 1024.0)) else "N/A"
        }
        val lines = mutableListOf<String>()
        lines.add("${ctx.getString(R.string.info_size)}: $fileSizeMB")
        lines.add("${ctx.getString(R.string.info_video)}: ${info.videoCodec} ${info.resolution} ${info.frameRate}")
        if (info.audioCodec.isNotEmpty()) {
            lines.add("${ctx.getString(R.string.info_audio)}: ${info.audioCodec} ${info.audioSampleRateStr} ${info.audioBitrateKbps}")
        }
        infoText = lines.joinToString("\n")
    }

    fun setEncoder(ctx: Context, index: Int) {
        encoderIndex = index.coerceIn(0, CompressConfig.AUDIO_ENCODERS.lastIndex)
        persist(ctx)
    }

    fun setBitrate(ctx: Context, index: Int) {
        bitrateIndex = index.coerceIn(0, CompressConfig.AUDIO_BITRATES.lastIndex)
        persist(ctx)
    }

    fun setSampleRate(ctx: Context, index: Int) {
        sampleRateIndex = index.coerceIn(0, CompressConfig.AUDIO_SAMPLE_RATES.lastIndex)
        persist(ctx)
    }

    fun showHelp(ctx: Context, ui: LcUiState, key: String) {
        val title = when (key) {
            "audio" -> ctx.getString(R.string.cfg_audio)
            "audioBitrate" -> ctx.getString(R.string.cfg_audio_bitrate)
            "audioSampleRate" -> ctx.getString(R.string.cfg_audio_sample_rate)
            else -> ctx.getString(R.string.info_help)
        }
        val messageRes = CompressConfig.HELP_TEXTS[key]
        val message = if (messageRes != null) {
            try {
                ctx.getString(ctx.resources.getIdentifier(messageRes, "string", ctx.packageName))
            } catch (e: Exception) {
                ctx.getString(R.string.info_no_help)
            }
        } else {
            ctx.getString(R.string.info_no_help)
        }
        ui.alert(title = title, message = message, positive = ctx.getString(R.string.ok))
    }

    fun execute(ctx: Context, ui: LcUiState, logState: LcFfmpegLogState) {
        val path = videoPath
        if (path == null) {
            ui.toast(ctx.getString(R.string.please_select_video))
            return
        }
        val audioEncoder = encoder
        val audioBitrate = bitrate
        val audioSampleRate = sampleRate
        val sourceFile = File(path)
        val outputDir = SettingsManager.getOutputDir(ctx, sourceFile, "AudioCompress")
        val outputExt = if (isAudioOnlyInput) {
            when (audioEncoder) {
                "aac" -> "m4a"
                "libmp3lame" -> "mp3"
                "flac" -> "flac"
                "libopus" -> "opus"
                else -> originalMediaInfo?.audioExtension ?: "m4a"
            }
        } else {
            "mp4"
        }
        val outputName = SettingsManager.getOutputFileName(ctx, sourceFile.name, "audio_compressed", outputExt)
        val outPath = File(outputDir, outputName).absolutePath

        val cmd = buildString {
            append("-y -i \"$path\" ")
            if (!isAudioOnlyInput) {
                append("-c:v copy ")
            }
            if (audioEncoder == "none") {
                append("-an ")
            } else {
                append("-c:a $audioEncoder ")
                if (audioEncoder != "copy") {
                    if (audioBitrate != "copy") {
                        append("-b:a ${audioBitrate}k ")
                    }
                    if (audioSampleRate != "copy") {
                        append("-ar $audioSampleRate ")
                    }
                }
            }
            if (isAudioOnlyInput) {
                append("-vn ")
            }
            append("\"$outPath\"")
        }

        executing = true
        showProgress = true
        progressPercent = 0
        progressMessage = ctx.getString(R.string.compressing)
        val activity = ctx.findActivity()
        if (SettingsManager.isKeepScreenOn(ctx)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        logState.show(cmd)
        logState.onCancel = { FFmpegService.cancelCurrentSession() }

        scope.launch {
            val totalTimeMs = originalMediaInfo?.durationMs ?: -1L
            LogCollector.d("AudioCompress", "Command: $cmd")
            val result = FFmpegService.executeCommand(
                cmd,
                outPath,
                totalTimeMs = totalTimeMs,
                onProgress = { progress ->
                    scope.launch {
                        progressPercent = progress.percent
                        progressMessage = "${progress.percent}%"
                        logState.updateProgress(progress)
                    }
                },
                onLog = { line ->
                    scope.launch { logState.addLog(line) }
                },
            )

            withContext(Dispatchers.Main) {
                executing = false
                showProgress = false
                progressPercent = 100
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                logState.updateProgress(
                    FFmpegService.Progress(
                        percent = 100,
                        processedTimeMs = totalTimeMs.coerceAtLeast(0),
                        totalTimeMs = totalTimeMs,
                        outputSizeBytes = File(outPath).length(),
                    )
                )
                logState.onComplete(result.success)
                if (result.success) {
                    val outFileName = outPath.substringAfterLast('/')
                    FileUtils.scanFile(ctx, File(outPath))
                    val shootingDate = originalMediaInfo?.creationTime.orEmpty()
                    if (shootingDate.isNotEmpty()) {
                        FileUtils.applyShootingDate(outPath, shootingDate)
                    } else {
                        sourceFileTimes?.let { (creation, modified) ->
                            FileUtils.applyFileTimes(outPath, creation, modified)
                        }
                    }
                    ui.toast(ctx.getString(R.string.compress_complete, outFileName))
                } else {
                    ui.toast(ctx.getString(R.string.compress_failed, result.error))
                }
            }
        }
    }

    fun dispose() {
        scope.cancel()
    }

    private companion object {
        const val PAGE = "audio_compress"
        const val KEY_PATH = "path"
        const val KEY_POSITIONS = "positions"
    }
}
