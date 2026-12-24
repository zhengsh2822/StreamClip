package com.pisces312.streamclip.ui.state

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.BatchTaskItem
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.model.TaskType
import com.pisces312.streamclip.model.toTaskConfig
import com.pisces312.streamclip.service.BatchTaskService
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.BatchTaskActivity
import com.pisces312.streamclip.ui.components.LcFfmpegLogState
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4MetadataUtils
import com.pisces312.streamclip.util.Mp4RotationUtils
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.attribute.FileTime
import java.util.Locale

/** 视频压缩页状态（硬/软编码双面板、单选/批量双模式，模块级保活 + SessionStore 恢复）。 */
@Stable
class CompressState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var loaded by mutableStateOf(false)
    var isHardwareTab by mutableStateOf(true)

    // 单文件模式
    var videoPath by mutableStateOf<String?>(null)
    var singleFileName by mutableStateOf<String?>(null)
    var originalVideoInfo by mutableStateOf<MediaInfo?>(null)
    private var originalVideoProbe: Deferred<MediaInfo?>? = null
    var originalInfoText by mutableStateOf<String?>(null)
    var outputInfoText by mutableStateOf<String?>(null)
    var lastOutputPath by mutableStateOf<String?>(null)
    private var sourceFileTimes: Pair<FileTime?, FileTime?>? = null

    // 分辨率选项（单文件显示计算后分辨率，多文件显示倍率）
    var resolutionOptions by mutableStateOf<List<String>>(emptyList())
    var resolutionHwIndex by mutableIntStateOf(0)
    var resolutionSwIndex by mutableIntStateOf(0)

    // 硬编码面板
    var encoderHwIndex by mutableIntStateOf(1)
    var bitrateIndex by mutableIntStateOf(2)
    var frameRateHwIndex by mutableIntStateOf(0)
    var rotationHwIndex by mutableIntStateOf(0)
    var audioHwIndex by mutableIntStateOf(1)
    var audioBitrateHwIndex by mutableIntStateOf(3)
    var audioSampleRateHwIndex by mutableIntStateOf(0)

    // 软编码面板
    var encoderSwIndex by mutableIntStateOf(1)
    var crfValue by mutableIntStateOf(23)
    var presetSwIndex by mutableIntStateOf(5)
    var frameRateSwIndex by mutableIntStateOf(0)
    var rotationSwIndex by mutableIntStateOf(0)
    var audioSwIndex by mutableIntStateOf(1)
    var audioBitrateSwIndex by mutableIntStateOf(3)
    var audioSampleRateSwIndex by mutableIntStateOf(0)

    // 批量模式
    val batchVideoUris = mutableStateListOf<Uri>()
    private var pathResultCache: List<FileUtils.PathResult>? = null
    var batchStatusText by mutableStateOf<String?>(null)
    var batchStatusTone by mutableStateOf<StatusTone?>(null)

    // 压缩执行状态
    var isCompressing by mutableStateOf(false)
    var showProgress by mutableStateOf(false)
    var progressPercent by mutableIntStateOf(0)
    var progressMessage by mutableStateOf("")

    val showAudioOptionsHw: Boolean
        get() = audioHwIndex !in listOf(0, 1)
    val showAudioOptionsSw: Boolean
        get() = audioSwIndex !in listOf(0, 1)

    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        resolutionOptions = listOf(ctx.getString(R.string.resolution_copy))
    }

    fun restore(ctx: Context) {
        init(ctx)
        SessionStore.string(ctx, PAGE, KEY_POSITIONS)
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?.let { saved ->
                fun pick(index: Int, count: Int, current: Int): Int {
                    val pos = saved.getOrNull(index) ?: return current
                    return if (pos in 0 until count) pos else current
                }
                resolutionHwIndex = pick(3, resolutionOptions.size, resolutionHwIndex)
                encoderHwIndex = pick(0, CompressConfig.HW_ENCODERS.size, encoderHwIndex)
                bitrateIndex = pick(1, CompressConfig.BITRATES.size, bitrateIndex)
                frameRateHwIndex = pick(2, CompressConfig.FRAME_RATES.size, frameRateHwIndex)
                rotationHwIndex = pick(4, CompressConfig.ROTATIONS.size, rotationHwIndex)
                audioHwIndex = pick(5, CompressConfig.AUDIO_ENCODERS.size, audioHwIndex)
                audioBitrateHwIndex = pick(6, CompressConfig.AUDIO_BITRATES.size, audioBitrateHwIndex)
                audioSampleRateHwIndex = pick(7, CompressConfig.AUDIO_SAMPLE_RATES.size, audioSampleRateHwIndex)
                encoderSwIndex = pick(8, CompressConfig.SW_ENCODERS.size, encoderSwIndex)
                presetSwIndex = pick(9, CompressConfig.PRESETS.size, presetSwIndex)
                frameRateSwIndex = pick(10, CompressConfig.FRAME_RATES.size, frameRateSwIndex)
                resolutionSwIndex = pick(11, resolutionOptions.size, resolutionSwIndex)
                rotationSwIndex = pick(12, CompressConfig.ROTATIONS.size, rotationSwIndex)
                audioSwIndex = pick(13, CompressConfig.AUDIO_ENCODERS.size, audioSwIndex)
                audioBitrateSwIndex = pick(14, CompressConfig.AUDIO_BITRATES.size, audioBitrateSwIndex)
                audioSampleRateSwIndex = pick(15, CompressConfig.AUDIO_SAMPLE_RATES.size, audioSampleRateSwIndex)
            }
        crfValue = SessionStore.int(ctx, PAGE, KEY_CRF, 23).coerceIn(0, 51)
        SessionStore.string(ctx, PAGE, KEY_PATH)?.let { path ->
            if (File(path).exists()) applySelectedPath(ctx, path) else SessionStore.clearPage(ctx, PAGE)
        }
    }

    fun persist(ctx: Context) {
        SessionStore.putString(ctx, PAGE, KEY_PATH, videoPath)
        SessionStore.putInt(ctx, PAGE, KEY_CRF, crfValue)
        val positions = listOf(
            encoderHwIndex, bitrateIndex, frameRateHwIndex,
            resolutionHwIndex, rotationHwIndex, audioHwIndex,
            audioBitrateHwIndex, audioSampleRateHwIndex,
            encoderSwIndex, presetSwIndex, frameRateSwIndex,
            resolutionSwIndex, rotationSwIndex, audioSwIndex,
            audioBitrateSwIndex, audioSampleRateSwIndex,
        ).joinToString(",")
        SessionStore.putString(ctx, PAGE, KEY_POSITIONS, positions)
    }

    fun handleVideoSelected(ctx: Context, ui: LcUiState, uri: Uri) {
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

    fun handleExternalVideo(ctx: Context, ui: LcUiState, uri: Uri) {
        clearBatch()
        handleVideoSelected(ctx, ui, uri)
    }

    private fun clearBatch() {
        if (batchVideoUris.isNotEmpty()) {
            batchVideoUris.clear()
            pathResultCache = null
            batchStatusText = null
            batchStatusTone = null
        }
    }

    fun applySelectedPath(ctx: Context, path: String) {
        videoPath = path
        outputInfoText = null
        originalVideoInfo = null
        originalInfoText = null
        sourceFileTimes = FileUtils.readFileTimes(path)
        singleFileName = File(path).name
        val probe = scope.async(Dispatchers.IO) { FFmpegService.probeMediaInfo(path) }
        originalVideoProbe = probe
        scope.launch {
            val info = probe.await()
            if (originalVideoProbe !== probe || info == null) return@launch
            originalVideoInfo = info
            originalInfoText = buildVideoInfoText(ctx, info)
            updateResolutionOptions(ctx, info)
        }
    }

    fun updateResolutionOptions(ctx: Context, info: MediaInfo?) {
        val options = mutableListOf<String>()
        options.add(ctx.getString(R.string.resolution_copy))
        if (info != null) {
            val w = info.displayWidth
            val h = info.displayHeight
            options.addAll(CompressConfig.SCALE_FACTORS.map { sf ->
                val finalW = ((w / sf.factor) / 2).toInt() * 2
                val finalH = ((h / sf.factor) / 2).toInt() * 2
                "${finalW}×${finalH} (${ctx.getString(sf.labelRes)})"
            })
        } else {
            options.addAll(CompressConfig.SCALE_FACTORS.map { sf ->
                val percent = (100.0 / sf.factor).toInt()
                ctx.getString(R.string.scale_option_approx, ctx.getString(sf.labelRes), percent)
            })
        }
        resolutionOptions = options
        resolutionHwIndex = 0
        resolutionSwIndex = 0
    }

    fun onMultipleSelected(ctx: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        videoPath = null
        originalVideoProbe?.cancel()
        originalVideoProbe = null
        originalVideoInfo = null
        originalInfoText = null
        outputInfoText = null
        singleFileName = null
        updateResolutionOptions(ctx, null)
        rotationHwIndex = 0
        rotationSwIndex = 0
        uris.forEachIndexed { index, uri ->
            batchVideoUris.add(uri)
            if (index == 0) {
                SettingsManager.setLastVideoDir(ctx, uri)
            }
        }
        updateBatchUi(ctx)
    }

    fun removeBatchAt(ctx: Context, index: Int) {
        if (index !in batchVideoUris.indices) return
        batchVideoUris.removeAt(index)
        pathResultCache = null
        updateBatchUi(ctx)
    }

    private fun updateBatchUi(ctx: Context) {
        if (batchVideoUris.isEmpty()) {
            pathResultCache = null
            batchStatusText = null
            batchStatusTone = null
            return
        }
        val list = batchVideoUris.toList()
        scope.launch {
            val results = withContext(Dispatchers.IO) {
                list.mapNotNull { FileUtils.getPathResultFromUri(ctx, it) }
            }
            pathResultCache = results
            var directCount = 0
            var cacheCount = 0
            for (result in results) {
                if (result.isDirectRead) directCount++ else cacheCount++
            }
            val parts = mutableListOf<String>()
            if (directCount > 0) parts.add(ctx.getString(R.string.batch_direct_read, directCount))
            if (cacheCount > 0) parts.add(ctx.getString(R.string.batch_cached, cacheCount))
            batchStatusTone = if (cacheCount > 0) StatusTone.CACHE else StatusTone.DIRECT
            val fileNames = results.joinToString(", ") { File(it.path).name }
            batchStatusText = ctx.getString(
                R.string.batch_selected_count,
                list.size,
                parts.joinToString(", "),
            ) + "\n" + fileNames
        }
    }

    fun showHelpDialog(ctx: Context, ui: LcUiState, key: String) {
        val title = when (key) {
            "encoder" -> ctx.getString(R.string.cfg_encoder)
            "bitrate" -> ctx.getString(R.string.cfg_bitrate)
            "crf" -> "CRF"
            "preset" -> ctx.getString(R.string.cfg_preset)
            "framerate" -> ctx.getString(R.string.cfg_framerate)
            "resolution" -> ctx.getString(R.string.cfg_resolution)
            "audio" -> ctx.getString(R.string.cfg_audio)
            "audioBitrate" -> ctx.getString(R.string.cfg_audio_bitrate)
            "audioSampleRate" -> ctx.getString(R.string.cfg_audio_sample_rate)
            "rotation" -> ctx.getString(R.string.cfg_rotation)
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

    fun buildConfig(): CompressConfig {
        val resolutionHw = if (resolutionHwIndex == 0) "original" else {
            CompressConfig.SCALE_FACTORS.getOrNull(resolutionHwIndex - 1)?.id ?: "original"
        }
        val resolutionSw = if (resolutionSwIndex == 0) "original" else {
            CompressConfig.SCALE_FACTORS.getOrNull(resolutionSwIndex - 1)?.id ?: "original"
        }
        return if (isHardwareTab) {
            CompressConfig(
                encoder = CompressConfig.HW_ENCODERS.getOrElse(encoderHwIndex) { CompressConfig.HW_ENCODERS[0] }.first,
                bitrate = CompressConfig.BITRATES.getOrElse(bitrateIndex) { CompressConfig.BITRATES[0] }.first,
                resolution = resolutionHw,
                frameRate = CompressConfig.FRAME_RATES.getOrElse(frameRateHwIndex) { CompressConfig.FRAME_RATES[0] }.first,
                audioEncoder = CompressConfig.AUDIO_ENCODERS.getOrElse(audioHwIndex) { CompressConfig.AUDIO_ENCODERS[0] }.first,
                audioBitrate = CompressConfig.AUDIO_BITRATES.getOrElse(audioBitrateHwIndex) { CompressConfig.AUDIO_BITRATES[0] }.first,
                audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES.getOrElse(audioSampleRateHwIndex) { CompressConfig.AUDIO_SAMPLE_RATES[0] }.first,
                rotation = CompressConfig.ROTATIONS.getOrElse(rotationHwIndex) { CompressConfig.ROTATIONS[0] }.first,
                isHardware = true,
            )
        } else {
            CompressConfig(
                encoder = CompressConfig.SW_ENCODERS.getOrElse(encoderSwIndex) { CompressConfig.SW_ENCODERS[0] }.first,
                crf = crfValue,
                resolution = resolutionSw,
                preset = CompressConfig.PRESETS.getOrElse(presetSwIndex) { CompressConfig.PRESETS[0] }.first,
                frameRate = CompressConfig.FRAME_RATES.getOrElse(frameRateSwIndex) { CompressConfig.FRAME_RATES[0] }.first,
                audioEncoder = CompressConfig.AUDIO_ENCODERS.getOrElse(audioSwIndex) { CompressConfig.AUDIO_ENCODERS[0] }.first,
                audioBitrate = CompressConfig.AUDIO_BITRATES.getOrElse(audioBitrateSwIndex) { CompressConfig.AUDIO_BITRATES[0] }.first,
                audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES.getOrElse(audioSampleRateSwIndex) { CompressConfig.AUDIO_SAMPLE_RATES[0] }.first,
                rotation = CompressConfig.ROTATIONS.getOrElse(rotationSwIndex) { CompressConfig.ROTATIONS[0] }.first,
                isHardware = false,
            )
        }
    }

    fun showBatchConfirmDialog(ctx: Context, ui: LcUiState) {
        if (batchVideoUris.isEmpty()) return
        val config = buildConfig()
        val list = batchVideoUris.toList()
        scope.launch {
            val pathResults = pathResultCache ?: withContext(Dispatchers.IO) {
                list.mapNotNull { FileUtils.getPathResultFromUri(ctx, it) }
            }
            if (pathResults.isEmpty()) {
                ui.toast(ctx.getString(R.string.cannot_read_videos))
                return@launch
            }
            val message = ctx.getString(R.string.batch_confirm_message, pathResults.size) + "\n\n" +
                pathResults.joinToString("\n") { "• ${File(it.path).name}" }
            ui.alert(
                title = ctx.getString(R.string.batch_confirm_title),
                message = message,
                positive = ctx.getString(R.string.start_batch_compress),
                negative = ctx.getString(R.string.cancel),
                onPositive = {
                    val tasks = pathResults.map { pathResult ->
                        val sourceFile = File(pathResult.path)
                        val outputDir = SettingsManager.getOutputDir(ctx, sourceFile, "Compress")
                        val outputName = SettingsManager.getOutputFileName(ctx, sourceFile.name, "compressed", "mp4")
                        BatchTaskItem(
                            type = TaskType.COMPRESS,
                            inputPath = pathResult.path,
                            outputPath = File(outputDir, outputName).absolutePath,
                            config = config.toTaskConfig(),
                        )
                    }
                    BatchTaskService.start(ctx, tasks)
                    batchVideoUris.clear()
                    pathResultCache = null
                    batchStatusText = null
                    batchStatusTone = null
                    ctx.startActivity(Intent(ctx, BatchTaskActivity::class.java))
                },
            )
        }
    }

    fun executeSingle(ctx: Context, ui: LcUiState, logState: LcFfmpegLogState) {
        val path = videoPath ?: return
        if (isCompressing) return
        isCompressing = true

        val config = buildConfig()
        val sourceFile = File(path)
        val outputDir = SettingsManager.getOutputDir(ctx, sourceFile, "Compress")
        val outputName = SettingsManager.getOutputFileName(ctx, sourceFile.name, "compressed", "mp4")
        val outPath = File(outputDir, outputName).absolutePath

        showProgress = true
        progressPercent = 0
        progressMessage = ctx.getString(R.string.compressing)
        val activity = ctx.findActivity()
        val keepScreenOn = SettingsManager.isKeepScreenOn(ctx)
        if (keepScreenOn) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val probe = originalVideoProbe
        val inputFileTimes = sourceFileTimes
        val initialSource = originalVideoInfo?.takeIf { it.path == path }
        val initialCommand = initialSource?.video?.let { config.toFFmpegCommand(path, outPath, it) } ?: ""
        logState.show(initialCommand)

        val job = scope.launch(start = CoroutineStart.LAZY) {
            var success = false
            var acceptingUpdates = true
            try {
                val sourceInfo = probe?.await()
                    ?: withContext(Dispatchers.IO) { FFmpegService.probeMediaInfo(path) }
                if (sourceInfo != null && originalVideoProbe === probe) {
                    originalVideoInfo = sourceInfo
                    originalInfoText = buildVideoInfoText(ctx, sourceInfo)
                    updateResolutionOptions(ctx, sourceInfo)
                }
                val totalTimeMs = sourceInfo?.durationMs ?: -1L
                val onProgress: (FFmpegService.Progress) -> Unit = { progress ->
                    scope.launch {
                        if (!acceptingUpdates) return@launch
                        progressPercent = progress.percent.coerceAtLeast(0)
                        progressMessage = if (progress.percent >= 0) {
                            "${progress.percent}%"
                        } else {
                            ctx.getString(R.string.compressing)
                        }
                        logState.updateProgress(progress)
                    }
                }
                val onLog: (FFmpegService.LogLine) -> Unit = { line ->
                    scope.launch { if (acceptingUpdates) logState.addLog(line) }
                }
                val onCommand: (String) -> Unit = { cmd ->
                    LogCollector.d("Compress", "Command: $cmd")
                    logState.updateCommand(cmd)
                }

                var finalResult = FFmpegService.executeCompression(
                    config = config,
                    inputPath = path,
                    outputPath = outPath,
                    source = sourceInfo,
                    retryOtherErrors = false,
                    onCommand = onCommand,
                    onProgress = onProgress,
                    onLog = onLog
                )
                // 本地白名单例外：硬件编码不可用时自动降级软件编码重试一次
                if (!finalResult.success && !finalResult.isCancelled && config.isHardware &&
                    CompressConfig.isHardwareEncoderFailure(finalResult.error)
                ) {
                    LogCollector.w(
                        "Compress",
                        "Hardware encoder unavailable, falling back to software: ${finalResult.error}"
                    )
                    logState.addLog(ctx.getString(R.string.compress_fallback_sw))
                    finalResult = FFmpegService.executeCompression(
                        config = config.softwareFallback,
                        inputPath = path,
                        outputPath = outPath,
                        source = sourceInfo,
                        retryOtherErrors = false,
                        onCommand = onCommand,
                        onProgress = onProgress,
                        onLog = onLog
                    )
                }

                success = finalResult.success
                if (success) {
                    logState.updateProgress(
                        FFmpegService.Progress(
                            percent = 100,
                            processedTimeMs = totalTimeMs.coerceAtLeast(0),
                            totalTimeMs = totalTimeMs,
                            outputSizeBytes = File(outPath).length(),
                        )
                    )
                    if (config.rotation >= 0) {
                        val rotationApplied = Mp4RotationUtils.setRotation(outPath, config.rotation)
                        if (!rotationApplied) {
                            LogCollector.w("Compress", "Failed to apply rotation ${config.rotation}°")
                        }
                    } else {
                        Mp4RotationUtils.copyRotation(path, outPath)
                    }
                    if (config.copyMetadata) {
                        try {
                            val colorCopied = Mp4MetadataUtils.copyColorTag(path, outPath)
                            if (!colorCopied) {
                                LogCollector.w("Compress", "Failed to preserve colour tags")
                            }
                            val metaCopied = Mp4MetadataUtils.copyCameraMetadata(path, outPath)
                            if (!metaCopied) {
                                LogCollector.w("Compress", "Failed to preserve camera metadata")
                            }
                        } catch (e: Throwable) {
                            LogCollector.w("Compress", "Metadata transplant failed: ${e.message}")
                        }
                    }
                    lastOutputPath = outPath
                    val outFileName = outPath.substring(outPath.lastIndexOf('/') + 1)
                    FileUtils.scanFile(ctx, File(outPath))
                    val shootingDate = sourceInfo?.creationTime.orEmpty()
                    if (shootingDate.isNotEmpty()) {
                        FileUtils.applyShootingDate(outPath, shootingDate)
                    } else {
                        inputFileTimes?.let { (creation, modified) ->
                            FileUtils.applyFileTimes(outPath, creation, modified)
                        }
                    }
                    scope.launch {
                        val outputInfo = withContext(Dispatchers.IO) { FFmpegService.probeMediaInfo(outPath) }
                        if (outputInfo != null) {
                            outputInfoText = buildVideoInfoText(ctx, outputInfo)
                        }
                    }
                    ui.toast(ctx.getString(R.string.compress_complete, outFileName))
                } else if (finalResult.isCancelled) {
                    logState.addLog(ctx.getString(R.string.cancelled))
                } else {
                    ui.toast(ctx.getString(R.string.compress_failed, finalResult.error))
                }
            } catch (e: CancellationException) {
                logState.addLog(ctx.getString(R.string.cancelled))
                throw e
            } finally {
                acceptingUpdates = false
                showProgress = false
                progressPercent = 100
                if (keepScreenOn) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                logState.onComplete(success)
                isCompressing = false
            }
        }
        logState.onCancel = { job.cancel() }
        job.start()
    }

    fun buildVideoInfoText(ctx: Context, info: MediaInfo): String {
        val fileSizeMB = File(info.path).let { f ->
            if (f.exists()) String.format(Locale.US, "%.1f MB", f.length() / (1024.0 * 1024.0)) else "N/A"
        }
        val lines = mutableListOf<String>()
        lines.add("${ctx.getString(R.string.info_path)}: ${info.path}")
        lines.add("${ctx.getString(R.string.info_size)}: $fileSizeMB")
        lines.add("${ctx.getString(R.string.info_video)}: ${info.videoCodec} ${info.resolution} ${info.frameRate} ${info.videoBitrateKbps}${info.hdrTag}")
        lines.add(ctx.getString(R.string.info_rotation_value, info.rotation))
        if (info.audioCodec.isNotEmpty()) lines.add("${ctx.getString(R.string.info_audio)}: ${info.audioCodec} ${info.audioSampleRateStr} ${info.audioBitrateKbps}")
        if (info.colorSpace.isNotEmpty()) lines.add("${ctx.getString(R.string.info_color_space)}: ${info.colorSpace}")
        if (info.colorPrimaries.isNotEmpty()) lines.add("${ctx.getString(R.string.info_color_primaries)}: ${info.colorPrimaries}")
        if (info.colorTransfer.isNotEmpty()) lines.add("${ctx.getString(R.string.info_color_transfer)}: ${info.colorTransfer}")
        if (info.creationTime.isNotEmpty()) lines.add("${ctx.getString(R.string.info_creation_time)}: ${info.creationTime}")
        if (info.fileCreationTime.isNotEmpty()) lines.add("${ctx.getString(R.string.info_file_creation_time)}: ${info.fileCreationTime}")
        if (info.location.isNotEmpty()) lines.add("${ctx.getString(R.string.info_location)}: ${info.location}")
        if (info.hasEmbeddedCover) {
            lines.add("${ctx.getString(R.string.metadata_cover_section)}: ${info.coverCodec}")
        }
        info.mdtaTags.forEach { (key, value) -> lines.add("$key: $value") }
        return lines.joinToString("\n")
    }

    fun dispose() {
        scope.cancel()
    }

    private companion object {
        const val PAGE = "compress"
        const val KEY_PATH = "path"
        const val KEY_POSITIONS = "positions"
        const val KEY_CRF = "crf"
    }
}
