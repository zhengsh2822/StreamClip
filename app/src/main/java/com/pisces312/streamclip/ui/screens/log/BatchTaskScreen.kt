package com.pisces312.streamclip.ui.screens.log

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.BatchTaskItem
import com.pisces312.streamclip.model.TaskStatus
import com.pisces312.streamclip.service.TaskQueueManager
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.ui.app.LocalLcPagePadding
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcProgressBar
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.theme.LcTheme
import java.io.File

/** 批量任务列表页（Compose 版，对齐原 BatchTaskActivity）。 */
@Composable
fun BatchTaskScreen(modifier: Modifier = Modifier) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val page = LocalLcPagePadding.current
    val tasks by TaskQueueManager.taskFlow.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = page.top, bottom = page.bottom),
    ) {
        if (tasks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(LcTheme.shapes.pill)
                            .background(colors.card)
                            .border(1.dp, colors.border, LcTheme.shapes.pill)
                            .padding(14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LcIcon(res = R.drawable.ic_compress, tint = colors.inkMuted, size = 28.dp)
                    }
                    LcText(
                        text = stringResource(R.string.no_batch_tasks),
                        style = typography.section,
                        color = colors.inkPrimary,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
            ) {
                items(tasks, key = { it.id }) { task ->
                    BatchTaskRow(task)
                }
            }
        }
        LcSecondaryButton(
            text = stringResource(R.string.clear_logs),
            onClick = { TaskQueueManager.clearCompleted() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        )
    }
}

@Composable
private fun BatchTaskRow(task: BatchTaskItem) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current

    val statusColor = when (task.status) {
        TaskStatus.COMPLETED -> colors.mint
        TaskStatus.FAILED -> colors.rose
        TaskStatus.CANCELLED -> colors.amber
        else -> colors.blue
    }
    val statusIcon = when (task.status) {
        TaskStatus.COMPLETED -> R.drawable.ic_status_done
        TaskStatus.FAILED -> R.drawable.ic_status_failed
        TaskStatus.CANCELLED, TaskStatus.PAUSED -> R.drawable.ic_status_cancel
        TaskStatus.RUNNING, TaskStatus.PENDING -> R.drawable.ic_status_running
    }
    val statusText = when (task.status) {
        TaskStatus.PENDING -> stringResource(R.string.task_status_pending)
        TaskStatus.RUNNING -> buildString {
            append(
                if (task.progress >= 0) {
                    stringResource(R.string.task_status_running, task.progress)
                } else {
                    stringResource(R.string.batch_processing)
                }
            )
            task.estimatedRemainingMs?.let {
                append(" · ")
                append(stringResource(R.string.batch_eta, FileUtils.formatDuration(it + 999)))
            }
        }
        TaskStatus.PAUSED -> stringResource(R.string.task_status_paused)
        TaskStatus.COMPLETED -> stringResource(R.string.task_status_completed)
        TaskStatus.FAILED -> stringResource(
            R.string.task_status_failed,
            task.errorMessage?.let { ": $it" } ?: "",
        )
        TaskStatus.CANCELLED -> stringResource(R.string.task_status_cancelled)
    }

    LcCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(LcTheme.shapes.pill)
                    .background(colors.card)
                    .border(1.dp, colors.border, LcTheme.shapes.pill)
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                LcIcon(res = statusIcon, tint = statusColor, size = 20.dp)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                LcText(
                    text = File(task.inputPath).name,
                    style = typography.body,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.status == TaskStatus.RUNNING || task.status == TaskStatus.PENDING) {
                    LcProgressBar(
                        progress = task.progress.coerceAtLeast(0) / 100f,
                        indeterminate = task.status == TaskStatus.RUNNING && task.progress < 0,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                LcText(
                    text = statusText,
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 3.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when (task.status) {
                TaskStatus.FAILED -> TaskActionIcon(
                    iconRes = R.drawable.ic_status_failed,
                    tint = colors.rose,
                    onClick = { TaskQueueManager.retryTask(task.id) },
                )

                TaskStatus.RUNNING, TaskStatus.PENDING -> TaskActionIcon(
                    iconRes = R.drawable.ic_status_cancel,
                    tint = colors.amber,
                    onClick = { TaskQueueManager.markCancelled(task.id) },
                )

                TaskStatus.COMPLETED -> TaskActionIcon(
                    iconRes = R.drawable.ic_status_video,
                    tint = colors.mint,
                    onClick = { openOutput(context, ui, task.outputPath) },
                )

                else -> Unit
            }
        }
    }
}

@Composable
private fun TaskActionIcon(
    iconRes: Int,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(LcTheme.shapes.pill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LcIcon(res = iconRes, tint = tint, size = 20.dp)
    }
}

private fun openOutput(
    context: Context,
    ui: com.pisces312.streamclip.ui.components.LcUiState,
    outputPath: String,
) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(outputPath))
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        ui.toast(context.getString(R.string.cannot_open_file))
    }
}
