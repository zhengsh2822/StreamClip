package com.pisces312.streamclip.ui.app

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pisces312.streamclip.model.ModuleGroup
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.screens.audio.AudioCompressScreen
import com.pisces312.streamclip.ui.screens.audio.AudioEditorEntryScreen
import com.pisces312.streamclip.ui.screens.audio.ExtractScreen
import com.pisces312.streamclip.ui.screens.command.CustomCommandScreen
import com.pisces312.streamclip.ui.screens.metadata.MetadataScreen
import com.pisces312.streamclip.ui.screens.video.CompressScreen
import com.pisces312.streamclip.ui.screens.video.MergeScreen
import com.pisces312.streamclip.ui.screens.video.NativeCompressScreen
import com.pisces312.streamclip.ui.screens.video.TrimScreen
import com.pisces312.streamclip.ui.state.LcScreenStates
import com.pisces312.streamclip.ui.theme.LcTheme

/** 主界面组内容分发：按 group.id + tabId 分发到对应 Compose Screen。 */
@Composable
fun LcGroupContent(
    group: ModuleGroup,
    tabIndex: Int,
    onTabIndexChange: (Int) -> Unit,
    states: LcScreenStates,
    modifier: Modifier = Modifier,
) {
    val safeTab = tabIndex.coerceIn(0, (group.tabIds.size - 1).coerceAtLeast(0))
    val tabId = group.tabIds.getOrNull(safeTab).orEmpty()
    when (tabId) {
        "trim" -> TrimScreen(state = states.trim, modifier = modifier)
        "merge" -> MergeScreen(state = states.merge, modifier = modifier)
        "compress" -> CompressScreen(state = states.compress, modifier = modifier)
        "native_compress" -> NativeCompressScreen(state = states.nativeCompress, modifier = modifier)
        "custom" -> CustomCommandScreen(state = states.customCommand, modifier = modifier)
        "metadata" -> MetadataScreen(state = states.metadata, modifier = modifier)
        "extract" -> ExtractScreen(state = states.extract, modifier = modifier)
        "audio_compress" -> AudioCompressScreen(state = states.audioCompress, modifier = modifier)
        "audio_editor" -> AudioEditorEntryScreen(state = states.audioEditorEntry, modifier = modifier)
        else -> {
            // 尚未迁移的子页占位（Phase 3 逐个替换）
            val colors = LcTheme.colors
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                LcText(
                    text = stringResource(group.titleRes),
                    style = LcTheme.typography.title,
                    color = colors.inkMuted,
                )
            }
        }
    }
}
