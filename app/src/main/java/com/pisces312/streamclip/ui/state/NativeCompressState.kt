package com.pisces312.streamclip.ui.state

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SettingsManager
import com.pisces312.streamclip.videocompressor.EncoderInfo
import com.pisces312.streamclip.videocompressor.NativeCompressConfig
import com.pisces312.streamclip.videocompressor.NativeVideoCompressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** 视频压缩（原生 MediaCodec）页状态（模块级保活）。 */
@Stable
class NativeCompressState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var initialized by mutableStateOf(false)
    var encoders by mutableStateOf<List<EncoderInfo>>(emptyList())
    var encoderIndex by mutableIntStateOf(0)
    var resolutionOptions by mutableStateOf<List<String>>(emptyList())
    var resolutionIndex by mutableIntStateOf(0)
    var bitrateOptions by mutableStateOf<List<Pair<Int, String>>>(emptyList())
    var bitrateIndex by mutableIntStateOf(2)
    var frameRateOptions by mutableStateOf<List<Pair<Int, String>>>(emptyList())
    var frameRateIndex by mutableIntStateOf(0)
    var iFrameInterval by mutableIntStateOf(3)

    var videoPath by mutableStateOf<String?>(null)
    private var originalWidth: Int = 0
    private var originalHeight: Int = 0
    private var originalDurationMs: Long = 0L
    var originalInfoText by mutableStateOf<String?>(null)
    var outputInfoText by mutableStateOf<String?>(null)

    var executing by mutableStateOf(false)
    var showProgress by mutableStateOf(false)
    var progressPercent by mutableIntStateOf(0)
    var progressMessage by mutableStateOf("")

    fun init(ctx: Context, ui: LcUiState) {
        if (initialized) return
        initialized = true
        encoders = NativeVideoCompressor.listAvailableEncoders()
        if (encoders.isEmpty()) {
            ui.toast(ctx.getString(R.string.no_video_encoder))
        } else {
            val hwHevc = encoders.indexOfFirst { it.mimeType == "video/hevc" && it.isHardware }
            val anyHevc = encoders.indexOfFirst { it.mimeType == "video/hevc" }
            encoderIndex = hwHevc.coerceAtLeast(anyHevc.coerceAtLeast(0))
        }
        resolutionOptions = listOf(ctx.getString(R.string.resolution_copy))
        resolutionIndex = 0
        bitrateOptions = listOf(
            0 to ctx.getString(R.string.bitrate_auto),
            1000 to "1 Mbps",
            2000 to "2 Mbps",
            3000 to "3 Mbps",
            4000 to "4 Mbps",
            6000 to "6 Mbps",
            8000 to "8 Mbps",
        )
        bitrateIndex = 2
        frameRateOptions = listOf(
            0 to ctx.getString(R.string.cfg_original),
            24 to "24 fps",
            25 to "25 fps",
            30 to "30 fps",
            60 to "60 fps",
        )
        frameRateIndex = 0
        iFrameInterval = 3
    }

    fun handleUri(ctx: Context, ui: LcUiState, uri: Uri) {
        val path = FileUtils.getPathFromUri(ctx, uri)
        if (path == null) {
            ui.toast(ctx.getString(R.string.cannot_get_path))
            return
        }
        videoPath = path
        SettingsManager.setLastVideoDir(ctx, uri)
        outputInfoText = null
        probeVideoInfo(ctx, ui, path)
    }

    private fun probeVideoInfo(ctx: Context, ui: LcUiState, path: String) {
        scope.launch {
            val retriever = MediaMetadataRetriever()
            try {
                val data = withContext(Dispatchers.IO) {
                    retriever.setDataSource(path)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
                    val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    val frameRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
                        ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.let {
                            if (duration > 0 && it.toIntOrNull() != null) it.toInt() * 1000f / duration else 0f
                        } ?: 0f
                    listOf(w, h, duration, bitrate, rotation, frameRate)
                }
                originalWidth = data[0] as Int
                originalHeight = data[1] as Int
                originalDurationMs = data[2] as Long
                val bitrate = data[3] as Int
                val rotation = data[4] as Int
                val frameRate = data[5] as Float

                val fileSizeMB = File(path).let { f ->
                    if (f.exists()) String.format(Locale.US, "%.1f MB", f.length() / (1024.0 * 1024.0)) else "N/A"
                }
                val lines = mutableListOf<String>()
                lines.add("${ctx.getString(R.string.info_path)}: $path")
                lines.add("${ctx.getString(R.string.info_size)}: $fileSizeMB")
                lines.add(
                    "${ctx.getString(R.string.info_video)}: ${originalWidth}x${originalHeight} " +
                        "${String.format(Locale.US, "%.1f", frameRate)}fps ${bitrate / 1000}kbps"
                )
                if (rotation != 0) lines.add(ctx.getString(R.string.info_rotation_value, rotation))
                originalInfoText = lines.joinToString("\n")
                rebuildResolutionOptions(ctx)
            } catch (e: Exception) {
                ui.toast(ctx.getString(R.string.cannot_probe_video, e.message))
            } finally {
                retriever.release()
            }
        }
    }

    private fun rebuildResolutionOptions(ctx: Context) {
        if (originalWidth == 0 || originalHeight == 0) return
        val options = mutableListOf(ctx.getString(R.string.resolution_copy))
        val factors = listOf(
            1.5f to "1.5",
            2.0f to "2.0",
            2.25f to "2.25",
            3.0f to "3.0",
        )
        for ((factor, label) in factors) {
            val w = ((originalWidth / factor).toInt() / 2) * 2
            val h = ((originalHeight / factor).toInt() / 2) * 2
            options.add("${w}x${h} (${ctx.getString(R.string.scale_shrink, label)})")
        }
        resolutionOptions = options
        resolutionIndex = 0
    }

    fun execute(ctx: Context, ui: LcUiState) {
        val path = videoPath
        if (path == null) {
            ui.toast(ctx.getString(R.string.please_select_video))
            return
        }
        val encoder = encoders.getOrNull(encoderIndex)
        if (encoder == null) {
            ui.toast(ctx.getString(R.string.select_encoder))
            return
        }
        val (targetW, targetH) = if (resolutionIndex == 0) {
            0 to 0
        } else {
            val factors = listOf(1.5f, 2.0f, 2.25f, 3.0f)
            val factor = factors.getOrNull(resolutionIndex - 1) ?: 1.0f
            val w = ((originalWidth / factor).toInt() / 2) * 2
            val h = ((originalHeight / factor).toInt() / 2) * 2
            w to h
        }
        val bitrateKbps = bitrateOptions.getOrNull(bitrateIndex)?.first ?: 0
        val frameRate = frameRateOptions.getOrNull(frameRateIndex)?.first ?: 30
        val iFrame = iFrameInterval.coerceAtLeast(1)

        val config = NativeCompressConfig(
            mimeType = encoder.mimeType,
            encoderName = encoder.name,
            targetWidth = targetW,
            targetHeight = targetH,
            bitrateKbps = bitrateKbps,
            frameRate = frameRate,
            iFrameInterval = iFrame,
        )
        val sourceFile = File(path)
        val outputDir = SettingsManager.getOutputDir(ctx, sourceFile, "Compress")
        val outputName = SettingsManager.getOutputFileName(ctx, sourceFile.name, "compressed_native", "mp4")
        val outPath = File(outputDir, outputName).absolutePath

        executing = true
        showProgress = true
        progressPercent = 0
        progressMessage = ctx.getString(R.string.native_compressing)
        val activity = ctx.findActivity()
        if (SettingsManager.isKeepScreenOn(ctx)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        scope.launch {
            LogCollector.i("NativeCompress", "Starting compress: $path -> $outPath")
            LogCollector.i("NativeCompress", "Config: $config")
            val result = NativeVideoCompressor.compressVideo(path, outPath, config) { percent ->
                scope.launch {
                    progressPercent = percent.toInt()
                    progressMessage = "${percent.toInt()}%"
                }
            }
            executing = false
            showProgress = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (result.isSuccess) {
                LogCollector.i("NativeCompress", "Compress success: $outPath")
                FileUtils.scanFile(ctx, File(outPath))
                outputInfoText = buildOutputInfo(ctx, outPath)
                ui.toast(ctx.getString(R.string.compress_complete, outputName))
            } else {
                val error = result.exceptionOrNull()?.message ?: "unknown"
                LogCollector.e("NativeCompress", "Compress failed: $error", result.exceptionOrNull() ?: Exception(error))
                ui.toast(ctx.getString(R.string.compress_failed, error))
            }
        }
    }

    private suspend fun buildOutputInfo(ctx: Context, path: String): String = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            val fileSizeMB = File(path).let { f ->
                if (f.exists()) String.format(Locale.US, "%.1f MB", f.length() / (1024.0 * 1024.0)) else "N/A"
            }
            listOf(
                "${ctx.getString(R.string.info_size)}: $fileSizeMB",
                "${ctx.getString(R.string.info_video)}: ${w}x${h} ${bitrate / 1000}kbps",
            ).joinToString("\n")
        } catch (e: Exception) {
            ""
        } finally {
            retriever.release()
        }
    }

    fun dispose() {
        scope.cancel()
    }
}
