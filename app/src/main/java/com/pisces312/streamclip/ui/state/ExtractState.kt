package com.pisces312.streamclip.ui.state

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 状态行色调（直读绿 / 缓存琥珀 / 输出蓝）。 */
enum class StatusTone { DIRECT, CACHE, OUTPUT }

/** 提取音频页状态（模块级保活 + SessionStore 恢复）。 */
@Stable
class ExtractState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var loaded by mutableStateOf(false)
    var selectedUri by mutableStateOf<Uri?>(null)
    var fileName by mutableStateOf("")
    var formatIndex by mutableIntStateOf(0)
    var mediaInfo by mutableStateOf<MediaInfo?>(null)
    var audioInfoText by mutableStateOf<String?>(null)
    var statusTone by mutableStateOf<StatusTone?>(null)
    var statusArg by mutableStateOf("")
    var executing by mutableStateOf(false)

    val format: String get() = FORMATS[formatIndex.coerceIn(0, FORMATS.lastIndex)]
    val hasSelection: Boolean get() = selectedUri != null
    val lossless: Boolean
        get() {
            val codec = mediaInfo?.audio?.codec ?: return false
            return matchesFormat(codec, format)
        }

    fun restore(ctx: Context) {
        if (loaded) return
        loaded = true
        SessionStore.string(ctx, PAGE, KEY_FORMAT)?.let { fmt ->
            val idx = FORMATS.indexOf(fmt)
            if (idx >= 0) formatIndex = idx
        }
        val saved = SessionStore.string(ctx, PAGE, KEY_URI) ?: return
        val uri = Uri.parse(saved)
        if (!SessionStore.isUriReadable(ctx, uri)) {
            SessionStore.clearPage(ctx, PAGE)
            return
        }
        applySelection(ctx, uri)
    }

    fun handleUri(ctx: Context, uri: Uri) {
        selectedUri = uri
        SettingsManager.setLastVideoDir(ctx, uri)
        SessionStore.takeUriPermission(ctx, uri)
        applySelection(ctx, uri)
        persist(ctx)
    }

    fun applySelection(ctx: Context, uri: Uri) {
        selectedUri = uri
        fileName = queryFileName(ctx, uri)
        scope.launch {
            val pathResult = withContext(Dispatchers.IO) {
                FileUtils.getPathResultFromUri(ctx, uri)
            } ?: return@launch
            if (pathResult.isDirectRead) {
                statusTone = StatusTone.DIRECT
                statusArg = pathResult.path
            } else {
                statusTone = StatusTone.CACHE
                statusArg = File(pathResult.path).name
            }
            val info = withContext(Dispatchers.IO) {
                FFmpegService.probeMediaInfo(pathResult.path)
            }
            if (info != null) {
                mediaInfo = info
                val audio = info.audio
                if (audio != null) {
                    audioInfoText = "${audio.codec} · ${info.audioSampleRate}Hz · ${audio.channelLayout}"
                }
            }
        }
    }

    fun persist(ctx: Context) {
        SessionStore.putString(ctx, PAGE, KEY_FORMAT, format)
        selectedUri?.let { SessionStore.putString(ctx, PAGE, KEY_URI, it.toString()) }
    }

    fun selectFormat(index: Int) {
        formatIndex = index.coerceIn(0, FORMATS.lastIndex)
    }

    fun execute(ctx: Context, ui: LcUiState) {
        val uri = selectedUri
        if (uri == null) {
            ui.toast(ctx.getString(R.string.please_select_video))
            return
        }
        executing = true
        val activity = ctx.findActivity()
        if (SettingsManager.isKeepScreenOn(ctx)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        scope.launch {
            val pathResult = withContext(Dispatchers.IO) {
                FileUtils.getPathResultFromUri(ctx, uri)
            }
            if (pathResult == null) {
                executing = false
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                ui.toast(ctx.getString(R.string.cannot_read_file))
                return@launch
            }
            val inputPath = pathResult.path
            val sourceFile = File(inputPath)
            val sourceCodec = mediaInfo?.audio?.codec.orEmpty()
            val directCopy = matchesFormat(sourceCodec, format)
            val extension = if (directCopy) {
                mediaInfo?.audioExtension ?: format.lowercase()
            } else {
                format.lowercase()
            }
            val ffmpegFormat = if (directCopy) null else format
            val outputDir = SettingsManager.getOutputDir(ctx, sourceFile, "Extract")
            val outputName = SettingsManager.getOutputFileName(ctx, sourceFile.name, "audio", extension)
            val outputFile = File(outputDir, outputName)

            val result = FFmpegService.extractAudio(ctx, inputPath, outputFile.absolutePath, ffmpegFormat)
            executing = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (result.success) {
                FileUtils.scanFile(ctx, outputFile)
                statusTone = StatusTone.OUTPUT
                statusArg = outputFile.absolutePath
                ui.toast(ctx.getString(R.string.extract_complete, outputFile.name))
            } else {
                ui.toast(ctx.getString(R.string.failed, result.error))
            }
        }
    }

    fun dispose() {
        scope.cancel()
    }

    private fun queryFileName(ctx: Context, uri: Uri): String {
        var name = "Unknown"
        ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index) ?: name
            }
        }
        return name
    }

    private fun matchesFormat(codec: String, format: String): Boolean {
        val c = codec.lowercase()
        return when (format) {
            "AAC" -> c.contains("aac")
            "MP3" -> c.contains("mp3")
            "FLAC" -> c.contains("flac")
            "WAV" -> c.startsWith("pcm")
            else -> false
        }
    }

    companion object {
        val FORMATS = listOf("AAC", "MP3", "FLAC", "WAV")
        private const val PAGE = "extract"
        private const val KEY_URI = "uri"
        private const val KEY_FORMAT = "format"
    }
}
