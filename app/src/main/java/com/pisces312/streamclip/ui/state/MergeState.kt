package com.pisces312.streamclip.ui.state

import android.content.Context
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileOpener
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 无损合并页状态（模块级保活；合并队列不持久化，对齐旧版语义）。 */
@Stable
class MergeState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val videoUris = mutableStateListOf<Uri>()
    var executing by mutableStateOf(false)
    var statusText by mutableStateOf<String?>(null)
    var statusTone by mutableStateOf<StatusTone?>(null)

    fun addUris(ctx: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        uris.forEachIndexed { index, uri ->
            videoUris.add(uri)
            if (index == 0) {
                SettingsManager.setLastVideoDir(ctx, uri)
            }
        }
        updateInputStatus(ctx)
    }

    fun removeAt(ctx: Context, index: Int) {
        if (index !in videoUris.indices) return
        videoUris.removeAt(index)
        updateInputStatus(ctx)
    }

    private fun updateInputStatus(ctx: Context) {
        if (videoUris.isEmpty()) {
            statusText = null
            statusTone = null
            return
        }
        val snapshot = videoUris.toList()
        scope.launch {
            var directCount = 0
            var cacheCount = 0
            for (uri in snapshot) {
                val result = withContext(Dispatchers.IO) { FileUtils.getPathResultFromUri(ctx, uri) }
                if (result != null) {
                    if (result.isDirectRead) directCount++ else cacheCount++
                }
            }
            val parts = mutableListOf<String>()
            if (directCount > 0) parts.add("${ctx.getString(R.string.merge_direct_read)}: $directCount")
            if (cacheCount > 0) parts.add("${ctx.getString(R.string.merge_cached)}: $cacheCount")
            if (cacheCount > 0) {
                statusText = "⚠️ ${parts.joinToString(", ")}"
                statusTone = StatusTone.CACHE
            } else {
                statusText = "✅ ${parts.joinToString(", ")}"
                statusTone = StatusTone.DIRECT
            }
        }
    }

    fun execute(ctx: Context, ui: LcUiState) {
        if (videoUris.size < 2) {
            ui.toast(ctx.getString(R.string.select_at_least_2))
            return
        }
        executing = true
        val activity = ctx.findActivity()
        if (SettingsManager.isKeepScreenOn(ctx)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val snapshot = videoUris.toList()
        scope.launch {
            val paths = mutableListOf<String>()
            for (uri in snapshot) {
                val pathResult = withContext(Dispatchers.IO) { FileUtils.getPathResultFromUri(ctx, uri) }
                if (pathResult != null) {
                    paths.add(pathResult.path)
                } else {
                    executing = false
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    ui.toast(ctx.getString(R.string.cannot_read_video))
                    return@launch
                }
            }

            val mediaInfos = mutableListOf<MediaInfo>()
            for (path in paths) {
                val info = withContext(Dispatchers.IO) { FFmpegService.probeMediaInfo(path) }
                if (info == null) {
                    executing = false
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    ui.toast(ctx.getString(R.string.cannot_probe_video, File(path).name))
                    return@launch
                }
                mediaInfos.add(info)
            }

            val firstInfo = mediaInfos[0]
            val incompatibleFiles = mutableListOf<Pair<String, List<Pair<String, String>>>>()
            for (i in 1 until mediaInfos.size) {
                val info = mediaInfos[i]
                if (!firstInfo.isCompatibleWith(info)) {
                    incompatibleFiles.add(File(info.path).name to firstInfo.getIncompatibleFields(info))
                }
            }
            if (incompatibleFiles.isNotEmpty()) {
                executing = false
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                showIncompatibleDialog(ctx, ui, firstInfo, incompatibleFiles)
                return@launch
            }

            val firstSourceFile = File(paths[0])
            val outputDir = SettingsManager.getOutputDir(ctx, firstSourceFile, "Merge")
            val outputName = SettingsManager.getOutputFileName(ctx, firstSourceFile.name, "merged", "mp4")
            val outputFile = File(outputDir, outputName)

            val result = FFmpegService.mergeVideos(ctx, paths, outputFile.absolutePath)
            executing = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (result.success) {
                FileUtils.scanFile(ctx, outputFile)
                statusText = ctx.getString(R.string.status_output, outputFile.absolutePath)
                statusTone = StatusTone.OUTPUT
                ui.result(
                    title = ctx.getString(R.string.result_dialog_title),
                    fileName = outputFile.name,
                    filePath = outputFile.absolutePath,
                    closeLabel = ctx.getString(R.string.close),
                    actions = listOf(
                        ctx.getString(R.string.open_video) to {
                            if (!FileOpener.openFile(ctx, outputFile.absolutePath, "video/*")) {
                                ui.toast(ctx.getString(R.string.cannot_open_file))
                            }
                        },
                        ctx.getString(R.string.open_location) to {
                            FileOpener.reveal(ctx, outputFile.absolutePath) { ui.toast(it) }
                        },
                        ctx.getString(R.string.copy_path) to {
                            FileOpener.copyPath(ctx, outputFile.absolutePath)
                            ui.toast(ctx.getString(R.string.copied_to_clipboard))
                        },
                        ctx.getString(R.string.share) to {
                            if (!FileOpener.share(
                                    ctx,
                                    outputFile.absolutePath,
                                    "video/*",
                                    ctx.getString(R.string.share),
                                )
                            ) {
                                ui.toast(ctx.getString(R.string.cannot_open_file))
                            }
                        },
                    ),
                )
            } else {
                val errorMsg = when (result.error) {
                    "MERGE_NEED_2" -> ctx.getString(R.string.merge_need_2)
                    else -> result.error ?: ctx.getString(R.string.trim_unknown_error)
                }
                ui.toast(ctx.getString(R.string.failed, errorMsg))
            }
        }
    }

    private fun getFieldName(ctx: Context, key: String): String = when (key) {
        "resolution" -> ctx.getString(R.string.diff_resolution)
        "videoCodec" -> ctx.getString(R.string.diff_video_codec)
        "audioCodec" -> ctx.getString(R.string.diff_audio_codec)
        "frameRate" -> ctx.getString(R.string.diff_framerate)
        "pixelFormat" -> ctx.getString(R.string.diff_pixel_format)
        "rotation" -> ctx.getString(R.string.diff_rotation)
        else -> key
    }

    private fun showIncompatibleDialog(
        ctx: Context,
        ui: LcUiState,
        firstInfo: MediaInfo,
        incompatibleFiles: List<Pair<String, List<Pair<String, String>>>>,
    ) {
        val message = buildString {
            appendLine(ctx.getString(R.string.merge_incompatible))
            appendLine()
            appendLine("${ctx.getString(R.string.merge_ref_video)}: ${File(firstInfo.path).name}")
            appendLine("  ${ctx.getString(R.string.diff_resolution)}: ${firstInfo.resolution}")
            appendLine("  ${ctx.getString(R.string.diff_video_codec)}: ${firstInfo.videoCodec}")
            appendLine("  ${ctx.getString(R.string.diff_audio_codec)}: ${firstInfo.audioCodec}")
            appendLine("  ${ctx.getString(R.string.diff_framerate)}: ${firstInfo.frameRate}")
            appendLine("  ${ctx.getString(R.string.diff_pixel_format)}: ${firstInfo.pixelFormat}")
            appendLine("  ${ctx.getString(R.string.diff_rotation)}: ${firstInfo.rotation}°")
            appendLine()
            appendLine("${ctx.getString(R.string.merge_incompatible_videos)}:")
            for ((fileName, fields) in incompatibleFiles) {
                appendLine("  $fileName")
                appendLine("    ${fields.joinToString(", ") { getFieldName(ctx, it.first) + ": " + it.second }}")
            }
        }
        ui.alert(
            title = ctx.getString(R.string.incompatible_params),
            message = message,
            positive = ctx.getString(R.string.ok),
        )
    }

    fun dispose() {
        scope.cancel()
    }
}
