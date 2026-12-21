package com.pisces312.streamclip.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 整数步进滑块（晴空蓝轨道 + 圆形滑块，对应原生 SeekBar 的轻量 Compose 版）。
 * 垂直方向超过 slop 时不消费事件，滚动交给父容器。
 */
@Composable
fun LcSlider(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val curValue = rememberUpdatedState(value)
    val curOnChange = rememberUpdatedState(onValueChange)
    var widthPx by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(range) {
                val slop = viewConfiguration.touchSlop
                val inset = 10.dp.toPx()
                fun xToValue(x: Float): Int {
                    val usable = (widthPx - inset * 2f).coerceAtLeast(1f)
                    val frac = ((x - inset) / usable).coerceIn(0f, 1f)
                    return (range.first + frac * (range.last - range.first)).roundToInt()
                        .coerceIn(range.first, range.last)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downX = down.position.x
                    val downY = down.position.y
                    var dragging = false
                    var cancelled = false
                    var lastValue = curValue.value
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!cancelled) {
                                if (!dragging) {
                                    val v = xToValue(downX)
                                    if (v != lastValue) {
                                        lastValue = v
                                        curOnChange.value(v)
                                    }
                                }
                                change.consume()
                            }
                            break
                        }
                        val dx = change.position.x - downX
                        val dy = change.position.y - downY
                        if (!dragging) {
                            if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                cancelled = true
                                break
                            }
                            if (abs(dx) > slop) dragging = true
                        }
                        if (dragging) {
                            val v = xToValue(change.position.x)
                            if (v != lastValue) {
                                lastValue = v
                                curOnChange.value(v)
                            }
                            change.consume()
                        }
                    }
                }
            },
    ) {
        val inset = 10.dp.toPx()
        val trackHeight = 4.dp.toPx()
        val cy = size.height / 2f
        val start = inset
        val end = (size.width - inset).coerceAtLeast(start + 1f)
        val span = (range.last - range.first).coerceAtLeast(1)
        val frac = ((value - range.first).toFloat() / span).coerceIn(0f, 1f)
        val r = trackHeight / 2f
        drawRoundRect(
            color = colors.switchOff,
            topLeft = Offset(start, cy - r),
            size = Size(end - start, trackHeight),
            cornerRadius = CornerRadius(r, r),
        )
        drawRoundRect(
            color = colors.blue,
            topLeft = Offset(start, cy - r),
            size = Size(((end - start) * frac).coerceAtLeast(trackHeight), trackHeight),
            cornerRadius = CornerRadius(r, r),
        )
        drawCircle(
            color = colors.blue,
            radius = 9.dp.toPx(),
            center = Offset(start + (end - start) * frac, cy),
        )
    }
}

/** 浮点步进滑块（淡入淡出 / 码率 / VBR 质量：支持 0.1 步进与动态区间）。 */
@Composable
fun LcFloatSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 0f,
) {
    val colors = LcTheme.colors
    val curValue = rememberUpdatedState(value)
    val curOnChange = rememberUpdatedState(onValueChange)
    val curRange = rememberUpdatedState(range)
    val curStep = rememberUpdatedState(step)
    var widthPx by remember { mutableFloatStateOf(0f) }

    fun quantize(raw: Float): Float {
        val r = curRange.value
        val st = curStep.value
        val clamped = raw.coerceIn(r.start, r.endInclusive)
        if (st <= 0f) return clamped
        val steps = ((clamped - r.start) / st).roundToInt()
        return (r.start + steps * st).coerceIn(r.start, r.endInclusive)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                val inset = 10.dp.toPx()
                fun xToValue(x: Float): Float {
                    val r = curRange.value
                    val usable = (widthPx - inset * 2f).coerceAtLeast(1f)
                    val frac = ((x - inset) / usable).coerceIn(0f, 1f)
                    return quantize(r.start + frac * (r.endInclusive - r.start))
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downX = down.position.x
                    val downY = down.position.y
                    var dragging = false
                    var cancelled = false
                    var lastValue = curValue.value
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!cancelled) {
                                if (!dragging) {
                                    val v = xToValue(downX)
                                    if (v != lastValue) {
                                        lastValue = v
                                        curOnChange.value(v)
                                    }
                                }
                                change.consume()
                            }
                            break
                        }
                        val dx = change.position.x - downX
                        val dy = change.position.y - downY
                        if (!dragging) {
                            if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                cancelled = true
                                break
                            }
                            if (abs(dx) > slop) dragging = true
                        }
                        if (dragging) {
                            val v = xToValue(change.position.x)
                            if (v != lastValue) {
                                lastValue = v
                                curOnChange.value(v)
                            }
                            change.consume()
                        }
                    }
                }
            },
    ) {
        val inset = 10.dp.toPx()
        val trackHeight = 4.dp.toPx()
        val cy = size.height / 2f
        val start = inset
        val end = (size.width - inset).coerceAtLeast(start + 1f)
        val span = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
        val frac = ((value - range.start) / span).coerceIn(0f, 1f)
        val r = trackHeight / 2f
        drawRoundRect(
            color = colors.switchOff,
            topLeft = Offset(start, cy - r),
            size = Size(end - start, trackHeight),
            cornerRadius = CornerRadius(r, r),
        )
        drawRoundRect(
            color = colors.blue,
            topLeft = Offset(start, cy - r),
            size = Size(((end - start) * frac).coerceAtLeast(trackHeight), trackHeight),
            cornerRadius = CornerRadius(r, r),
        )
        drawCircle(
            color = colors.blue,
            radius = 9.dp.toPx(),
            center = Offset(start + (end - start) * frac, cy),
        )
    }
}
