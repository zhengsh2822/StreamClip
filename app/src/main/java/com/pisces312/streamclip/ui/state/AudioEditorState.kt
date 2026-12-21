package com.pisces312.streamclip.ui.state

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import com.pisces312.streamclip.R
import com.pisces312.streamclip.audio.AudioDecoder
import com.pisces312.streamclip.audio.AudioEncoder
import com.pisces312.streamclip.audio.AudioPlayer
import com.pisces312.streamclip.audio.FFmpegWaveformLoader
import com.pisces312.streamclip.audio.FastWaveformLoader
import com.pisces312.streamclip.audio.WaveformProcessor
import com.pisces312.streamclip.audio.WaveformView
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ShortBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** 音频编辑时间格式：mm:ss.SSS。 */
fun formatAudioTime(msec: Int): String {
    val totalSec = msec / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    val ms = msec % 1000
    return String.format(Locale.US, "%02d:%02d.%03d", min, sec, ms)
}

/**
 * 音频编辑页状态与业务逻辑（对齐原 AudioEditorActivity）。
 *
 * 波形视图继续复用原生自绘 [WaveformView]（通过 AndroidView 包装），
 * 本类作为它的 WaveformListener 与唯一状态源；所有控件为 Compose。
 */
@Stable
class AudioEditorState : WaveformView.WaveformListener {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ctx: Context? = null
    private var ui: LcUiState? = null
    private var density = 1f
    private var boundaryTouchThreshold = 24f

    var waveformView: WaveformView? = null
        private set

    private var decodedAudio: AudioDecoder.DecodedAudio? = null
    private var player: AudioPlayer? = null
    private var encoder: AudioEncoder? = null
    private var audioFile: File? = null
    private var pendingExportFormat: AudioEncoder.OutputFormat? = null
    private var currentPlaybackEndMs = 0
    private var playbackGeneration = 0
    private var playbackJob: Job? = null
    private var isLoopingSelection = false
    private var touchDownPos = 0
    private var isDraggingSelection = false
    private var isAdjustingBoundary = false
    private var isPendingInsideSelection = false

    private data class UndoState(val startPos: Int, val endPos: Int, val selStart: Int, val selEnd: Int)
    private val undoStack = ArrayDeque<UndoState>()

