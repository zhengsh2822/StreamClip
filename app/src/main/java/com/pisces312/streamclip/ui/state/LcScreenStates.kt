package com.pisces312.streamclip.ui.state

import androidx.compose.runtime.Stable

/**
 * 各功能页状态持有者集合（Activity 作用域，由 LcAppRoot remember 保活）。
 *
 * 切换底部大类或组内 tab 时页面组合会被销毁，但状态对象仍在，
 * 因此已选素材、参数、执行进度不会丢失（等价于旧版 ViewPager offscreenPageLimit 常驻）。
 */
@Stable
class LcScreenStates {
    val customCommand by lazy { CustomCommandState() }
    val metadata by lazy { MetadataState() }
    val extract by lazy { ExtractState() }
    val audioCompress by lazy { AudioCompressState() }
    val audioEditorEntry by lazy { AudioEditorEntryState() }
    val trim by lazy { TrimState() }
    val merge by lazy { MergeState() }
    val nativeCompress by lazy { NativeCompressState() }
    val compress by lazy { CompressState() }

    fun dispose() {
        customCommand.dispose()
        metadata.dispose()
        extract.dispose()
        audioCompress.dispose()
        trim.dispose()
        merge.dispose()
        nativeCompress.dispose()
        compress.dispose()
    }
}
