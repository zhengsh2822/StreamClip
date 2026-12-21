package com.pisces312.streamclip.ui.state

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.util.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** 命令类型（对齐原 CustomCommandFragment.CommandType）。 */
enum class CustomCommandType(val displayName: String) {
    FFMPEG("FFmpeg"),
    FFPROBE("FFprobe"),
    ;

    @get:StringRes
    val hintRes: Int
        get() = if (this == FFMPEG) R.string.hint_ffmpeg else R.string.hint_ffprobe

    @get:StringRes
    val paramsRes: Int
        get() = if (this == FFMPEG) R.string.ffmpeg_params else R.string.ffprobe_params

    @get:StringRes
    val titleRes: Int
        get() = if (this == FFMPEG) R.string.ffmpeg_command_title else R.string.ffprobe_command_title

    companion object {
        fun exampleOf(index: Int): String = when (entries.getOrElse(index) { FFMPEG }) {
            FFMPEG -> "-y -i /storage/emulated/0/DCIM/Camera/VID_20260511_121703.mp4 -c:v libx264 -c:a copy /storage/emulated/0/DCIM/Camera/VID_20260511_121703_compressed_1778686459108.mp4"
            FFPROBE -> "-v quiet -print_format json -show_format -show_streams /sdcard/DCIM/Camera/video.mp4"
        }
    }
}

/** 自定义命令页状态（模块级保活：切 tab / 切组不丢失已输入命令与执行状态）。 */
@Stable
class CustomCommandState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var loaded by mutableStateOf(false)
    var typeIndex by mutableIntStateOf(0)
    var command by mutableStateOf("")
    var executing by mutableStateOf(false)
    var showProgress by mutableStateOf(false)
    var progressPercent by mutableIntStateOf(0)
    var progressMessage by mutableStateOf("")

    val type: CustomCommandType
        get() = CustomCommandType.entries.getOrElse(typeIndex.coerceIn(0, 1)) { CustomCommandType.FFMPEG }

    fun restore(ctx: Context) {
        if (loaded) return
        loaded = true
        val savedType = SessionStore.int(ctx, PAGE, KEY_TYPE, -1)
        typeIndex = if (savedType in CustomCommandType.entries.indices) savedType else 0
        val text = SessionStore.string(ctx, PAGE, KEY_TEXT).orEmpty()
        command = if (text.isNotEmpty()) text else CustomCommandType.exampleOf(typeIndex)
    }

    fun selectType(ctx: Context, index: Int) {
        typeIndex = index.coerceIn(0, CustomCommandType.entries.size - 1)
        command = CustomCommandType.exampleOf(typeIndex)
        persist(ctx)
    }

    fun persist(ctx: Context) {
        SessionStore.putString(ctx, PAGE, KEY_TEXT, command)
        SessionStore.putInt(ctx, PAGE, KEY_TYPE, typeIndex)
    }

    fun dispose() {
        scope.cancel()
    }

    private companion object {
        const val PAGE = "custom"
        const val KEY_TEXT = "text"
        const val KEY_TYPE = "type"
    }
}
