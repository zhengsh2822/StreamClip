package com.pisces312.streamclip.ui.screens.video

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcBadge
import com.pisces312.streamclip.ui.components.LcBadgeTone
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcChip
import com.pisces312.streamclip.ui.components.LcDivider
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcProgressBar
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcSlider
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.NativeCompressState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.SettingsManager

/** 视频压缩（原生 MediaCodec）页（Compose 版，对齐原 NativeCompressFragment）。 */
@Composable
fun NativeCompressScreen(
    state: NativeCompressState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current

    LaunchedEffect(Unit) { state.init(context, ui) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> state.handleUri(context, ui, uri) }
        }
    }
    val openPicker = {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                SettingsManager.getLastVideoDir(context)?.let { uri ->
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
                }
            }
        }
        pickVideo.launch(intent)
    }

    fun pickOptions(titleRes: Int, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val title = context.getString(R.string.compress_pick_title, context.getString(titleRes))
        ui.picker(title = title, options = options, selectedIndex = selected, onPick = onPick)
    }

    LcScreenScroll(modifier = modifier) {
        LcCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LcText(
                    text = stringResource(R.string.native_compress_hint_title),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.weight(1f),
                )
                LcBadge(
                    text = stringResource(R.string.badge_dev),
                    tone = LcBadgeTone.AMBER,
                )
            }
            LcText(
                text = stringResource(R.string.native_compress_hint),
                style = typography.caption,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        LcSecondaryButton(
            text = stringResource(R.string.select_video),
            onClick = openPicker,
            enabled = !state.executing,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        LcPrimaryButton(
            text = stringResource(R.string.start_native_compress),
            onClick = { state.execute(context, ui) },
            enabled = state.encoders.isNotEmpty() && !state.executing,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )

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
            }
        }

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
            }
        }

        LcCard(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LcParamRow(
                    label = stringResource(R.string.cfg_native_encoder),
                    value = state.encoders.getOrNull(state.encoderIndex)?.toString(),
                    onClick = {
                        if (state.encoders.isNotEmpty()) {
                            pickOptions(
                                titleRes = R.string.cfg_native_encoder,
                                options = state.encoders.map { it.toString() },
                                selected = state.encoderIndex,
                                onPick = { state.encoderIndex = it },
                            )
                        }
                    },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.cfg_resolution),
                    value = state.resolutionOptions.getOrNull(state.resolutionIndex),
                    onClick = {
                        pickOptions(
                            titleRes = R.string.cfg_resolution,
                            options = state.resolutionOptions,
                            selected = state.resolutionIndex,
                            onPick = { state.resolutionIndex = it },
                        )
                    },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.cfg_bitrate),
                    value = state.bitrateOptions.getOrNull(state.bitrateIndex)?.second,
                    onClick = {
                        pickOptions(
                            titleRes = R.string.cfg_bitrate,
                            options = state.bitrateOptions.map { it.second },
                            selected = state.bitrateIndex,
                            onPick = { state.bitrateIndex = it },
                        )
                    },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.cfg_framerate),
                    value = state.frameRateOptions.getOrNull(state.frameRateIndex)?.second,
                    onClick = {
                        pickOptions(
                            titleRes = R.string.cfg_framerate,
                            options = state.frameRateOptions.map { it.second },
                            selected = state.frameRateIndex,
                            onPick = { state.frameRateIndex = it },
                        )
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
                            text = stringResource(R.string.cfg_native_iframe_interval),
                            style = typography.section,
                            color = colors.inkPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        LcChip(text = "${state.iFrameInterval}s")
                    }
                    Spacer(Modifier.height(6.dp))
                    LcSlider(
                        value = state.iFrameInterval,
                        range = 1..10,
                        onValueChange = { state.iFrameInterval = it },
                    )
                }
            }
        }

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
