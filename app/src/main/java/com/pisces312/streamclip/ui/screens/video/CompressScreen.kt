package com.pisces312.streamclip.ui.screens.video

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcBadge
import com.pisces312.streamclip.ui.components.LcBadgeTone
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcChip
import com.pisces312.streamclip.ui.components.LcDivider
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcInset
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcProgressBar
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcSegmented
import com.pisces312.streamclip.ui.components.LcSlider
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcFfmpegLog
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.CompressState
import com.pisces312.streamclip.ui.state.StatusTone
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.FileOpener
import com.pisces312.streamclip.util.SettingsManager

/** 视频压缩页（Compose 版，对齐原 CompressFragment）。 */
@Composable
fun CompressScreen(
    state: CompressState,
    modifier: Modifier = Modifier,
    externalUri: Uri? = null,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val logState = LocalLcFfmpegLog.current

    LaunchedEffect(externalUri) {
        if (externalUri != null) {
            state.init(context)
            state.handleExternalVideo(context, ui, externalUri)
        } else {
            state.restore(context)
        }
    }
    LcPersistOnPause { state.persist(context) }

    val pickSingle = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> state.handleVideoSelected(context, ui, uri) }
        }
    }
    val pickMultiple = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val clip = data?.clipData
            val uris = mutableListOf<Uri>()
            if (clip != null) {
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            } else {
                data?.data?.let { uris.add(it) }
            }
            state.onMultipleSelected(context, uris)
        }
    }
    fun openPicker(multiple: Boolean) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            if (multiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                SettingsManager.getLastVideoDir(context)?.let { uri ->
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
                }
            }
        }
        if (multiple) pickMultiple.launch(intent) else pickSingle.launch(intent)
    }

    LcScreenScroll(modifier = modifier) {
        // 顶部双列选择卡
        Row(modifier = Modifier.fillMaxWidth()) {
            LcCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = { openPicker(false) }),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(LcTheme.shapes.pill)
                                .background(colors.card)
                                .border(1.dp, colors.border, LcTheme.shapes.pill)
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LcIcon(res = R.drawable.ic_video, tint = colors.blue, size = 16.dp)
                        }
                        Spacer(Modifier.weight(1f))
                        LcBadge(
                            text = stringResource(
                                if (state.videoPath != null) R.string.compress_selected_one else R.string.compress_not_selected
                            ),
                            tone = if (state.videoPath != null) LcBadgeTone.MINT else LcBadgeTone.MUTED,
                        )
                    }
                    LcText(
                        text = stringResource(R.string.batch_select_video),
                        style = typography.section,
                        color = colors.inkPrimary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    LcText(
                        text = state.singleFileName ?: stringResource(R.string.compress_single_hint),
                        style = typography.caption,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            LcCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = { openPicker(true) }),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(LcTheme.shapes.pill)
                                .background(colors.card)
                                .border(1.dp, colors.border, LcTheme.shapes.pill)
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LcIcon(res = R.drawable.ic_merge, tint = colors.sky, size = 16.dp)
                        }
                        Spacer(Modifier.weight(1f))
                        val hasBatch = state.batchVideoUris.isNotEmpty()
                        LcBadge(
                            text = if (hasBatch) {
                                stringResource(R.string.compress_selected_n, state.batchVideoUris.size)
                            } else {
                                stringResource(R.string.compress_batch_idle)
                            },
                            tone = if (hasBatch) LcBadgeTone.BLUE else LcBadgeTone.MUTED,
                        )
                    }
                    LcText(
                        text = stringResource(R.string.batch_select_multiple),
                        style = typography.section,
                        color = colors.inkPrimary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    LcText(
                        text = stringResource(R.string.compress_batch_hint),
                        style = typography.caption,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        // 硬编码 / 软编码 分段
        LcSegmented(
            items = listOf(
                stringResource(R.string.compress_hw),
                stringResource(R.string.compress_sw),
            ),
            selectedIndex = if (state.isHardwareTab) 0 else 1,
            onSelect = { state.isHardwareTab = it == 0 },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )

        // 参数面板（交叉淡化切换）
        AnimatedContent(
            targetState = state.isHardwareTab,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "encodePanel",
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { hw ->
            if (hw) HardwarePanel(state) else SoftwarePanel(state)
        }

        // 原始视频信息卡
        state.originalInfoText?.let { info ->
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(14.dp),
            ) {
                LcText(
                    text = stringResource(R.string.original_video_info),
                    style = typography.section,
                    color = colors.inkPrimary,
                )
                SelectionContainer {
                    LcText(
                        text = info,
                        style = typography.caption,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LcSecondaryButton(
                        text = stringResource(R.string.open_video),
                        onClick = {
                            state.videoPath?.let { path ->
                                if (!FileOpener.openFile(context, path, "video/*")) {
                                    ui.toast(context.getString(R.string.cannot_open_file))
                                }
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    LcSecondaryButton(
                        text = stringResource(R.string.open_location),
                        onClick = { state.videoPath?.let { path -> FileOpener.reveal(context, path) { ui.toast(it) } } },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 输出视频信息卡
        state.outputInfoText?.let { info ->
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(14.dp),
            ) {
                LcText(
                    text = stringResource(R.string.output_video_info),
                    style = typography.section,
                    color = colors.inkPrimary,
                )
                SelectionContainer {
                    LcText(
                        text = info,
                        style = typography.caption,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LcSecondaryButton(
                        text = stringResource(R.string.open_video),
                        onClick = {
                            state.lastOutputPath?.let { path ->
                                if (!FileOpener.openFile(context, path, "video/*")) {
                                    ui.toast(context.getString(R.string.cannot_open_file))
                                }
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    LcSecondaryButton(
                        text = stringResource(R.string.open_location),
                        onClick = { state.lastOutputPath?.let { path -> FileOpener.reveal(context, path) { ui.toast(it) } } },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LcSecondaryButton(
                        text = stringResource(R.string.copy_path),
                        onClick = {
                            state.lastOutputPath?.let { path ->
                                FileOpener.copyPath(context, path)
                                ui.toast(context.getString(R.string.copied_to_clipboard))
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    LcSecondaryButton(
                        text = stringResource(R.string.share),
                        onClick = {
                            state.lastOutputPath?.let { path ->
                                if (!FileOpener.share(
                                        context,
                                        path,
                                        "video/*",
                                        context.getString(R.string.share),
                                    )
                                ) {
                                    ui.toast(context.getString(R.string.cannot_open_file))
                                }
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 批量队列
        if (state.batchVideoUris.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .heightIn(max = 220.dp),
            ) {
                itemsIndexed(state.batchVideoUris) { index, uri ->
                    val interaction = remember(uri) { MutableInteractionSource() }
                    LcInset(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LcText(
                                text = uri.lastPathSegment ?: "Video ${index + 1}",
                                style = typography.body,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(LcTheme.shapes.pill)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onClick = { state.removeBatchAt(context, index) },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                LcIcon(
                                    res = R.drawable.ic_status_delete,
                                    tint = colors.rose,
                                    size = 20.dp,
                                    contentDescription = stringResource(R.string.remove),
                                )
                            }
                        }
                    }
                }
            }
        }
        state.batchStatusText?.let { status ->
            val toneColor = if (state.batchStatusTone == StatusTone.CACHE) colors.amber else colors.mint
            LcText(
                text = status,
                style = typography.caption,
                color = toneColor,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        // 进度
        if (state.showProgress) {
            LcProgressBar(
                progress = state.progressPercent / 100f,
                modifier = Modifier.padding(top = 12.dp),
            )
            LcText(
                text = state.progressMessage,
                style = typography.caption,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        // 主 CTA
        Spacer(Modifier.height(16.dp))
        LcPrimaryButton(
            text = stringResource(R.string.start_batch_compress),
            onClick = {
                when {
                    state.batchVideoUris.isNotEmpty() -> state.showBatchConfirmDialog(context, ui)
                    state.videoPath != null -> state.executeSingle(context, ui, logState)
                    else -> ui.toast(context.getString(R.string.please_select_video))
                }
            },
            enabled = !state.isCompressing,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun HardwarePanel(state: CompressState) {
    val colors = LcTheme.colors
    val context = LocalContext.current
    val ui = LocalLcUi.current

    fun showPicker(titleRes: Int, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val label = context.getString(titleRes)
        ui.picker(
            title = context.getString(R.string.compress_pick_title, label),
            options = options,
            selectedIndex = selected,
            onPick = onPick,
        )
    }

    fun help(key: String) = state.showHelpDialog(context, ui, key)

    LcCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LcParamRow(
                label = stringResource(R.string.cfg_encoder),
                value = context.getString(
                    CompressConfig.HW_ENCODERS.getOrElse(state.encoderHwIndex) { CompressConfig.HW_ENCODERS[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_encoder,
                        CompressConfig.HW_ENCODERS.map { context.getString(it.second) },
                        state.encoderHwIndex,
                    ) { state.encoderHwIndex = it }
                },
                onInfoClick = { help("encoder") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_bitrate),
                value = context.getString(
                    CompressConfig.BITRATES.getOrElse(state.bitrateIndex) { CompressConfig.BITRATES[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_bitrate,
                        CompressConfig.BITRATES.map { context.getString(it.second) },
                        state.bitrateIndex,
                    ) { state.bitrateIndex = it }
                },
                onInfoClick = { help("bitrate") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_framerate),
                value = context.getString(
                    CompressConfig.FRAME_RATES.getOrElse(state.frameRateHwIndex) { CompressConfig.FRAME_RATES[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_framerate,
                        CompressConfig.FRAME_RATES.map { context.getString(it.second) },
                        state.frameRateHwIndex,
                    ) { state.frameRateHwIndex = it }
                },
                onInfoClick = { help("framerate") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_resolution),
                value = state.resolutionOptions.getOrNull(state.resolutionHwIndex).orEmpty(),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_resolution,
                        state.resolutionOptions,
                        state.resolutionHwIndex,
                    ) { state.resolutionHwIndex = it }
                },
                onInfoClick = { help("resolution") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_rotation),
                value = context.getString(
                    CompressConfig.ROTATIONS.getOrElse(state.rotationHwIndex) { CompressConfig.ROTATIONS[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_rotation,
                        CompressConfig.ROTATIONS.map { context.getString(it.second) },
                        state.rotationHwIndex,
                    ) { state.rotationHwIndex = it }
                },
                onInfoClick = { help("rotation") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_audio),
                value = context.getString(
                    CompressConfig.AUDIO_ENCODERS.getOrElse(state.audioHwIndex) { CompressConfig.AUDIO_ENCODERS[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_audio,
                        CompressConfig.AUDIO_ENCODERS.map { context.getString(it.second) },
                        state.audioHwIndex,
                    ) { state.audioHwIndex = it }
                },
                onInfoClick = { help("audio") },
            )
            AnimatedVisibility(
                visible = state.showAudioOptionsHw,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(160)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LcDivider()
                    LcParamRow(
                        label = stringResource(R.string.cfg_audio_bitrate),
                        value = context.getString(
                            CompressConfig.AUDIO_BITRATES.getOrElse(state.audioBitrateHwIndex) { CompressConfig.AUDIO_BITRATES[0] }.second
                        ),
                        showInfo = true,
                        onClick = {
                            showPicker(
                                R.string.cfg_audio_bitrate,
                                CompressConfig.AUDIO_BITRATES.map { context.getString(it.second) },
                                state.audioBitrateHwIndex,
                            ) { state.audioBitrateHwIndex = it }
                        },
                        onInfoClick = { help("audioBitrate") },
                    )
                    LcDivider()
                    LcParamRow(
                        label = stringResource(R.string.cfg_audio_sample_rate),
                        value = context.getString(
                            CompressConfig.AUDIO_SAMPLE_RATES.getOrElse(state.audioSampleRateHwIndex) { CompressConfig.AUDIO_SAMPLE_RATES[0] }.second
                        ),
                        showInfo = true,
                        onClick = {
                            showPicker(
                                R.string.cfg_audio_sample_rate,
                                CompressConfig.AUDIO_SAMPLE_RATES.map { context.getString(it.second) },
                                state.audioSampleRateHwIndex,
                            ) { state.audioSampleRateHwIndex = it }
                        },
                        onInfoClick = { help("audioSampleRate") },
                    )
                }
            }
        }
    }
}

@Composable
private fun SoftwarePanel(state: CompressState) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current

    fun showPicker(titleRes: Int, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val label = context.getString(titleRes)
        ui.picker(
            title = context.getString(R.string.compress_pick_title, label),
            options = options,
            selectedIndex = selected,
            onPick = onPick,
        )
    }

    fun help(key: String) = state.showHelpDialog(context, ui, key)

    LcCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LcParamRow(
                label = stringResource(R.string.cfg_encoder),
                value = context.getString(
                    CompressConfig.SW_ENCODERS.getOrElse(state.encoderSwIndex) { CompressConfig.SW_ENCODERS[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_encoder,
                        CompressConfig.SW_ENCODERS.map { context.getString(it.second) },
                        state.encoderSwIndex,
                    ) { state.encoderSwIndex = it }
                },
                onInfoClick = { help("encoder") },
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
                        text = stringResource(R.string.cfg_crf),
                        style = typography.section,
                        color = colors.inkPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    LcChip(text = state.crfValue.toString())
                }
                Spacer(Modifier.height(6.dp))
                LcSlider(
                    value = state.crfValue,
                    range = 0..51,
                    onValueChange = { state.crfValue = it },
                )
            }
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_preset),
                value = presetName(
                    context,
                    CompressConfig.PRESETS.getOrElse(state.presetSwIndex) { CompressConfig.PRESETS[0] }.first,
                ),
                showInfo = true,
                onClick = {
                    val options = CompressConfig.PRESETS.map { presetName(context, it.first) }
                    showPicker(R.string.cfg_preset, options, state.presetSwIndex) { state.presetSwIndex = it }
                },
                onInfoClick = { help("preset") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_framerate),
                value = context.getString(
                    CompressConfig.FRAME_RATES.getOrElse(state.frameRateSwIndex) { CompressConfig.FRAME_RATES[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_framerate,
                        CompressConfig.FRAME_RATES.map { context.getString(it.second) },
                        state.frameRateSwIndex,
                    ) { state.frameRateSwIndex = it }
                },
                onInfoClick = { help("framerate") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_resolution),
                value = state.resolutionOptions.getOrNull(state.resolutionSwIndex).orEmpty(),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_resolution,
                        state.resolutionOptions,
                        state.resolutionSwIndex,
                    ) { state.resolutionSwIndex = it }
                },
                onInfoClick = { help("resolution") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_rotation),
                value = context.getString(
                    CompressConfig.ROTATIONS.getOrElse(state.rotationSwIndex) { CompressConfig.ROTATIONS[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_rotation,
                        CompressConfig.ROTATIONS.map { context.getString(it.second) },
                        state.rotationSwIndex,
                    ) { state.rotationSwIndex = it }
                },
                onInfoClick = { help("rotation") },
            )
            LcDivider()
            LcParamRow(
                label = stringResource(R.string.cfg_audio),
                value = context.getString(
                    CompressConfig.AUDIO_ENCODERS.getOrElse(state.audioSwIndex) { CompressConfig.AUDIO_ENCODERS[0] }.second
                ),
                showInfo = true,
                onClick = {
                    showPicker(
                        R.string.cfg_audio,
                        CompressConfig.AUDIO_ENCODERS.map { context.getString(it.second) },
                        state.audioSwIndex,
                    ) { state.audioSwIndex = it }
                },
                onInfoClick = { help("audio") },
            )
            AnimatedVisibility(
                visible = state.showAudioOptionsSw,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(200)) + fadeOut(tween(160)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LcDivider()
                    LcParamRow(
                        label = stringResource(R.string.cfg_audio_bitrate),
                        value = context.getString(
                            CompressConfig.AUDIO_BITRATES.getOrElse(state.audioBitrateSwIndex) { CompressConfig.AUDIO_BITRATES[0] }.second
                        ),
                        showInfo = true,
                        onClick = {
                            showPicker(
                                R.string.cfg_audio_bitrate,
                                CompressConfig.AUDIO_BITRATES.map { context.getString(it.second) },
                                state.audioBitrateSwIndex,
                            ) { state.audioBitrateSwIndex = it }
                        },
                        onInfoClick = { help("audioBitrate") },
                    )
                    LcDivider()
                    LcParamRow(
                        label = stringResource(R.string.cfg_audio_sample_rate),
                        value = context.getString(
                            CompressConfig.AUDIO_SAMPLE_RATES.getOrElse(state.audioSampleRateSwIndex) { CompressConfig.AUDIO_SAMPLE_RATES[0] }.second
                        ),
                        showInfo = true,
                        onClick = {
                            showPicker(
                                R.string.cfg_audio_sample_rate,
                                CompressConfig.AUDIO_SAMPLE_RATES.map { context.getString(it.second) },
                                state.audioSampleRateSwIndex,
                            ) { state.audioSampleRateSwIndex = it }
                        },
                        onInfoClick = { help("audioSampleRate") },
                    )
                }
            }
        }
    }
}

private fun presetName(ctx: Context, key: String): String = when (key) {
    "original" -> ctx.getString(R.string.preset_original)
    "copy" -> ctx.getString(R.string.preset_copy)
    "ultrafast" -> ctx.getString(R.string.preset_ultrafast)
    "superfast" -> ctx.getString(R.string.preset_superfast)
    "veryfast" -> ctx.getString(R.string.preset_veryfast)
    "faster" -> ctx.getString(R.string.preset_faster)
    "fast" -> ctx.getString(R.string.preset_fast)
    "medium" -> ctx.getString(R.string.preset_medium)
    "slow" -> ctx.getString(R.string.preset_slow)
    "slower" -> ctx.getString(R.string.preset_slower)
    "veryslow" -> ctx.getString(R.string.preset_veryslow)
    else -> key
}
