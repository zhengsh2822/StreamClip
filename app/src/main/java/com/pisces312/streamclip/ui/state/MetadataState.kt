package com.pisces312.streamclip.ui.state

import android.content.Context
import android.net.Uri
import android.view.WindowManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.model.VideoMetadata
import com.pisces312.streamclip.service.MetadataService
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
import java.io.File

/** 元数据编辑页状态（模块级保活 + SessionStore 草稿恢复）。 */
@Stable
class MetadataState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var loaded by mutableStateOf(false)
    var videoPath by mutableStateOf<String?>(null)
    var title by mutableStateOf("")
    var artist by mutableStateOf("")
    var creationTime by mutableStateOf("")
    var location by mutableStateOf("")
    var comment by mutableStateOf("")
    var original by mutableStateOf(VideoMetadata())
    var mediaInfo by mutableStateOf<MediaInfo?>(null)
    var loading by mutableStateOf(false)
    private var pendingFormRestore = false

    val hasChanges: Boolean
        get() = currentMetadata().isDifferentFrom(original)

    fun currentMetadata(): VideoMetadata = VideoMetadata(
        title = title.trim(),
        artist = artist.trim(),
        creationTime = creationTime.trim(),
        location = location.trim(),
        comment = comment.trim(),
    )

    fun restore(ctx: Context, ui: LcUiState) {
        if (loaded) return
        loaded = true
        val path = SessionStore.string(ctx, PAGE, KEY_PATH) ?: return
        if (!File(path).exists()) {
            SessionStore.clearPage(ctx, PAGE)
            return
        }
        pendingFormRestore = true
        loadPath(ctx, ui, path)
    }

    fun onUriSelected(ctx: Context, ui: LcUiState, uri: Uri) {
        val path = FileUtils.getPathFromUri(ctx, uri)
        if (path == null) {
            ui.toast(ctx.getString(R.string.cannot_get_path))
            return
        }
        loadPath(ctx, ui, path)
    }

    fun loadPath(ctx: Context, ui: LcUiState, path: String) {
        videoPath = path
        loading = true
        scope.launch {
            val result = MetadataService.readMediaInfo(path)
            loading = false
            val info = result.data
            if (result.success && info != null) {
                mediaInfo = info
                original = info.toVideoMetadata()
                applyToFields(original)
                if (pendingFormRestore) {
                    pendingFormRestore = false
                    applySavedForm(ctx)
                }
            } else {
                ui.toast(ctx.getString(R.string.metadata_read_failed, result.error))
            }
        }
    }

    private fun applyToFields(m: VideoMetadata) {
        title = m.title
        artist = m.artist
        creationTime = m.creationTime
        location = m.location
        comment = m.comment
    }

    private fun applySavedForm(ctx: Context) {
        SessionStore.string(ctx, PAGE, KEY_TITLE)?.let { title = it }
        SessionStore.string(ctx, PAGE, KEY_ARTIST)?.let { artist = it }
        SessionStore.string(ctx, PAGE, KEY_TIME)?.let { creationTime = it }
        SessionStore.string(ctx, PAGE, KEY_LOCATION)?.let { location = it }
        SessionStore.string(ctx, PAGE, KEY_COMMENT)?.let { comment = it }
    }

    fun persist(ctx: Context) {
        SessionStore.putString(ctx, PAGE, KEY_PATH, videoPath)
        SessionStore.putString(ctx, PAGE, KEY_TITLE, title)
        SessionStore.putString(ctx, PAGE, KEY_ARTIST, artist)
        SessionStore.putString(ctx, PAGE, KEY_TIME, creationTime)
        SessionStore.putString(ctx, PAGE, KEY_LOCATION, location)
        SessionStore.putString(ctx, PAGE, KEY_COMMENT, comment)
    }

    fun resetFields() {
        applyToFields(original)
    }

    fun save(ctx: Context, ui: LcUiState) {
        val path = videoPath
        if (path == null) {
            ui.toast(ctx.getString(R.string.please_select_video))
            return
        }
        val current = currentMetadata()
        if (!current.isDifferentFrom(original)) {
            ui.toast(ctx.getString(R.string.metadata_no_changes))
            return
        }
        val outputPath = MetadataService.generateOutputPath(path)
        loading = true
        val activity = ctx.findActivity()
        if (SettingsManager.isKeepScreenOn(ctx)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        scope.launch {
            val result = MetadataService.saveMetadata(path, outputPath, current, original)
            loading = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (result.success) {
                FileUtils.scanFile(ctx, File(outputPath))
                ui.toast(ctx.getString(R.string.metadata_save_success, outputPath))
                original = current
            } else {
                ui.toast(ctx.getString(R.string.metadata_save_failed, result.error))
            }
        }
    }

    fun removeCover(ctx: Context, ui: LcUiState) {
        val path = videoPath
        val info = mediaInfo
        if (path == null || info == null || !info.hasEmbeddedCover) {
            ui.toast(ctx.getString(R.string.please_select_video))
            return
        }
        val outputPath = MetadataService.generateOutputPath(path, "_nocover")
        loading = true
        val activity = ctx.findActivity()
        if (SettingsManager.isKeepScreenOn(ctx)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        scope.launch {
            val result = MetadataService.removeCover(path, outputPath, info.coverStreamIndex)
            loading = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (result.success) {
                FileUtils.scanFile(ctx, File(outputPath))
                ui.toast(ctx.getString(R.string.metadata_remove_cover_success, outputPath))
            } else {
                ui.toast(ctx.getString(R.string.metadata_remove_cover_failed, result.error))
            }
        }
    }

    fun refreshThumbnail(ctx: Context, ui: LcUiState) {
        val path = videoPath ?: return
        FileUtils.scanFile(ctx, File(path))
        ui.toast(ctx.getString(R.string.metadata_refresh_thumbnail_done))
    }

    fun dispose() {
        scope.cancel()
    }

    private companion object {
        const val PAGE = "metadata"
        const val KEY_PATH = "path"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_TIME = "time"
        const val KEY_LOCATION = "location"
        const val KEY_COMMENT = "comment"
    }
}
