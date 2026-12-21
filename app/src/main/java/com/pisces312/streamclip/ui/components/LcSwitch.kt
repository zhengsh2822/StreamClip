package com.pisces312.streamclip.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcSpring
import com.pisces312.streamclip.ui.theme.LcTheme
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 晴空蓝渐变开关（对应 View 版 LcSwitch）。
 *
 * 46×26 轨道 + 20dp 白色圆点；thumb 位移与轨道颜色由同一个弹簧进度驱动（BOUNCY 带过冲）。
 * 支持点击切换 + 水平拖拽；垂直方向超过 slop 时不消费事件，把滚动让给父容器。
 */
@Composable
fun LcSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LcTheme.colors
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(if (checked) 1f else 0f) }
    var dragProgress by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val currentOnCheckedChange = rememberUpdatedState(onCheckedChange)
    val currentChecked = rememberUpdatedState(checked)

    LaunchedEffect(checked) {
        progress.animateTo(if (checked) 1f else 0f, LcSpring.Bouncy)
    }

    Canvas(
        modifier = modifier
            .size(46.dp, 26.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(enabled, widthPx) {
                if (!enabled) return@pointerInput
                val slop = viewConfiguration.touchSlop
                val padPx = 3.dp.toPx()
                val thumbPx = 20.dp.toPx()
                val travel = (widthPx - padPx * 2 - thumbPx).coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startProgress = progress.value
                    val downX = down.position.x
                    val downY = down.position.y
                    var dragging = false
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!cancelled) {
                                val dragged = dragProgress
                                if (dragging && dragged != null) {
                                    val target = dragged > 0.5f
                                    scope.launch {
                                        progress.snapTo(dragged)
                                        dragProgress = null
                                        currentOnCheckedChange.value(target)
                                        progress.animateTo(if (target) 1f else 0f, LcSpring.Bouncy)
                                    }
                                } else if (!dragging) {
                                    currentOnCheckedChange.value(!currentChecked.value)
                                }
                                change.consume()
                            }
                            break
                        }
                        val dx = change.position.x - downX
                        val dy = change.position.y - downY
                        if (!dragging) {
                            if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                // 垂直方向：让父容器接管滚动，本开关放弃本次手势
                                cancelled = true
                                break
                            }
                            if (abs(dx) > slop) dragging = true
                        }
                        if (dragging) {
                            val value = (startProgress + dx / travel).coerceIn(0f, 1f)
                            dragProgress = value
                            change.consume()
                        }
                    }
                }
            }
    ) {
        val p = dragProgress ?: progress.value
        val clamped = p.coerceIn(0f, 1f)
        val trackRadius = size.height / 2f
        drawRoundRect(
            color = colors.switchOff,
            size = size,
            cornerRadius = CornerRadius(trackRadius, trackRadius),
        )
        if (clamped > 0.001f) {
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(colors.blue, colors.sky),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                size = size,
                cornerRadius = CornerRadius(trackRadius, trackRadius),
                alpha = clamped,
            )
        }
        val pad = 3.dp.toPx()
        val thumbSize = 20.dp.toPx()
        val radius = thumbSize / 2f
        val travel = size.width - pad * 2f - thumbSize
        val cx = pad + radius + travel * p
        val cy = size.height / 2f
        drawCircle(
            color = Color.Black.copy(alpha = 0.18f),
            radius = radius,
            center = Offset(cx, cy + 1.dp.toPx()),
        )
        drawCircle(
            color = colors.card,
            radius = radius,
            center = Offset(cx, cy),
        )
    }
}

/** 设置开关行：左侧标题 + 辅助说明，右侧晴空蓝渐变开关。 */
@Composable
fun LcSwitchRow(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            LcText(
                text = title,
                style = typography.body,
                color = colors.inkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!description.isNullOrEmpty()) {
                LcText(
                    text = description,
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LcSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
