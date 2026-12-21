package com.pisces312.streamclip.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcTheme
import kotlin.math.abs

/**
 * 自定义截取进度条（Compose 版，对齐 View 版 TrimSeekBar）：
 * 显示 [ 和 ] 两个可拖动圆形手柄，支持点击轨道跳转；白色手柄 + 柔和投影。
 */
@Composable
fun LcTrimSeekBar(
    durationSec: Int,
    startSec: Int,
    endSec: Int,
    onRangeChange: (startSec: Int, endSec: Int, fromUser: Boolean, draggingEnd: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val curStart = rememberUpdatedState(startSec)
    val curEnd = rememberUpdatedState(endSec)
    val curDuration = rememberUpdatedState(durationSec)
    val curOnRangeChange = rememberUpdatedState(onRangeChange)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(Unit) {
                val touchSlop = 21.dp.toPx()
                val inset = 12.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val duration = curDuration.value
                    if (duration <= 0) return@awaitEachGesture
                    val trackStart = inset
                    val trackEnd = (size.width - inset).coerceAtLeast(trackStart + 1f)
                    fun secToX(sec: Int): Float =
                        trackStart + (sec.toFloat() / duration).coerceIn(0f, 1f) * (trackEnd - trackStart)

                    fun xToSec(x: Float): Int =
                        (((x - trackStart) / (trackEnd - trackStart)).coerceIn(0f, 1f) * duration).toInt()

                    val downX = down.position.x
                    val startX = secToX(curStart.value)
                    val endX = secToX(curEnd.value)
                    var marker = when {
                        abs(downX - startX) < touchSlop -> 1
                        abs(downX - endX) < touchSlop -> 2
                        else -> 0
                    }
                    var start = curStart.value
                    var end = curEnd.value
                    if (marker == 0) {
                        val sec = xToSec(downX)
                        if (abs(sec - start) < abs(sec - end)) {
                            start = sec.coerceIn(0, (end - 1).coerceAtLeast(0))
                            marker = 1
                        } else {
                            end = sec.coerceIn(start + 1, duration)
                            marker = 2
                        }
                        curOnRangeChange.value(start, end, true, marker == 2)
                    }
                    if (marker != 0) {
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val sec = xToSec(change.position.x)
                            if (marker == 1) {
                                start = sec.coerceIn(0, (end - 1).coerceAtLeast(0))
                            } else {
                                end = sec.coerceIn(start + 1, duration)
                            }
                            curOnRangeChange.value(start, end, true, marker == 2)
                            change.consume()
                        }
                    }
                }
            },
    ) {
        if (durationSec <= 0) return@Canvas
        val trackHeight = 4.dp.toPx()
        val thumbRadius = 11.dp.toPx()
        val inset = thumbRadius + 1.dp.toPx()
        val trackStart = inset
        val trackEnd = (size.width - inset).coerceAtLeast(trackStart + 1f)
        val cy = size.height / 2f
        val trackTop = cy - trackHeight / 2f
        fun secToX(sec: Int): Float =
            trackStart + (sec.toFloat() / durationSec).coerceIn(0f, 1f) * (trackEnd - trackStart)

        val startX = secToX(startSec)
        val endX = secToX(endSec)
        val radius = trackHeight / 2f
        drawRoundRect(
            color = colors.inset,
            topLeft = Offset(trackStart, trackTop),
            size = Size(trackEnd - trackStart, trackHeight),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawRoundRect(
            color = colors.blue,
            topLeft = Offset(startX, trackTop),
            size = Size((endX - startX).coerceAtLeast(trackHeight), trackHeight),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawMarker(startX, cy, thumbRadius, colors)
        drawMarker(endX, cy, thumbRadius, colors)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarker(
    x: Float,
    cy: Float,
    radius: Float,
    colors: com.pisces312.streamclip.ui.theme.LcColors,
) {
    // 柔和投影：硬件加速下无需 BlurMaskFilter，用偏移半透明圆近似层次
    drawCircle(
        color = Color.Black.copy(alpha = 0.20f),
        radius = radius,
        center = Offset(x, cy + 1.5.dp.toPx()),
    )
    drawCircle(
        color = colors.white,
        radius = radius,
        center = Offset(x, cy),
    )
    drawCircle(
        color = colors.inkPrimary.copy(alpha = 0.08f),
        radius = radius,
        center = Offset(x, cy),
        style = Stroke(width = 1.dp.toPx()),
    )
}
