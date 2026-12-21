package com.pisces312.streamclip.ui.screens.log

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LocalLcPagePadding
import com.pisces312.streamclip.ui.components.LcIcon
import com.pisces312.streamclip.ui.components.LcInset
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.ui.state.TabOrderState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.TabOrderManager

/** 功能排序页（Compose 版，对齐原 TabOrderActivity：长按拖动调整顺序）。 */
@Composable
fun TabOrderScreen(
    state: TabOrderState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val page = LocalLcPagePadding.current
    val activity = context.findActivity()

    LaunchedEffect(Unit) {
        state.load(context, activity?.intent?.getStringArrayExtra("current_tabs"))
    }

    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var itemHeightPx by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = page.top, bottom = page.bottom),
    ) {
        LcText(
            text = stringResource(R.string.tab_order_hint),
            style = typography.caption,
            color = colors.inkMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
        ) {
            items(state.items, key = { it.id }) { entry ->
                val isDragging = draggingId == entry.id
                LcInset(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffset else 0f
                            scaleX = if (isDragging) 1.02f else 1f
                            scaleY = if (isDragging) 1.02f else 1f
                        }
                        .onSizeChanged { itemHeightPx = it.height.toFloat() }
                        .pointerInput(entry.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingId = entry.id
                                    dragOffset = 0f
                                },
                                onDragEnd = {
                                    draggingId = null
                                    dragOffset = 0f
                                },
                                onDragCancel = {
                                    draggingId = null
                                    dragOffset = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffset += dragAmount.y
                                    val currentIndex = state.items.indexOfFirst { it.id == entry.id }
                                    if (currentIndex < 0 || itemHeightPx <= 0f) return@detectDragGesturesAfterLongPress
                                    val threshold = itemHeightPx / 2f
                                    if (dragOffset > threshold && currentIndex < state.items.lastIndex) {
                                        state.move(currentIndex, currentIndex + 1)
                                        dragOffset -= itemHeightPx
                                    } else if (dragOffset < -threshold && currentIndex > 0) {
                                        state.move(currentIndex, currentIndex - 1)
                                        dragOffset += itemHeightPx
                                    }
                                },
                            )
                        },
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LcIcon(
                            res = entry.iconRes,
                            tint = colors.blue,
                            size = 24.dp,
                        )
                        LcText(
                            text = entry.title,
                            style = typography.body,
                            color = colors.inkPrimary,
                            modifier = Modifier.weight(1f).padding(start = 12.dp),
                        )
                        LcIcon(
                            res = R.drawable.ic_drag_handle,
                            tint = colors.inkMuted,
                            size = 24.dp,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LcSecondaryButton(
                text = stringResource(R.string.reset),
                onClick = {
                    TabOrderManager.resetOrder(context)
                    state.reload(context)
                    ui.toast(context.getString(R.string.tab_order_reset))
                },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            LcPrimaryButton(
                text = stringResource(R.string.save),
                onClick = {
                    TabOrderManager.saveOrder(context, state.currentOrder())
                    ui.toast(context.getString(R.string.tab_order_saved))
                    activity?.finish()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
