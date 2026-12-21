package com.pisces312.streamclip.ui.screens.video

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcBadge
import com.pisces312.streamclip.ui.components.LcBadgeTone
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcDropZone
import com.pisces312.streamclip.ui.components.LcGhostButton
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcInset
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LcTrimSeekBar
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.StatusTone
import com.pisces312.streamclip.ui.state.TrimState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.SettingsManager
import java.util.Locale

/** 无损截取页（Compose 版，对齐原 TrimSimpleFragment）。 */
@UnstableApi
@Composable
fun TrimScreen(
    state: TrimState,
    modifier: Modifier = Modifier,
    externalUri: Uri? = null,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current

    LaunchedEffect(externalUri) {
        if (externalUri != null) {
            state.loaded = true
            state.handleUri(context, externalUri)
        } else {
            state.restore(context)
        }
    }
    LcPersistOnPause { state.persist(context) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> state.handleUri(context, uri) }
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

    val showTimeInput: (Boolean) -> Unit = { isStart ->
        val currentSec = if (isStart) state.startSec else state.endSec
        ui.input(
            title = context.getString(if (isStart) R.string.start_time else R.string.end_time),
            initialText = formatSeconds(currentSec),
            hint = "MM:SS",
            positive = context.getString(R.string.ok),
            negative = context.getString(R.string.cancel),
            errorMessage = context.getString(R.string.trim_format_error),
            validate = { text ->
                val sec = parseTimeInput(text)
                sec != null && sec >= 0 && sec <= state.durationMs / 1000
            },
            onConfirm = { text ->
                val sec = parseTimeInput(text)
                if (sec != null) state.applyTimeInput(isStart, sec)
            },
        )
    }

    LcScreenScroll(modifier = modifier) {
        // 预览画布卡
        LcCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(LcTheme.shapes.pill)
                        .background(colors.mint),
                )
                LcText(
                    text = if (state.selectedUri != null) state.fileName else stringResource(R.string.trim_no_video),
                    style = typography.section,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                )
                LcGhostButton(
                    text = stringResource(R.string.trim_change_video),
                    onClick = openPicker,
                )
            }
            LcInset(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                if (state.selectedUri != null) {
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { state.togglePlayPause() },
                            ),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = false
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            },
                            update = { view ->
                                view.player = state.currentPlayer
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (!state.isPlaying) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LcIcon(
                                    res = R.drawable.ic_play,
                                    tint = colors.inkPrimary,
                                    size = 48.dp,
                                )
                            }
                        }
                    }
                } else {
                    LcDropZone(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(onClick = openPicker),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(LcTheme.shapes.pill)
                                    .background(colors.card)
                                    .border(1.dp, colors.border, LcTheme.shapes.pill)
                                    .padding(8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                LcIcon(
                                    res = R.drawable.ic_video,
                                    tint = colors.inkMuted,
                                    size = 20.dp,
                                )
                            }
                            LcText(
                                text = stringResource(R.string.trim_empty_hint),
                                style = typography.caption,
                                color = colors.inkMuted,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }
            }
            if (state.durationMs > 0) {
                LcText(
                    text = formatDuration(state.durationMs),
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        // 截取区间卡
        LcCard(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LcText(
                    text = stringResource(R.string.trim_range_title),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.weight(1f),
                )
                val dur = (state.endSec - state.startSec).coerceAtLeast(0)
                LcBadge(
                    text = if (state.durationSec > 0) {
                        stringResource(R.string.trim_duration, formatSeconds(dur))
                    } else {
                        stringResource(R.string.trim_duration_zero)
                    },
                    tone = LcBadgeTone.MINT,
                )
            }
            Spacer(Modifier.height(10.dp))
            LcTrimSeekBar(
                durationSec = state.durationSec,
                startSec = state.startSec,
                endSec = state.endSec,
                onRangeChange = { start, end, fromUser, draggingEnd ->
                    state.onRangeChanged(start, end, fromUser, draggingEnd)
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimeButtonBox(
                    label = stringResource(R.string.start_time),
                    value = formatSeconds(state.startSec),
                    onClick = { showTimeInput(true) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                TimeButtonBox(
                    label = stringResource(R.string.end_time),
                    value = formatSeconds(state.endSec),
                    onClick = { showTimeInput(false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        LcPrimaryButton(
            text = stringResource(R.string.trim_execute),
            onClick = { state.execute(context, ui) },
            enabled = !state.executing,
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.executing) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = colors.blue,
                    strokeWidth = 3.dp,
                )
            }
        }

        state.statusTone?.let { tone ->
            val toneColor = when (tone) {
                StatusTone.DIRECT -> colors.mint
                StatusTone.CACHE -> colors.amber
                StatusTone.OUTPUT -> colors.blue
            }
            val text = when (tone) {
                StatusTone.DIRECT -> stringResource(R.string.status_direct_read, state.statusArg)
                StatusTone.CACHE -> stringResource(R.string.status_cache, state.statusArg)
                StatusTone.OUTPUT -> stringResource(R.string.status_output, state.statusArg)
            }
            LcText(
                text = text,
                style = typography.caption,
                color = toneColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).padding(12.dp),
            )
        }
    }
}

@Composable
private fun TimeButtonBox(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    LcInset(
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LcText(
                text = label,
                style = typography.caption,
                color = colors.inkMuted,
            )
            LcText(
                text = value,
                style = typography.display,
                color = colors.inkPrimary,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(vertical = 4.dp),
            )
        }
    }
}

private fun formatSeconds(sec: Int): String {
    val mins = sec / 60
    val secs = sec % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun parseTimeInput(text: String): Int? {
    val parts = text.split(":")
    return when (parts.size) {
        2 -> {
            val mins = parts[0].toIntOrNull() ?: return null
            val secs = parts[1].toIntOrNull() ?: return null
            mins * 60 + secs
        }
        1 -> parts[0].toIntOrNull()
        else -> null
    }
}
