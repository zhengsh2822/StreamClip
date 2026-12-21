package com.pisces312.streamclip.ui.state

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.pisces312.streamclip.R
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.util.FileOpener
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

/** 无损截取页状态（模块级保活 + ExoPlayer 预览 + SessionStore 区间恢复）。 */
@UnstableApi
@Stable
class TrimState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var loaded by mutableStateOf(false)
    var selectedUri by mutableStateOf<Uri?>(null)
    var fileName by mutableStateOf("")
    var durationMs by mutableLongStateOf(0L)
    var durationSec by mutableIntStateOf(0)
    var startSec by mutableIntStateOf(0)
    var endSec by mutableIntStateOf(0)
    var isPlaying by mutableStateOf(false)
    var statusTone by mutableStateOf<StatusTone?>(null)
    var statusArg by mutableStateOf("")
    var executing by mutableStateOf(false)

    private var sourceFileTimes: Pair<java.nio.file.attribute.FileTime?, java.nio.file.attribute.FileTime?>? = null
    private var pendingRange: Pair<Int, Int>? = null
    private var player: ExoPlayer? = null

    val currentPlayer: ExoPlayer? get() = player

    fun restore(ctx: Context) {
        if (loaded) return
        loaded = true
        val saved = SessionStore.string(ctx, PAGE, KEY_URI) ?: return
        val uri = Uri.parse(saved)
        if (!SessionStore.isUriReadable(ctx, uri)) {
            SessionStore.clearPage(ctx, PAGE)
            return
        }
        pendingRange = SessionStore.int(ctx, PAGE, KEY_START, -1)
            .takeIf { it >= 0 }
            ?.let { s -> s to SessionStore.int(ctx, PAGE, KEY_END, s) }
        loadVideo(ctx, uri)
        updateInputStatus(ctx, uri)
    }

    fun handleUri(ctx: Context, uri: Uri) {
        selectedUri = uri
        SettingsManager.setLastVideoDir(ctx, uri)
        SessionStore.takeUriPermission(ctx, uri)
        loadVideo(ctx, uri)
        updateInputStatus(ctx, uri)
        persist(ctx)
    }

    fun persist(ctx: Context) {
        val uri = selectedUri ?: return
        SessionStore.putString(ctx, PAGE, KEY_URI, uri.toString())
        SessionStore.putInt(ctx, PAGE, KEY_START, startSec)
        SessionStore.putInt(ctx, PAGE, KEY_END, endSec)
    }

    private fun updateInputStatus(ctx: Context, uri: Uri) {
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
            sourceFileTimes = FileUtils.readFileTimes(pathResult.path)
        }
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private fun loadVideo(ctx: Context, uri: Uri) {
        releasePlayer()
        durationMs = 0L
        durationSec = 0
        startSec = 0
        endSec = 0
        isPlaying = false

        val p = ExoPlayer.Builder(ctx).build()
        player = p
        p.setMediaItem(MediaItem.fromUri(uri))
        p.prepare()
        p.playWhenReady = false
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && durationMs == 0L) {
                    durationMs = p.duration
                    val durSec = (p.duration / 1000).toInt()
                    durationSec = durSec
                    startSec = 0
                    endSec = durSec
                    pendingRange?.let { (s, e) ->
                        pendingRange = null
                        startSec = s.coerceIn(0, durSec)
                        endSec = e.coerceIn(startSec, durSec)
                    }
                    updateClippingRange(uri)
                }
            }

            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                isPlaying = isPlayingNow
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    if (p.currentPosition >= endSec * 1000L) {
                        p.seekTo(startSec * 1000L)
                        if (p.playWhenReady) {
                            p.play()
                        }
                    }
                }
            }
        })
        fileName = queryFileName(ctx, uri)
    }

    private fun updateClippingRange(uri: Uri) {
        val clippingConfig = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startSec * 1000L)
            .setEndPositionMs(endSec * 1000L)
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(clippingConfig)
            .build()
        player?.setMediaItem(mediaItem)
        player?.prepare()
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekTo(sec: Int) {
        player?.seekTo(sec * 1000L)
    }

    fun onRangeChanged(start: Int, end: Int, fromUser: Boolean, draggingEnd: Boolean) {
        startSec = start
        endSec = end
        if (fromUser) {
            player?.seekTo((if (draggingEnd) endSec else startSec) * 1000L)
        }
    }

    fun applyTimeInput(isStart: Boolean, sec: Int) {
        if (isStart) {
            startSec = sec.coerceAtMost((endSec - 1).coerceAtLeast(0))
        } else {
            endSec = sec.coerceAtLeast(startSec + 1).coerceAtMost(durationSec.coerceAtLeast(startSec + 1))
        }
        player?.seekTo(startSec * 1000L)
    }

    fun execute(ctx: Context, ui: LcUiState) {
        val uri = selectedUri
        if (uri == null) {
            ui.toast(ctx.getString(R.string.please_select_video))
            return
        }
        if (endSec - startSec < 1) {
            ui.toast(ctx.getString(R.string.trim_duration_at_least_1s))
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
            val outputDir = SettingsManager.getOutputDir(ctx, sourceFile, "Trim")
            val outputName = SettingsManager.getOutputFileName(ctx, sourceFile.name, "trimmed", "mp4")
            val outputFile = File(outputDir, outputName)

            val result = FFmpegService.trimVideo(
                ctx,
                inputPath,
                outputFile.absolutePath,
                startSec.toDouble(),
                (endSec - startSec).toDouble(),
            )
            executing = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (result.success) {
                FileUtils.scanFile(ctx, outputFile)
                sourceFileTimes?.let { (creation, modified) ->
                    FileUtils.applyFileTimes(outputFile.absolutePath, creation, modified)
                }
                statusTone = StatusTone.OUTPUT
                statusArg = outputFile.absolutePath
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
                val errorMsg = result.error ?: ctx.getString(R.string.trim_unknown_error)
                android.util.Log.e("TrimScreen", "Trim failed: $errorMsg")
                ui.toast(ctx.getString(R.string.failed, errorMsg))
            }
        }
    }

    fun dispose() {
        releasePlayer()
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

    private companion object {
        const val PAGE = "trim"
        const val KEY_URI = "uri"
        const val KEY_START = "start"
        const val KEY_END = "end"
    }
}
