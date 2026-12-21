package com.pisces312.streamclip.ui.screens.audio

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcBadge
import com.pisces312.streamclip.ui.components.LcBadgeTone
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcOptionGrid
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.ExtractState
import com.pisces312.streamclip.ui.state.StatusTone
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.FileOpener
import com.pisces312.streamclip.util.SettingsManager

/** 提取音频页（Compose 版，对齐原 ExtractFragment）。 */
@Composable
fun ExtractScreen(
    state: ExtractState,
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

    LcScreenScroll(modifier = modifier) {
        // 选择/已选卡片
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
                    LcIcon(
                        res = R.drawable.ic_audio,
                        tint = colors.sky,
                        size = 24.dp,
                    )
                }
                LcText(
                    text = if (state.hasSelection) state.fileName else stringResource(R.string.extract_pick_title),
                    style = typography.section,
                    color = colors.inkPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                LcText(
                    text = stringResource(R.string.extract_pick_hint),
                    style = typography.caption,
                    color = colors.inkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                LcSecondaryButton(
                    text = stringResource(if (state.hasSelection) R.string.extract_reselect else R.string.select_video),
                    onClick = openPicker,
                    enabled = !state.executing,
                    height = 44.dp,
                    contentColor = colors.blue,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
        }

        // 音频轨识别卡片
        if (state.mediaInfo?.audio != null) {
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcText(
                        text = stringResource(R.string.extract_track_title),
                        style = typography.section,
                        color = colors.inkPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.lossless) {
                        LcBadge(
                            text = stringResource(R.string.badge_lossless),
                            tone = LcBadgeTone.MINT,
                        )
                    }
                }
                state.audioInfoText?.let { info ->
                    LcText(
                        text = info,
                        style = typography.body,
                        color = colors.inkPrimary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        // 导出格式 4 格直选
        LcCard(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LcText(
                    text = stringResource(R.string.extract_format_title),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.weight(1f),
                )
                LcText(
                    text = stringResource(R.string.extract_format_hint),
                    style = typography.caption,
                    color = colors.inkMuted,
                )
            }
            Spacer(Modifier.height(10.dp))
            LcOptionGrid(
                options = ExtractState.FORMATS,
                selectedIndex = state.formatIndex,
                onSelect = { state.selectFormat(it) },
            )
        }

        Spacer(Modifier.height(16.dp))
        LcPrimaryButton(
            text = stringResource(R.string.extract_execute, state.format),
            onClick = { state.execute(context, ui) },
            enabled = state.hasSelection && !state.executing,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .then(
                        if (tone == StatusTone.OUTPUT) {
                            Modifier.clickable {
                                FileOpener.reveal(context, state.statusArg) { ui.toast(it) }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .padding(12.dp),
            )
        }
    }
}
