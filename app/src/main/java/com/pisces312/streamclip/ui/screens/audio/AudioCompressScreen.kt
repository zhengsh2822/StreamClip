package com.pisces312.streamclip.ui.screens.audio

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcDivider
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcProgressBar
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcFfmpegLog
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.AudioCompressState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.SettingsManager

/** 音频压缩页（Compose 版，对齐原 AudioCompressFragment）。 */
@Composable
fun AudioCompressScreen(
    state: AudioCompressState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val logState = LocalLcFfmpegLog.current

    LaunchedEffect(Unit) { state.restore(context) }
    LcPersistOnPause { state.persist(context) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> state.handleUri(context, ui, uri) }
        }
    }
    val openPicker = {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                SettingsManager.getLastVideoDir(context)?.let { uri ->
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
                }
            }
        }
        pickVideo.launch(intent)
    }

    fun showPicker(
        labelRes: Int,
        options: List<Pair<String, Int>>,
        selected: Int,
        onPick: (Int) -> Unit,
    ) {
        val label = context.getString(labelRes)
        ui.picker(
            title = context.getString(R.string.compress_pick_title, label),
            options = options.map { context.getString(it.second) },
            selectedIndex = selected,
            onPick = onPick,
        )
    }

    LcScreenScroll(modifier = modifier) {
        // 选择卡
        LcCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(LcTheme.shapes.pill)
                        .background(colors.card)
                        .border(1.dp, colors.border, LcTheme.shapes.pill)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LcIcon(res = R.drawable.ic_audio, tint = colors.sky, size = 24.dp)
                }
                LcText(
                    text = stringResource(R.string.select_media),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                LcSecondaryButton(
                    text = stringResource(R.string.select_media),
                    onClick = openPicker,
                    enabled = !state.executing,
                    height = 44.dp,
                    contentColor = colors.blue,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
        }

        // 原文件信息卡
        val infoText = state.infoText
        if (infoText != null) {
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(14.dp),
            ) {
                LcText(
                    text = state.infoPath.orEmpty(),
                    style = typography.section,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LcText(
                    text = infoText,
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // 音频参数卡
        LcCard(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LcParamRow(
                    label = stringResource(R.string.audio_encoder),
                    value = context.getString(CompressConfig.AUDIO_ENCODERS[state.encoderIndex].second),
                    showInfo = true,
                    onClick = {
                        showPicker(
                            labelRes = R.string.audio_encoder,
                            options = CompressConfig.AUDIO_ENCODERS,
                            selected = state.encoderIndex,
                            onPick = { state.setEncoder(context, it) },
                        )
                    },
                    onInfoClick = { state.showHelp(context, ui, "audio") },
                )
                AnimatedVisibility(
                    visible = state.showAudioOptions,
                    enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                    exit = shrinkVertically(tween(200)) + fadeOut(tween(160)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LcDivider()
                        LcParamRow(
                            label = stringResource(R.string.audio_bitrate),
                            value = context.getString(CompressConfig.AUDIO_BITRATES[state.bitrateIndex].second),
                            showInfo = true,
                            onClick = {
                                showPicker(
                                    labelRes = R.string.audio_bitrate,
                                    options = CompressConfig.AUDIO_BITRATES,
                                    selected = state.bitrateIndex,
                                    onPick = { state.setBitrate(context, it) },
                                )
                            },
                            onInfoClick = { state.showHelp(context, ui, "audioBitrate") },
                        )
                        LcDivider()
                        LcParamRow(
                            label = stringResource(R.string.audio_sample_rate),
                            value = context.getString(CompressConfig.AUDIO_SAMPLE_RATES[state.sampleRateIndex].second),
                            showInfo = true,
                            onClick = {
                                showPicker(
                                    labelRes = R.string.audio_sample_rate,
                                    options = CompressConfig.AUDIO_SAMPLE_RATES,
                                    selected = state.sampleRateIndex,
                                    onPick = { state.setSampleRate(context, it) },
                                )
                            },
                            onInfoClick = { state.showHelp(context, ui, "audioSampleRate") },
                        )
                    }
                }
            }
        }

        LcPrimaryButton(
            text = stringResource(R.string.start_audio_compress),
            onClick = { state.execute(context, ui, logState) },
            enabled = !state.executing,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )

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
    }
}
