package com.pisces312.streamclip.ui.screens.audio

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.AudioEditorActivity
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.AudioEditorEntryState
import com.pisces312.streamclip.ui.theme.LcTheme

/** 音频编辑入口页（Compose 版，对齐原 AudioEditorFragment）。 */
@Composable
fun AudioEditorEntryScreen(
    state: AudioEditorEntryState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current

    LaunchedEffect(Unit) { state.restore(context) }
    LcPersistOnPause { state.persist(context) }

    val loadModes = listOf(
        context.getString(R.string.ae_load_mode_c),
        context.getString(R.string.ae_load_mode_b),
        context.getString(R.string.ae_load_mode_d),
        context.getString(R.string.ae_load_mode_a),
    )
    val latestLoadMode = rememberUpdatedState(state.selectedLoadMode)

    val pickAudioFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val intent = Intent(context, AudioEditorActivity::class.java).apply {
                putExtra(AudioEditorActivity.EXTRA_AUDIO_URI, uri.toString())
                putExtra(AudioEditorActivity.EXTRA_MODE, AudioEditorActivity.MODE_EDIT)
                putExtra(AudioEditorActivity.EXTRA_LOAD_MODE, latestLoadMode.value)
            }
            context.startActivity(intent)
        }
    }

    LcScreenScroll(modifier = modifier) {
        // 引导卡
        LcCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(LcTheme.shapes.pill)
                        .background(colors.card)
                        .border(1.dp, colors.border, LcTheme.shapes.pill)
                        .padding(14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LcIcon(res = R.drawable.ic_audio_wave, tint = colors.sky, size = 28.dp)
                }
                LcText(
                    text = stringResource(R.string.title_audio_editor),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.padding(top = 14.dp),
                )
                LcText(
                    text = stringResource(R.string.audio_editor_subtitle),
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // 解码模式参数行
        LcCard(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            LcParamRow(
                label = stringResource(R.string.ae_load_mode_label),
                value = loadModes[state.loadModeIndex.coerceIn(0, loadModes.lastIndex)],
                hint = stringResource(R.string.ae_load_mode_hint),
                onClick = {
                    val label = context.getString(R.string.ae_load_mode_label)
                    ui.picker(
                        title = context.getString(R.string.compress_pick_title, label),
                        options = loadModes,
                        selectedIndex = state.loadModeIndex,
                    ) { index -> state.select(context, index) }
                },
            )
        }

        LcPrimaryButton(
            text = stringResource(R.string.ae_select_audio),
            onClick = { pickAudioFile.launch("audio/*") },
            iconRes = R.drawable.ic_audio,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        LcSecondaryButton(
            text = stringResource(R.string.ae_record),
            onClick = { ui.toast(context.getString(R.string.ae_recording_dev)) },
            iconRes = R.drawable.ic_mic,
            contentColor = colors.blue,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
    }
}
