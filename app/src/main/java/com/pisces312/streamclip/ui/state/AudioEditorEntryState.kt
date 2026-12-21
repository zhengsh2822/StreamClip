package com.pisces312.streamclip.ui.state

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.ui.AudioEditorActivity
import com.pisces312.streamclip.util.SessionStore

/** 音频编辑入口页状态（解码模式选择，持久化到 SessionStore）。 */
@Stable
class AudioEditorEntryState {

    var loaded by mutableStateOf(false)
    var loadModeIndex by mutableIntStateOf(0)

    /** 入口页解码模式索引 → AudioEditorActivity 常量。 */
    val selectedLoadMode: String
        get() = when (loadModeIndex) {
            1 -> AudioEditorActivity.LOAD_MODE_B
            2 -> AudioEditorActivity.LOAD_MODE_D
            3 -> AudioEditorActivity.LOAD_MODE_A
            else -> AudioEditorActivity.LOAD_MODE_C
        }

    fun restore(ctx: Context) {
        if (loaded) return
        loaded = true
        loadModeIndex = SessionStore.int(ctx, PAGE, KEY_LOAD_MODE, 0).coerceIn(0, 3)
    }

    fun select(ctx: Context, index: Int) {
        loadModeIndex = index.coerceIn(0, 3)
        persist(ctx)
    }

    fun persist(ctx: Context) {
        SessionStore.putInt(ctx, PAGE, KEY_LOAD_MODE, loadModeIndex)
    }

    private companion object {
        const val PAGE = "audio_editor"
        const val KEY_LOAD_MODE = "load_mode"
    }
}
