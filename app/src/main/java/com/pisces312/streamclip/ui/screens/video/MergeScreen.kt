package com.pisces312.streamclip.ui.screens.video

import android.app.Activity
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LocalLcPagePadding
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcDropZone
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcInset
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.MergeState
import com.pisces312.streamclip.ui.state.StatusTone
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.SettingsManager

/** 无损合并页（Compose 版，对齐原 MergeFragment）。 */
@Composable
fun MergeScreen(
    state: MergeState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val page = LocalLcPagePadding.current

    val pickVideos = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val clipData = data?.clipData
            if (clipData != null) {
                val uris = mutableListOf<android.net.Uri>()
                for (i in 0 until clipData.itemCount) {
                    uris.add(clipData.getItemAt(i).uri)
                }
                state.addUris(context, uris)
            } else {
                data?.data?.let { uri -> state.addUris(context, listOf(uri)) }
            }
        }
    }
    val openPicker = {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                SettingsManager.getLastVideoDir(context)?.let { uri ->
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
                }
            }
        }
        pickVideos.launch(intent)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = page.horizontal,
                end = page.horizontal,
                top = page.top + 4.dp,
                bottom = page.bottom + 16.dp,
            ),
    ) {
        // 虚线导入卡
        LcDropZone(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(LcTheme.shapes.pill)
                        .background(colors.card)
                        .border(1.dp, colors.border, LcTheme.shapes.pill)
                        .padding(9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LcIcon(res = R.drawable.ic_video, tint = colors.blue, size = 22.dp)
                }
                LcText(
                    text = stringResource(R.string.merge_drop_title),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                LcText(
                    text = stringResource(R.string.merge_drop_hint),
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 3.dp),
                )
                LcSecondaryButton(
                    text = stringResource(R.string.merge_add_clip),
                    onClick = openPicker,
                    enabled = !state.executing,
                    height = 44.dp,
                    contentColor = colors.blue,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
        }

        // 待合并队列卡
        LcCard(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp),
            contentPadding = PaddingValues(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LcText(
                    text = stringResource(R.string.merge_queue_count, state.videoUris.size),
                    style = typography.section,
                    color = colors.inkPrimary,
                    modifier = Modifier.weight(1f),
                )
                LcText(
                    text = if (state.videoUris.isEmpty()) {
                        stringResource(R.string.merge_queue_empty)
                    } else {
                        stringResource(R.string.merge_selected_count, state.videoUris.size)
                    },
                    style = typography.caption,
                    color = colors.inkMuted,
                    maxLines = 2,
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(state.videoUris) { index, uri ->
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
                                        onClick = { state.removeAt(context, index) },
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

        LcPrimaryButton(
            text = stringResource(R.string.merge_execute, state.videoUris.size),
            onClick = { state.execute(context, ui) },
            enabled = state.videoUris.size >= 2 && !state.executing,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )

        if (state.executing) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = colors.blue,
                    strokeWidth = 3.dp,
                )
            }
        }

        state.statusText?.let { status ->
            val toneColor = when (state.statusTone) {
                StatusTone.DIRECT -> colors.mint
                StatusTone.CACHE -> colors.amber
                StatusTone.OUTPUT -> colors.blue
                null -> colors.inkMuted
            }
            LcText(
                text = status,
                style = typography.caption,
                color = toneColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).padding(12.dp),
            )
        }
    }
}