    // ===================== UI 状态 =====================
    var loading by mutableStateOf(true)
    var loadingPercent by mutableStateOf<Int?>(null)
    var loaded by mutableStateOf(false)
    var fileInfo by mutableStateOf("")
    var statusText by mutableStateOf("")
    var exporting by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)
    var currentTimeMs by mutableStateOf(0)
    var startTimeMs by mutableStateOf(0)
    var endTimeMs by mutableStateOf(0)
    var selectionVisible by mutableStateOf(false)
    var selectionDurationMs by mutableStateOf(0)
    var selStartMs by mutableStateOf(0)
    var selEndMs by mutableStateOf(0)
    var canUndo by mutableStateOf(false)

    var startPos by mutableIntStateOf(0)
    var endPos by mutableIntStateOf(0)
    var selectionStartPx by mutableIntStateOf(0)
    var selectionEndPx by mutableIntStateOf(0)
    var cursorPos by mutableIntStateOf(0)
    var offset by mutableIntStateOf(0)

    // 导出设置
    var exportFormatIndex by mutableIntStateOf(0)
    var sampleRateIndex by mutableIntStateOf(0)
    var bitrateModeIndex by mutableIntStateOf(0) // 0 = CBR, 1 = VBR
    var bitrateValue by mutableFloatStateOf(192f)
    var fadeInSec by mutableFloatStateOf(0f)
    var fadeOutSec by mutableFloatStateOf(0f)

    // 选区操作菜单
    var segmentMenuVisible by mutableStateOf(false)
    private var segmentStartMs = 0
    private var segmentEndMs = 0
    val segmentStart: Int get() = segmentStartMs
    val segmentEnd: Int get() = segmentEndMs

    val hasValidSelection: Boolean get() = selectionStartPx < selectionEndPx
    val selectedFormat: AudioEncoder.OutputFormat
        get() = AudioEncoder.OutputFormat.entries.getOrElse(exportFormatIndex) { AudioEncoder.OutputFormat.MP3 }
    val isLosslessFormat: Boolean
        get() = selectedFormat == AudioEncoder.OutputFormat.FLAC || selectedFormat == AudioEncoder.OutputFormat.WAV
    val isVbr: Boolean get() = bitrateModeIndex == 1
    val bitrateRange: ClosedFloatingPointRange<Float>
        get() = if (isVbr) {
            when (selectedFormat) {
                AudioEncoder.OutputFormat.MP3 -> 0f..9f
                AudioEncoder.OutputFormat.M4A -> 1f..5f
                AudioEncoder.OutputFormat.OPUS -> 32f..256f
                else -> 64f..320f
            }
        } else {
            64f..320f
        }
    val bitrateStep: Float
        get() = if (isVbr) {
            when (selectedFormat) {
                AudioEncoder.OutputFormat.MP3, AudioEncoder.OutputFormat.M4A -> 1f
                AudioEncoder.OutputFormat.OPUS -> 16f
                else -> 1f
            }
        } else {
            16f
        }

    var requestDirPicker: (() -> Unit)? = null

    fun init(ctx: Context, ui: LcUiState) {
        if (this.ctx != null) return
        this.ctx = ctx
        this.ui = ui
        density = ctx.resources.displayMetrics.density
        boundaryTouchThreshold = BOUNDARY_TOUCH_DP * density
    }

    fun attachWaveform(view: WaveformView) {
        if (waveformView === view) return
        waveformView = view
        view.setListener(this)
        view.recomputeHeights(density)
    }

    fun bitrateValueText(): String {
        val c = ctx ?: return ""
        if (isVbr) {
            return when (selectedFormat) {
                AudioEncoder.OutputFormat.MP3 -> {
                    val quality = bitrateValue.toInt().coerceIn(0, 9)
                    val kbps = listOf(245, 225, 190, 175, 150, 130, 110, 95, 80, 65)[quality]
                    c.getString(R.string.audio_bitrate_approx, quality, kbps)
                }

                AudioEncoder.OutputFormat.OPUS -> "${bitrateValue.toInt()} kbps"
                else -> "${bitrateValue.toInt()}"
            }
        }
        return "${bitrateValue.toInt()} kbps"
    }

    fun resetBitrateSlider() {
        if (isVbr) {
            when (selectedFormat) {
                AudioEncoder.OutputFormat.MP3 -> bitrateValue = 4f
                AudioEncoder.OutputFormat.M4A -> bitrateValue = 3f
                AudioEncoder.OutputFormat.OPUS -> bitrateValue = 128f
                else -> bitrateValue = 192f
            }
        } else {
            bitrateValue = 192f
        }
    }

    fun selectFormat(index: Int) {
        exportFormatIndex = index.coerceIn(0, AudioEncoder.OutputFormat.entries.size - 1)
        resetBitrateSlider()
    }

    fun selectBitrateMode(index: Int) {
        bitrateModeIndex = index.coerceIn(0, 1)
        resetBitrateSlider()
    }

    fun selectSampleRate(index: Int) {
        sampleRateIndex = index.coerceIn(0, 4)
    }

    // ===================== 音频载入 =====================

    fun loadAudio(uri: Uri, loadMode: String) {
        val c = ctx ?: return
        loading = true
        loaded = false
        loadingPercent = null
        LogCollector.i(TAG, "loadAudio: uri=$uri, mode=$loadMode")
        scope.launch {
            try {
                val startTime = System.currentTimeMillis()
                when (loadMode) {
                    LOAD_MODE_B -> loadFastPreview(uri, startTime)
                    LOAD_MODE_D -> loadFFmpegWaveform(uri, startTime)
                    LOAD_MODE_A -> {
                        LogCollector.w(TAG, "loadAudio: mode A not implemented, falling back to C")
                        loadOptimizedDecode(uri, startTime)
                    }

                    else -> loadOptimizedDecode(uri, startTime)
                }
            } catch (e: Exception) {
                LogCollector.e(TAG, "loadAudio failed: ${e.javaClass.simpleName}: ${e.message}", e)
                Log.e(TAG, "Failed to load audio", e)
                val activity = c.findActivity()
                ui?.alert(
                    title = c.getString(R.string.error),
                    message = "${e.javaClass.simpleName}: ${e.message}",
                    positive = c.getString(R.string.ok),
                    onPositive = { activity?.finish() },
                    cancelable = false,
                )
            }
        }
    }

    private fun publishPercent(fraction: Double) {
        val pct = (fraction * 100).toInt()
        scope.launch { loadingPercent = pct }
    }

    private suspend fun loadOptimizedDecode(uri: Uri, startTime: Long) {
        val c = ctx ?: return
        val file = copyUriToCache(c, uri)
        audioFile = file
        loadingPercent = null

        val decoder = AudioDecoder()
        val decoded = withContext(Dispatchers.IO) {
            decoder.decodeOptimized(file.absolutePath, object : AudioDecoder.ProgressListener {
                override fun onProgress(fraction: Double): Boolean {
                    publishPercent(fraction)
                    return true
                }
            })
        }
        decodedAudio = decoded
        val decodeMs = System.currentTimeMillis() - startTime
        LogCollector.i(TAG, "loadOptimizedDecode: decoded in ${decodeMs}ms, samples=${decoded.numSamples}, rate=${decoded.sampleRate}, ch=${decoded.channels}")

        val waveform = withContext(Dispatchers.Default) {
            WaveformProcessor.process(decoded.samples, decoded.channels, decoded.numSamples)
        }
        LogCollector.i(TAG, "loadOptimizedDecode: waveform frames=${waveform.numFrames}")

        decoded.samples.rewind()
        player = AudioPlayer(decoded)
        waveformView?.setData(waveform, decoded.sampleRate)
        waveformView?.recomputeHeights(density)
        resetToFullSelection()

        val durationMs = (decoded.numSamples.toDouble() / decoded.sampleRate * 1000).toInt()
        val channelsStr = if (decoded.channels == 1) c.getString(R.string.ae_mono) else c.getString(R.string.ae_stereo)
        fileInfo = "${file.absolutePath}  |  ${formatAudioTime(durationMs)}  |  ${decoded.sampleRate}Hz  |  $channelsStr  |  ${decoded.avgBitrateKbps}kbps  |  [C] ${decodeMs}ms"

        loadingPercent = null
        loading = false
        loaded = true
        LogCollector.i(TAG, "loadOptimizedDecode: success in ${System.currentTimeMillis() - startTime}ms total")
    }

    private suspend fun loadFastPreview(uri: Uri, startTime: Long) {
        val c = ctx ?: return
        val file = copyUriToCache(c, uri)
        audioFile = file
        loadingPercent = null

        val previewLoader = FastWaveformLoader()
        val previewResult = withContext(Dispatchers.IO) {
            previewLoader.loadPreview(file.absolutePath, object : FastWaveformLoader.ProgressListener {
                override fun onProgress(fraction: Double) {
                    publishPercent(fraction)
                }
            })
        }
        val previewMs = System.currentTimeMillis() - startTime
        LogCollector.i(TAG, "loadFastPreview: preview waveform in ${previewMs}ms, frames=${previewResult.numFrames}")

        val waveform = WaveformProcessor.processFromGains(
            previewResult.frameGains,
            previewResult.sampleRate,
            previewResult.channels,
            previewResult.durationMs,
        )
        waveformView?.setData(waveform, previewResult.sampleRate)
        waveformView?.recomputeHeights(density)
        resetToFullSelection()
        val durationMs = previewResult.durationMs
        val channelsStr = if (previewResult.channels == 1) c.getString(R.string.ae_mono) else c.getString(R.string.ae_stereo)
        fileInfo = "${file.absolutePath}  |  ${formatAudioTime(durationMs)}  |  ${previewResult.sampleRate}Hz  |  $channelsStr  |  [B] ${previewMs}ms"
        loading = false
        loaded = true
        updateDisplay()

        withContext(Dispatchers.IO) {
            val decoder = AudioDecoder()
            val decoded = decoder.decodeOptimized(file.absolutePath, null)
            decodedAudio = decoded
            decoded.samples.rewind()
            withContext(Dispatchers.Main) {
                player = AudioPlayer(decoded)
                loadingPercent = null
                LogCollector.i(TAG, "loadFastPreview: background decode done in ${System.currentTimeMillis() - startTime}ms total")
            }
        }
    }

    private suspend fun loadFFmpegWaveform(uri: Uri, startTime: Long) {
        val c = ctx ?: return
        val file = copyUriToCache(c, uri)
        audioFile = file
        loadingPercent = null

        val ffmpegLoader = FFmpegWaveformLoader()
        val result = withContext(Dispatchers.IO) {
            ffmpegLoader.loadWaveform(file.absolutePath)
        }
        val ffmpegMs = System.currentTimeMillis() - startTime
        LogCollector.i(TAG, "loadFFmpegWaveform: waveform in ${ffmpegMs}ms, frames=${result.frameGains.size}")
        if (!result.success) {
            throw RuntimeException("FFmpeg waveform failed: ${result.errorMessage}")
        }

        val waveform = WaveformProcessor.processFromGains(
            result.frameGains,
            result.sampleRate,
            result.channels,
            result.durationMs,
        )
        waveformView?.setData(waveform, result.sampleRate)
        waveformView?.recomputeHeights(density)
        resetToFullSelection()
        val durationMs = result.durationMs
        val channelsStr = if (result.channels == 1) c.getString(R.string.ae_mono) else c.getString(R.string.ae_stereo)
        fileInfo = "${file.absolutePath}  |  ${formatAudioTime(durationMs)}  |  ${result.sampleRate}Hz  |  $channelsStr  |  [D] ${ffmpegMs}ms"

        withContext(Dispatchers.IO) {
            val decoder = AudioDecoder()
            val decoded = decoder.decodeOptimized(file.absolutePath, null)
            decodedAudio = decoded
            decoded.samples.rewind()
            withContext(Dispatchers.Main) {
                player = AudioPlayer(decoded)
                loadingPercent = null
                loading = false
                loaded = true
                updateDisplay()
                LogCollector.i(TAG, "loadFFmpegWaveform: background decode done in ${System.currentTimeMillis() - startTime}ms total")
            }
        }
    }

    private fun resetToFullSelection() {
        val view = waveformView
        startPos = 0
        endPos = view?.maxPos() ?: 0
        offset = 0
        selectionStartPx = 0
        selectionEndPx = endPos
        cursorPos = 0
        currentPlaybackEndMs = 0
        view?.setSelection(selectionStartPx, selectionEndPx)
        view?.setPlayback(0)
        updateEditActionsState()
        updateDisplay()
    }

    private fun copyUriToCache(c: Context, uri: Uri): File {
        val direct = FileUtils.getPathResultFromUri(c, uri)
        if (direct != null && File(direct.path).exists()) {
            val directFile = File(direct.path)
            LogCollector.i(TAG, "copyUriToCache: direct read ${directFile.absolutePath}, size=${directFile.length()}")
            return directFile
        }
        val docName = DocumentFile.fromSingleUri(c, uri)?.name
        val fileName = docName ?: "audio_${System.currentTimeMillis()}"
        LogCollector.i(TAG, "copyUriToCache: fallback copy uri=$uri, docName=$docName, fileName=$fileName")
        val cacheFile = File(c.cacheDir, fileName)
        c.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(cacheFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Cannot open input stream for $uri")
        LogCollector.i(TAG, "copyUriToCache: cached ${cacheFile.absolutePath}, size=${cacheFile.length()}")
        return cacheFile
    }

    // ===================== 播放控制 =====================

    fun togglePlay() {
        if (isPlaying) pausePlayback() else startPlayback()
    }

    private fun startPlayback() {
        val c = ctx ?: return
        val p = player
        if (p == null) {
            ui?.toast(c.getString(R.string.decoding_wait))
            return
        }
        val view = waveformView ?: return
        val startMs = if (hasValidSelection) {
            view.pixelsToMillisecs(selectionStartPx)
        } else {
            view.pixelsToMillisecs(cursorPos)
        }
        val endMs = if (hasValidSelection) {
            view.pixelsToMillisecs(selectionEndPx)
        } else {
            view.pixelsToMillisecs(endPos)
        }
        p.setLooping(false)
        isLoopingSelection = false
        p.setPlaybackRange(startMs, endMs)
        currentPlaybackEndMs = endMs
        p.start()
        isPlaying = true
        val cursorPx = if (hasValidSelection) selectionStartPx else cursorPos
        cursorPos = cursorPx
        view.setPlayback(cursorPx)
        view.invalidate()
        currentTimeMs = startMs
        startPoller()
    }

    fun pausePlayback() {
        player?.pause()
        isPlaying = false
        playbackJob?.cancel()
        playbackJob = null
    }

    private fun startPoller() {
        playbackJob?.cancel()
        val gen = ++playbackGeneration
        playbackJob = scope.launch {
            while (isActive && isPlaying && gen == playbackGeneration) {
                val p = player ?: break
                val ms = p.getCurrentPosition()
                if (currentPlaybackEndMs > 0 && ms >= currentPlaybackEndMs - 5) {
                    onPlaybackComplete()
                    break
                }
                val view = waveformView ?: break
                val pos = view.millisecsToPixels(ms)
                cursorPos = pos
                view.setPlayback(pos)
                view.invalidate()
                currentTimeMs = ms
                delay(50)
            }
        }
    }

    private fun onPlaybackComplete() {
        if (!isPlaying) return
        isPlaying = false
        playbackGeneration++
        playbackJob?.cancel()
        playbackJob = null
        isLoopingSelection = false
        player?.setLooping(false)
        player?.stop()
        val newCursor = if (hasValidSelection) selectionStartPx else 0
        cursorPos = newCursor
        val view = waveformView
        view?.setPlayback(newCursor)
        view?.invalidate()
        currentTimeMs = view?.pixelsToMillisecs(newCursor) ?: 0
    }

    fun rewind() {
        val view = waveformView ?: return
        player?.seekTo(0)
        cursorPos = 0
        currentPlaybackEndMs = if (hasValidSelection) {
            view.pixelsToMillisecs(selectionEndPx)
        } else {
            view.pixelsToMillisecs(endPos)
        }
        view.setPlayback(0)
        view.invalidate()
        currentTimeMs = 0
    }

    fun fastForward() {
        val view = waveformView ?: return
        val targetEndPx = if (hasValidSelection) selectionEndPx else endPos
        val endMs = view.pixelsToMillisecs(targetEndPx)
        player?.seekTo(endMs)
        cursorPos = targetEndPx
        currentPlaybackEndMs = endMs
        view.setPlayback(targetEndPx)
        view.invalidate()
        currentTimeMs = endMs
    }

    fun zoomIn() {
        waveformView?.zoomIn()
    }

    fun zoomOut() {
        waveformView?.zoomOut()
    }

    fun fitToScreen() {
        val view = waveformView ?: return
        while (view.canZoomOut()) {
            view.zoomOut()
        }
        offset = 0
        updateDisplay()
    }

    // ===================== 选区编辑 =====================

    fun selectAll() {
        val view = waveformView ?: return
        selectionStartPx = 0
        selectionEndPx = endPos
        cursorPos = 0
        view.setSelection(selectionStartPx, selectionEndPx)
        view.setPlayback(0)
        view.invalidate()
        currentTimeMs = 0
        updateEditActionsState()
        updateDisplay()
    }

    fun deleteSelected() {
        if (!hasValidSelection) return
        val view = waveformView ?: return
        performDeleteSelected(
            view.pixelsToMillisecs(selectionStartPx),
            view.pixelsToMillisecs(selectionEndPx),
        )
    }

    fun keepOnlySelected() {
        if (!hasValidSelection) return
        val view = waveformView ?: return
        performKeepOnly(
            view.pixelsToMillisecs(selectionStartPx),
            view.pixelsToMillisecs(selectionEndPx),
        )
    }

    fun performUndo() {
        val c = ctx ?: return
        if (undoStack.isEmpty()) {
            ui?.toast(c.getString(R.string.ae_nothing_to_undo))
            return
        }
        val state = undoStack.removeLast()
        startPos = state.startPos
        endPos = state.endPos
        selectionStartPx = state.selStart
        selectionEndPx = state.selEnd
        val view = waveformView
        if (!hasValidSelection) {
            view?.clearSelection()
            stopLoopPlayback()
        } else {
            view?.setSelection(selectionStartPx, selectionEndPx)
        }
        updateEditActionsState()
        updateDisplay()
        ui?.toast(c.getString(R.string.ae_undone))
    }

    private fun clearSelectionState() {
        selectionStartPx = 0
        selectionEndPx = 0
    }

    private fun updateEditActionsState() {
        canUndo = undoStack.isNotEmpty()
    }

    private fun pushUndo() {
        undoStack.addLast(UndoState(startPos, endPos, selectionStartPx, selectionEndPx))
        if (undoStack.size > 20) undoStack.removeFirst()
        updateEditActionsState()
    }

    private fun splicePcm(delStartMs: Int, delEndMs: Int, keepBefore: Boolean) {
        LogCollector.i(TAG, "splicePcm: del=${delStartMs}-${delEndMs}ms, keepBefore=$keepBefore")
        val decoded = decodedAudio ?: return
        val c = ctx ?: return
        val sr = decoded.sampleRate
        val ch = decoded.channels
        val delStartSample = (delStartMs / 1000f * sr).toInt().coerceIn(0, decoded.numSamples)
        val delEndSample = (delEndMs / 1000f * sr).toInt().coerceIn(0, decoded.numSamples)
        LogCollector.i(TAG, "splicePcm: samples $delStartSample-$delEndSample of ${decoded.numSamples}")
        if (delStartSample >= delEndSample) return

        val beforeCount = delStartSample
        val afterCount = decoded.numSamples - delEndSample
        val newNumSamples = if (keepBefore) beforeCount else afterCount
        if (newNumSamples <= 0) {
            ui?.toast(c.getString(R.string.ae_delete_all_warning))
            return
        }

        val newBuf = ShortArray(newNumSamples * ch)
        decoded.samples.rewind()
        if (keepBefore) {
            for (i in 0 until beforeCount * ch) {
                if (decoded.samples.remaining() > 0) newBuf[i] = decoded.samples.get()
            }
        } else {
            decoded.samples.position(delEndSample * ch)
            for (i in 0 until afterCount * ch) {
                if (decoded.samples.remaining() > 0) newBuf[i] = decoded.samples.get()
            }
        }

        val newShortBuf = ShortBuffer.wrap(newBuf)
        val newDecoded = AudioDecoder.DecodedAudio(
            samples = newShortBuf,
            sampleRate = sr,
            channels = ch,
            numSamples = newNumSamples,
            avgBitrateKbps = decoded.avgBitrateKbps,
            fileType = decoded.fileType,
            fileSize = decoded.fileSize,
        )
        decodedAudio = newDecoded

        newShortBuf.rewind()
        val waveform = WaveformProcessor.process(newShortBuf, ch, newNumSamples)
        newShortBuf.rewind()

        player?.release()
        player = AudioPlayer(newDecoded)

        val view = waveformView
        view?.setData(waveform, sr)
        view?.recomputeHeights(density)
        startPos = 0
        endPos = view?.maxPos() ?: 0
        offset = 0
        selectionStartPx = 0
        selectionEndPx = endPos
        cursorPos = 0
        currentPlaybackEndMs = 0
        updateEditActionsState()
        view?.setSelection(selectionStartPx, selectionEndPx)
        view?.setPlayback(0)
        stopLoopPlayback()
        updateDisplay()
    }

    private fun performDeleteSelected(delStartMs: Int, delEndMs: Int) {
        val c = ctx ?: return
        val view = waveformView ?: return
        val currentStartMs = view.pixelsToMillisecs(startPos)
        val currentEndMs = view.pixelsToMillisecs(endPos)
        if (delStartMs <= currentStartMs && delEndMs >= currentEndMs) {
            ui?.toast(c.getString(R.string.ae_delete_all_warning))
            return
        }
        pushUndo()
        if (delStartMs <= currentStartMs) {
            startPos = view.millisecsToPixels(delEndMs)
            clearSelectionState()
            updateEditActionsState()
            view.clearSelection()
            stopLoopPlayback()
            updateDisplay()
        } else if (delEndMs >= currentEndMs) {
            endPos = view.millisecsToPixels(delStartMs)
            clearSelectionState()
            updateEditActionsState()
            view.clearSelection()
            stopLoopPlayback()
            updateDisplay()
        } else {
            splicePcm(delStartMs, delEndMs, keepBefore = true)
        }
        ui?.toast(c.getString(R.string.ae_deleted_selected))
    }

    private fun performKeepOnly(keepStartMs: Int, keepEndMs: Int) {
        val c = ctx ?: return
        val view = waveformView ?: return
        val currentStartMs = view.pixelsToMillisecs(startPos)
        val currentEndMs = view.pixelsToMillisecs(endPos)
        if (keepStartMs <= currentStartMs && keepEndMs >= currentEndMs) {
            return
        }
        pushUndo()
        if (keepStartMs <= currentStartMs) {
            endPos = view.millisecsToPixels(keepEndMs)
            clearSelectionState()
            updateEditActionsState()
            view.clearSelection()
            stopLoopPlayback()
            updateDisplay()
        } else if (keepEndMs >= currentEndMs) {
            startPos = view.millisecsToPixels(keepStartMs)
            clearSelectionState()
            updateEditActionsState()
            view.clearSelection()
            stopLoopPlayback()
            updateDisplay()
        } else {
            splicePcm(keepEndMs, currentEndMs, keepBefore = true)
            startPos = view.millisecsToPixels(keepStartMs - currentStartMs)
            updateDisplay()
        }
        ui?.toast(c.getString(R.string.ae_deleted_others))
    }

    fun confirmSegmentDeleteSelected() {
        segmentMenuVisible = false
        performDeleteSelected(segmentStartMs, segmentEndMs)
    }

    fun confirmSegmentKeepOnly() {
        segmentMenuVisible = false
        performKeepOnly(segmentStartMs, segmentEndMs)
    }

    fun closeSegmentMenu() {
        segmentMenuVisible = false
    }

    private fun startLoopPlayback() {
        val p = player ?: return
        val view = waveformView ?: return
        val startMs = view.pixelsToMillisecs(selectionStartPx)
        val endMs = view.pixelsToMillisecs(selectionEndPx)
        p.setLooping(true)
        p.setPlaybackRange(startMs, endMs)
        if (!isPlaying) {
            p.start()
            isPlaying = true
            startPoller()
        }
        isLoopingSelection = true
    }

    private fun stopLoopPlayback() {
        isLoopingSelection = false
        player?.setLooping(false)
        if (isPlaying) {
            pausePlayback()
        }
    }

    private fun updateDisplay() {
        val view = waveformView ?: return
        view.setParameters(startPos, endPos, offset)
        view.invalidate()
        startTimeMs = view.pixelsToMillisecs(startPos)
        val decoded = decodedAudio
        if (decoded != null && decoded.sampleRate > 0) {
            endTimeMs = (decoded.numSamples.toDouble() / decoded.sampleRate * 1000).toInt()
        } else {
            endTimeMs = view.pixelsToMillisecs(endPos)
        }
        val showSelection = hasValidSelection ||
            (isDraggingSelection && abs(selectionEndPx - selectionStartPx) > 5) ||
            (isAdjustingBoundary && hasValidSelection)
        selectionVisible = showSelection
        if (showSelection) {
            val lo = minOf(selectionStartPx, selectionEndPx)
            val hi = maxOf(selectionStartPx, selectionEndPx)
            val loMs = view.pixelsToMillisecs(lo)
            val hiMs = view.pixelsToMillisecs(hi)
            selectionDurationMs = (hiMs - loMs).coerceAtLeast(0)
            selStartMs = loMs
            selEndMs = hiMs
        }
        canUndo = undoStack.isNotEmpty()
    }

    // ===================== WaveformListener =====================

    override fun waveformTouchStart(x: Float) {
        val c = ctx ?: return
        if (isPlaying) {
            ui?.toast(c.getString(R.string.ae_pause_first))
            return
        }
        val view = waveformView ?: return
        val pos = view.getOffset() + x.toInt()
        touchDownPos = pos
        if (hasValidSelection) {
            val distToStart = abs(pos - selectionStartPx)
            val distToEnd = abs(pos - selectionEndPx)
            when {
                distToStart < boundaryTouchThreshold && distToStart <= distToEnd -> {
                    isAdjustingBoundary = true
                    selectionStartPx = pos.coerceIn(0, selectionEndPx - 1)
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }

                distToEnd < boundaryTouchThreshold -> {
                    isAdjustingBoundary = true
                    selectionEndPx = pos.coerceIn(selectionStartPx + 1, view.maxPos())
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }

                pos in selectionStartPx..selectionEndPx -> {
                    isPendingInsideSelection = true
                    isDraggingSelection = false
                    isAdjustingBoundary = false
                }

                else -> {
                    clearSelectionState()
                    updateEditActionsState()
                    view.clearSelection()
                    isDraggingSelection = true
                    selectionStartPx = pos
                    selectionEndPx = pos
                    view.setSelection(selectionStartPx, selectionEndPx)
                }
            }
        } else {
            isDraggingSelection = true
            selectionStartPx = pos
            selectionEndPx = pos
            view.setSelection(selectionStartPx, selectionEndPx)
        }
        updateDisplay()
    }

    override fun waveformTouchMove(x: Float) {
        if (isPlaying) return
        val view = waveformView ?: return
        val pos = view.getOffset() + x.toInt()
        if (isPendingInsideSelection && abs(pos - touchDownPos) > boundaryTouchThreshold) {
            isPendingInsideSelection = false
            clearSelectionState()
            updateEditActionsState()
            view.clearSelection()
            isDraggingSelection = true
            selectionStartPx = touchDownPos
            selectionEndPx = touchDownPos
        }
        if (isAdjustingBoundary) {
            if (abs(pos - selectionStartPx) < abs(pos - selectionEndPx)) {
                selectionStartPx = pos.coerceIn(0, selectionEndPx - 1)
            } else {
                selectionEndPx = pos.coerceIn(selectionStartPx + 1, view.maxPos())
            }
        } else if (isDraggingSelection) {
            if (pos >= touchDownPos) {
                selectionStartPx = touchDownPos
                selectionEndPx = pos.coerceIn(0, view.maxPos())
            } else {
                selectionStartPx = pos.coerceIn(0, view.maxPos())
                selectionEndPx = touchDownPos
            }
        }
        view.setSelection(selectionStartPx, selectionEndPx)
        if (isDraggingSelection) {
            cursorPos = minOf(selectionStartPx, selectionEndPx)
            view.setPlayback(cursorPos)
        }
        updateDisplay()
    }

    override fun waveformTouchEnd() {
        if (isPlaying) return
        val view = waveformView ?: return
        if (isAdjustingBoundary) {
            isAdjustingBoundary = false
        } else if (isPendingInsideSelection) {
            isPendingInsideSelection = false
            cursorPos = touchDownPos
            val tapMs = view.pixelsToMillisecs(cursorPos)
            player?.seekTo(tapMs)
            currentPlaybackEndMs = if (hasValidSelection) {
                view.pixelsToMillisecs(selectionEndPx)
            } else {
                view.pixelsToMillisecs(endPos)
            }
            view.setPlayback(cursorPos)
            view.invalidate()
            currentTimeMs = tapMs
        } else if (isDraggingSelection) {
            isDraggingSelection = false
            val distance = abs(selectionEndPx - selectionStartPx)
            if (distance > 5) {
                updateEditActionsState()
                if (selectionEndPx < selectionStartPx) {
                    val tmp = selectionStartPx
                    selectionStartPx = selectionEndPx
                    selectionEndPx = tmp
                }
                cursorPos = selectionStartPx
                view.setPlayback(cursorPos)
                view.invalidate()
                currentTimeMs = view.pixelsToMillisecs(cursorPos)
            } else {
                if (hasValidSelection && touchDownPos in selectionStartPx..selectionEndPx) {
                    return
                }
                clearSelectionState()
                updateEditActionsState()
                view.clearSelection()
                if (isPlaying) {
                    pausePlayback()
                }
                cursorPos = selectionStartPx
                val tapMs = view.pixelsToMillisecs(cursorPos)
                player?.seekTo(tapMs)
                currentPlaybackEndMs = if (hasValidSelection) {
                    view.pixelsToMillisecs(selectionEndPx)
                } else {
                    view.pixelsToMillisecs(endPos)
                }
                view.setPlayback(cursorPos)
                view.invalidate()
                currentTimeMs = tapMs
            }
            updateDisplay()
        }
    }

    override fun waveformLongPress(pos: Int) {
        if (!hasValidSelection || pos !in selectionStartPx..selectionEndPx) {
            return
        }
        val view = waveformView ?: return
        segmentStartMs = view.pixelsToMillisecs(selectionStartPx)
        segmentEndMs = view.pixelsToMillisecs(selectionEndPx)
        segmentMenuVisible = true
    }

    override fun waveformFling(vx: Float) {
        val view = waveformView ?: return
        offset = view.getOffset() - (vx / 3).toInt()
        if (offset + view.measuredWidth > view.maxPos()) {
            offset = view.maxPos() - view.measuredWidth
        }
        if (offset < 0) offset = 0
        updateDisplay()
    }

    override fun waveformDraw() {
        val view = waveformView ?: return
        offset = view.getOffset()
        if (!isPlaying) {
            val pos = if (cursorPos >= 0) cursorPos else offset
            currentTimeMs = view.pixelsToMillisecs(pos)
        }
    }

    override fun waveformZoomIn() {
        waveformView?.zoomIn()
    }

    override fun waveformZoomOut() {
        waveformView?.zoomOut()
    }

    // ===================== 导出 =====================

    fun requestExport() {
        val c = ctx ?: return
        val format = selectedFormat
        val prefs = c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val lastDirStr = prefs.getString(KEY_LAST_EXPORT_DIR, null)
        if (lastDirStr != null) {
            val dirUri = Uri.parse(lastDirStr)
            try {
                val docFile = DocumentFile.fromTreeUri(c, dirUri)
                if (docFile != null && docFile.exists()) {
                    performExport(dirUri, format)
                    return
                }
            } catch (_: Exception) {
                // URI 失效，走目录选择
            }
        }
        pendingExportFormat = format
        requestDirPicker?.invoke()
    }

    fun onExportDirPicked(treeUri: Uri?) {
        val c = ctx ?: return
        if (treeUri != null) {
            try {
                c.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
            }
            c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_LAST_EXPORT_DIR, treeUri.toString()).apply()
            val format = pendingExportFormat ?: return
            performExport(treeUri, format)
        }
        pendingExportFormat = null
    }

    private fun performExport(dirUri: Uri, format: AudioEncoder.OutputFormat) {
        val c = ctx ?: return
        val decoded = decodedAudio ?: return
        val view = waveformView ?: return
        val startMs = if (hasValidSelection) {
            view.pixelsToMillisecs(selectionStartPx)
        } else {
            view.pixelsToMillisecs(startPos)
        }
        val endMs = if (hasValidSelection) {
            view.pixelsToMillisecs(selectionEndPx)
        } else {
            view.pixelsToMillisecs(endPos)
        }
        LogCollector.i(TAG, "performExport: format=${format.displayName}, range=${startMs}-${endMs}ms, samples=${decoded.numSamples}")
        val fadeIn = fadeInSec
        val fadeOut = fadeOutSec
        val baseName = audioFile?.nameWithoutExtension ?: "audio"
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date())
        val outputFileName = "${baseName}_${timestamp}.${format.extension}"
        val dir = DocumentFile.fromTreeUri(c, dirUri)
        val outputFile = dir?.createFile(format.mimeType, outputFileName)
        if (outputFile == null) {
            ui?.toast(c.getString(R.string.ae_cannot_create_file, outputFileName))
            return
        }
        val tempOutput = File(c.cacheDir, "export_temp_${timestamp}.${format.extension}")

        exporting = true
        statusText = c.getString(R.string.ae_exporting, format.displayName)

        scope.launch {
            try {
                val enc = AudioEncoder()
                encoder = enc
                val targetSampleRate = when (sampleRateIndex) {
                    1 -> 44100
                    2 -> 48000
                    3 -> 22050
                    4 -> 16000
                    else -> 0
                }
                val isLossless = format == AudioEncoder.OutputFormat.FLAC || format == AudioEncoder.OutputFormat.WAV
                val isVbrNow = bitrateModeIndex == 1
                val sliderValue = bitrateValue.toInt()
                val bitrateBps: Int
                val vbrQuality: Int
                if (isVbrNow) {
                    if (format == AudioEncoder.OutputFormat.OPUS) {
                        bitrateBps = sliderValue * 1000
                        vbrQuality = sliderValue
                    } else {
                        bitrateBps = 192000
                        vbrQuality = sliderValue
                    }
                } else {
                    bitrateBps = sliderValue * 1000
                    vbrQuality = 4
                }
                val config = AudioEncoder.EncodeConfig(
                    format = format,
                    bitrate = bitrateBps,
                    vbrQuality = vbrQuality,
                    bitrateMode = if (isLossless) {
                        AudioEncoder.BitrateMode.CBR
                    } else if (isVbrNow) {
                        AudioEncoder.BitrateMode.VBR
                    } else {
                        AudioEncoder.BitrateMode.CBR
                    },
                    sampleRate = targetSampleRate,
                    fadeInSec = fadeIn,
                    fadeOutSec = fadeOut,
                )
                val result = withContext(Dispatchers.IO) {
                    decoded.samples.rewind()
                    enc.encode(
                        samples = decoded.samples,
                        sampleRate = decoded.sampleRate,
                        channels = decoded.channels,
                        numSamples = decoded.numSamples,
                        startTimeSec = startMs / 1000f,
                        endTimeSec = endMs / 1000f,
                        outputPath = tempOutput.absolutePath,
                        config = config,
                    )
                }
                if (result.success) {
                    c.contentResolver.openOutputStream(outputFile.uri)?.use { out ->
                        tempOutput.inputStream().use { it.copyTo(out) }
                    }
                    tempOutput.delete()
                    LogCollector.i(TAG, "performExport: success -> $outputFileName (${result.durationMs}ms)")
                    val fullPath = resolveExportPath(dirUri, outputFileName)
                    statusText = c.getString(R.string.ae_saved, fullPath)
                    ui?.toast(c.getString(R.string.ae_saved, fullPath))
                } else {
                    tempOutput.delete()
                    outputFile.delete()
                    LogCollector.e(TAG, "performExport: FFmpeg failed: ${result.errorMessage}")
                    statusText = result.errorMessage.orEmpty()
                    ui?.toast(c.getString(R.string.ae_export_failed))
                }
            } catch (e: Exception) {
                LogCollector.e(TAG, "performExport exception: ${e.javaClass.simpleName}: ${e.message}", e)
                tempOutput.delete()
                outputFile.delete()
                val msg = e.message ?: ""
                statusText = c.getString(R.string.ae_export_error, msg)
                ui?.toast(c.getString(R.string.ae_export_error, msg))
            } finally {
                exporting = false
            }
        }
    }

    private fun resolveExportPath(dirUri: Uri, fileName: String): String {
        val path = dirUri.path ?: return fileName
        val treePart = path.removePrefix("/tree/").replace(":", "/")
        val storagePath = if (treePart.startsWith("primary/")) {
            "/storage/emulated/0/${treePart.removePrefix("primary/")}"
        } else {
            "/storage/$treePart"
        }
        return "$storagePath/$fileName"
    }

    fun dispose() {
        playbackJob?.cancel()
        player?.release()
        player = null
        scope.cancel()
        val c = ctx
        audioFile?.let {
            if (c != null && it.exists() && it.absolutePath.contains(c.cacheDir.absolutePath)) {
                it.delete()
            }
        }
    }

    companion object {
        private const val TAG = "AudioEditor"
        const val EXTRA_AUDIO_URI = "audio_uri"
        const val EXTRA_MODE = "mode"
        const val EXTRA_LOAD_MODE = "load_mode"
        const val MODE_EDIT = "edit"
        const val MODE_RECORD = "record"
        const val LOAD_MODE_A = "a"
        const val LOAD_MODE_B = "b"
        const val LOAD_MODE_C = "c"
        const val LOAD_MODE_D = "d"
        private const val PREF_NAME = "audio_editor_prefs"
        private const val KEY_LAST_EXPORT_DIR = "last_export_dir"
        private const val BOUNDARY_TOUCH_DP = 24
        val SAMPLE_RATE_LABELS = listOf("Original", "44100 Hz", "48000 Hz", "22050 Hz", "16000 Hz")
    }
}
