package com.pisces312.streamclip.ui.screens.audioeditor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.audio.AudioEncoder
import com.pisces312.streamclip.audio.WaveformView
import com.pisces312.streamclip.ui.app.LocalLcPagePadding
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcChip
import com.pisces312.streamclip.ui.components.LcDivider
import com.pisces312.streamclip.ui.components.LcFloatSlider
import com.pisces312.streamclip.ui.components.LcGhostButton
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcIconButton
import com.pisces312.streamclip.ui.components.LcInset
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSheetFrame
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.AudioEditorState
import com.pisces312.streamclip.ui.state.formatAudioTime
import com.pisces312.streamclip.ui.theme.LcTheme

/** 音频编辑页（Compose 版，波形复用 AndroidView 包装的 WaveformView）。 */
@Composable
fun AudioEditorScreen(
    state: AudioEditorState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val page = LocalLcPagePadding.current

    val pickDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        state.onExportDirPicked(treeUri)
    }
    LaunchedEffect(Unit) {
        state.requestDirPicker = { pickDir.launch(null) }
    }
    DisposableEffect(Unit) {
        onDispose { state.requestDirPicker = null }
    }

    val formatLabels = AudioEncoder.OutputFormat.entries.map { "${it.displayName} (.${it.extension})" }
    val sampleRateLabels = listOf(
        stringResource(R.string.cfg_original),
        "44100 Hz",
        "48000 Hz",
        "22050 Hz",
        "16000 Hz",
    )
    val bitrateModeLabels = listOf(
        stringResource(R.string.ae_cbr),
        stringResource(R.string.ae_vbr),
    )

    fun showPicker(titleText: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        ui.picker(
            title = context.getString(R.string.compress_pick_title, titleText),
            options = options,
            selectedIndex = selected,
            onPick = onPick,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 内容层始终组合，保证 WaveformView 在载入期间已挂载
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = page.top + 4.dp,
                    bottom = page.bottom + 16.dp,
                ),
        ) {
            LcText(
                text = state.fileInfo,
                style = typography.caption,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // 波形卡片
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                contentPadding = PaddingValues(12.dp),
            ) {
                LcInset(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                    AndroidView(
                        factory = { ctx ->
                            WaveformView(ctx).also { view -> state.attachWaveform(view) }
                        },
                        update = { view -> state.attachWaveform(view) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcGhostButton(text = stringResource(R.string.ae_zoom_in), onClick = { state.zoomIn() })
                    Spacer(Modifier.width(8.dp))
                    LcGhostButton(text = stringResource(R.string.ae_zoom_out), onClick = { state.zoomOut() })
                    Spacer(Modifier.width(8.dp))
                    LcGhostButton(text = stringResource(R.string.ae_fit), onClick = { state.fitToScreen() })
                }
                if (state.selectionVisible) {
                    LcText(
                        text = "⏱ ${formatAudioTime(state.selectionDurationMs)}",
                        style = typography.caption,
                        color = colors.inkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    ) {
                        LcText(formatAudioTime(state.selStartMs), style = typography.caption, color = colors.inkMuted)
                        LcText(" → ", style = typography.caption, color = colors.inkMuted)
                        LcText(formatAudioTime(state.selEndMs), style = typography.caption, color = colors.inkMuted)
                    }
                }
            }

            // 播放控制卡片
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcText(
                        text = formatAudioTime(state.startTimeMs),
                        style = typography.caption,
                        color = colors.inkMuted,
                        modifier = Modifier.weight(1f),
                    )
                    LcText(
                        text = formatAudioTime(state.currentTimeMs),
                        style = typography.body.copy(fontFeatureSettings = "tnum"),
                        color = colors.blue,
                    )
                    LcText(
                        text = formatAudioTime(state.endTimeMs),
                        style = typography.caption,
                        color = colors.inkMuted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaybackIconButton(
                        iconRes = R.drawable.ic_rewind,
                        tint = colors.inkPrimary,
                        size = 44.dp,
                        iconSize = 24.dp,
                        onClick = { state.rewind() },
                    )
                    Spacer(Modifier.width(16.dp))
                    LcIconButton(
                        iconRes = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                        contentDescription = null,
                        onClick = { state.togglePlay() },
                        size = 52.dp,
                        iconSize = 28.dp,
                        tint = colors.blue,
                    )
                    Spacer(Modifier.width(16.dp))
                    PlaybackIconButton(
                        iconRes = R.drawable.ic_ffwd,
                        tint = colors.inkPrimary,
                        size = 44.dp,
                        iconSize = 24.dp,
                        onClick = { state.fastForward() },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcGhostButton(text = stringResource(R.string.ae_select_all), onClick = { state.selectAll() })
                    Spacer(Modifier.width(6.dp))
                    LcGhostButton(
                        text = stringResource(R.string.ae_delete_selected),
                        onClick = { state.deleteSelected() },
                        enabled = state.hasValidSelection,
                    )
                    Spacer(Modifier.width(6.dp))
                    LcGhostButton(
                        text = stringResource(R.string.ae_delete_others),
                        onClick = { state.keepOnlySelected() },
                        enabled = state.hasValidSelection,
                    )
                    Spacer(Modifier.width(6.dp))
                    LcGhostButton(
                        text = stringResource(R.string.ae_undo),
                        onClick = { state.performUndo() },
                        enabled = state.canUndo,
                    )
                }
            }

            // 导出设置卡片
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LcParamRow(
                        label = stringResource(R.string.ae_export_label),
                        value = formatLabels.getOrElse(state.exportFormatIndex) { formatLabels[0] },
                        enabled = !state.exporting,
                        onClick = {
                            showPicker(
                                context.getString(R.string.ae_export_label),
                                formatLabels,
                                state.exportFormatIndex,
                            ) { state.selectFormat(it) }
                        },
                    )
                    LcDivider()
                    LcParamRow(
                        label = stringResource(R.string.ae_sample_rate),
                        value = sampleRateLabels.getOrElse(state.sampleRateIndex) { sampleRateLabels[0] },
                        enabled = !state.exporting,
                        onClick = {
                            showPicker(
                                context.getString(R.string.ae_sample_rate),
                                sampleRateLabels,
                                state.sampleRateIndex,
                            ) { state.selectSampleRate(it) }
                        },
                    )
                    if (!state.isLosslessFormat) {
                        LcDivider()
                        LcParamRow(
                            label = stringResource(R.string.ae_bitrate_mode),
                            value = bitrateModeLabels.getOrElse(state.bitrateModeIndex) { bitrateModeLabels[0] },
                            enabled = !state.exporting,
                            onClick = {
                                showPicker(
                                    context.getString(R.string.ae_bitrate_mode),
                                    bitrateModeLabels,
                                    state.bitrateModeIndex,
                                ) { state.selectBitrateMode(it) }
                            },
                        )
                        LcDivider()
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LcText(
                                    text = stringResource(
                                        if (state.isVbr) R.string.ae_quality else R.string.ae_bitrate
                                    ),
                                    style = typography.section,
                                    color = colors.inkPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                LcChip(text = state.bitrateValueText())
                            }
                            Spacer(Modifier.height(4.dp))
                            LcFloatSlider(
                                value = state.bitrateValue,
                                range = state.bitrateRange,
                                step = state.bitrateStep,
                                onValueChange = { state.bitrateValue = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 淡入淡出卡片
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcText(
                        text = stringResource(R.string.ae_fade_in),
                        style = typography.section,
                        color = colors.inkPrimary,
                    )
                    LcFloatSlider(
                        value = state.fadeInSec,
                        range = 0f..5f,
                        step = 0.1f,
                        onValueChange = { state.fadeInSec = it },
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcText(
                        text = stringResource(R.string.ae_fade_out),
                        style = typography.section,
                        color = colors.inkPrimary,
                    )
                    LcFloatSlider(
                        value = state.fadeOutSec,
                        range = 0f..5f,
                        step = 0.1f,
                        onValueChange = { state.fadeOutSec = it },
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
            }

            // 主 CTA
            Spacer(Modifier.height(16.dp))
            LcPrimaryButton(
                text = stringResource(
                    if (state.selectionVisible) R.string.ae_export_selection else R.string.ae_export_label
                ),
                onClick = { state.requestExport() },
                enabled = !state.exporting,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.exporting) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    color = colors.blue,
                    trackColor = colors.switchOff,
                )
            }
            if (state.statusText.isNotEmpty()) {
                LcText(
                    text = state.statusText,
                    style = typography.caption,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }

        // 载入遮罩
        if (state.loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = page.top, bottom = page.bottom)
                    .then(
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = colors.blue)
                    LcText(
                        text = stringResource(R.string.ae_decoding),
                        style = typography.section,
                        color = colors.inkPrimary,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    state.loadingPercent?.let { pct ->
                        LcText(
                            text = "$pct%",
                            style = typography.caption,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }

    if (state.segmentMenuVisible) {
        LcSheetFrame(
            open = true,
            onRequestClose = { state.closeSegmentMenu() },
            onHidden = {},
            cancelable = true,
        ) {
            LcText(
                text = context.getString(
                    R.string.ae_selection_info,
                    formatAudioTime(state.segmentStart),
                    formatAudioTime(state.segmentEnd),
                    formatAudioTime((state.segmentEnd - state.segmentStart).coerceAtLeast(0)),
                ),
                style = typography.caption,
                color = colors.inkMuted,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            LcParamRow(
                label = stringResource(R.string.ae_delete_selected),
                showChevron = false,
                onClick = { state.confirmSegmentDeleteSelected() },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.ae_delete_others),
                showChevron = false,
                onClick = { state.confirmSegmentKeepOnly() },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cancel),
                showChevron = false,
                onClick = { state.closeSegmentMenu() },
            )
        }
    }
}

@Composable
private fun PlaybackIconButton(
    iconRes: Int,
    tint: Color,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(size)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LcIcon(res = iconRes, tint = tint, size = iconSize)
    }
}
