package com.pisces312.streamclip.ui.screens.metadata

import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcInput
import com.pisces312.streamclip.ui.components.LcPersistOnPause
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.state.MetadataState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape
import com.pisces312.streamclip.util.LogCollector

/** 元数据编辑页（Compose 版，对齐原 MetadataFragment）。 */
@Composable
fun MetadataScreen(
    state: MetadataState,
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
            state.onUriSelected(context, ui, externalUri)
        } else {
            state.restore(context, ui)
        }
    }
    LcPersistOnPause { state.persist(context) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.onUriSelected(context, ui, uri)
    }
    val openPicker = {
        try {
            picker.launch(arrayOf("video/*"))
        } catch (e: Exception) {
            LogCollector.e("MetadataScreen", "Failed to open picker: ${e.message}")
            ui.toast(context.getString(R.string.cannot_open_file))
        }
    }

    LcScreenScroll(modifier = modifier) {
        // 视频选择卡
        LcCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
        ) {
            LcText(
                text = stringResource(R.string.title_metadata),
                style = typography.section,
                color = colors.inkPrimary,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fieldShape = lcShape(12.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(fieldShape)
                        .background(colors.inset)
                        .border(1.dp, colors.border, fieldShape)
                        .clickable(onClick = openPicker)
                        .padding(12.dp),
                ) {
                    val path = state.videoPath
                    LcText(
                        text = path ?: stringResource(R.string.metadata_select_video_hint),
                        style = typography.body,
                        color = if (path == null) colors.inkMuted else colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                LcSecondaryButton(
                    text = stringResource(R.string.select_video),
                    onClick = openPicker,
                    enabled = !state.loading,
                    height = 44.dp,
                    contentColor = colors.blue,
                )
            }
        }

        // 内嵌封面卡（读取成功后显示）
        state.mediaInfo?.let { info ->
            LcCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                contentPadding = PaddingValues(14.dp),
            ) {
                LcText(
                    text = stringResource(R.string.metadata_cover_section),
                    style = typography.section,
                    color = colors.inkPrimary,
                )
                LcText(
                    text = if (info.hasEmbeddedCover) {
                        stringResource(R.string.metadata_cover_present, info.coverCodec.ifEmpty { "cover" })
                    } else {
                        stringResource(R.string.metadata_cover_absent)
                    },
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcSecondaryButton(
                        text = stringResource(R.string.metadata_remove_cover),
                        onClick = { state.removeCover(context, ui) },
                        enabled = info.hasEmbeddedCover && !state.loading,
                        height = 44.dp,
                        contentColor = colors.blue,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    LcSecondaryButton(
                        text = stringResource(R.string.metadata_refresh_thumbnail),
                        onClick = { state.refreshThumbnail(context, ui) },
                        enabled = !state.loading,
                        height = 44.dp,
                        contentColor = colors.blue,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 可编辑字段分组
        LcText(
            text = stringResource(R.string.metadata_fields),
            style = typography.groupLabel,
            color = colors.inkMuted,
            modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
        )
        LcCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
        ) {
            MetadataField(
                label = stringResource(R.string.metadata_title),
                value = state.title,
                onValueChange = { state.title = it },
                placeholder = stringResource(R.string.metadata_title_hint),
            )
            MetadataField(
                label = stringResource(R.string.metadata_artist),
                value = state.artist,
                onValueChange = { state.artist = it },
                placeholder = stringResource(R.string.metadata_artist_hint),
            )
            MetadataField(
                label = stringResource(R.string.metadata_creation_time),
                value = state.creationTime,
                onValueChange = { state.creationTime = it },
                placeholder = stringResource(R.string.metadata_creation_time_hint),
            )
            MetadataField(
                label = stringResource(R.string.metadata_location),
                value = state.location,
                onValueChange = { state.location = it },
                placeholder = stringResource(R.string.metadata_location_hint),
            )
            MetadataField(
                label = stringResource(R.string.metadata_comment),
                value = state.comment,
                onValueChange = { state.comment = it },
                placeholder = stringResource(R.string.metadata_comment_hint),
                multiline = true,
                bottomPadding = 0.dp,
            )
        }

        // 主次按钮
        val canEdit = state.hasChanges && !state.loading
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LcSecondaryButton(
                text = stringResource(R.string.reset),
                onClick = { state.resetFields() },
                enabled = canEdit,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            LcPrimaryButton(
                text = stringResource(R.string.metadata_save),
                onClick = { state.save(context, ui) },
                enabled = canEdit,
                modifier = Modifier.weight(1f),
            )
        }

        if (state.loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                color = colors.blue,
                trackColor = colors.switchOff,
            )
            LcText(
                text = stringResource(R.string.processing),
                style = typography.caption,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun MetadataField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    multiline: Boolean = false,
    bottomPadding: Dp = 12.dp,
) {
    val colors = LcTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = bottomPadding)) {
        LcText(
            text = label,
            style = LcTheme.typography.caption,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(4.dp))
        LcInput(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            singleLine = !multiline,
            minLines = if (multiline) 2 else 1,
            maxLines = if (multiline) 4 else 1,
        )
    }
}
