package com.pisces312.streamclip.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcSpring
import com.pisces312.streamclip.ui.theme.LcTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 顶部组内胶囊 tab（对应 View 版 LcCapsuleNav 的文字形态）。
 *
 * - 白色胶囊 + 1px 描边 + 环境阴影，选中滑块恒为全胶囊；
 * - 文字颜色按「滑块与该项的距离」连续插值（蓝 → 雾岩灰）；
 * - 按住可拖动：滑块跟手、磁性吸附（< 0.18 格）、松手按速度判定跨项 + 弹簧归位；
 * - 垂直方向滑动不消费事件，让父容器滚动接管。
 */
@Composable
fun LcCapsuleTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dragEnabled: Boolean = true,
    height: Dp = 43.dp,
) {
    if (items.isEmpty()) return
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val shape = LcTheme.shapes.pill
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val count = items.size
    val safeSelected = selectedIndex.coerceIn(0, count - 1)

    val frac = remember { Animatable(safeSelected.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var follow by remember { mutableFloatStateOf(safeSelected.toFloat()) }
    val displayFrac = if (dragging) follow else frac.value

    LaunchedEffect(safeSelected) {
        if (!dragging) {
            frac.animateTo(safeSelected.toFloat(), LcSpring.Tab)
        }
    }

    val currentSelected = rememberUpdatedState(safeSelected)
    val currentOnSelect = rememberUpdatedState(onSelect)

    Box(
        modifier = modifier
            .height(height)
            .shadow(
                elevation = 6.dp,
                shape = shape,
                clip = false,
                ambientColor = colors.navShadowAmbient,
                spotColor = colors.navShadowSpot,
            )
            .clip(shape)
            .background(colors.navBg)
            .border(1.dp, colors.navStroke, shape)
            .pointerInput(count, dragEnabled) {
                val innerPad = 3.dp.toPx()
                val slop = 10.dp.toPx()
                val fling = 1000.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val itemW = ((size.width - innerPad * 2f) / count).coerceAtLeast(1f)
                    val downX = down.position.x
                    val downY = down.position.y
                    var isDrag = false
                    var cancelled = false
                    var grabOffset = 0f
                    var velocity = 0f
                    var lastX = downX
                    var lastT = down.uptimeMillis
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!cancelled) {
                                if (isDrag) {
                                    var next = follow.roundToInt()
                                    if (abs(velocity) >= fling) next += if (velocity > 0) 1 else -1
                                    next = next.coerceIn(0, count - 1)
                                    dragging = false
                                    val target = next
                                    val releaseFrac = follow
                                    scope.launch {
                                        frac.snapTo(releaseFrac)
                                        frac.animateTo(target.toFloat(), LcSpring.Tab)
                                    }
                                    if (next != currentSelected.value) {
                                        currentOnSelect.value(next)
                                    }
                                } else {
                                    val idx = ((downX - innerPad) / itemW).toInt().coerceIn(0, count - 1)
                                    if (idx != currentSelected.value) {
                                        currentOnSelect.value(idx)
                                    }
                                }
                                change.consume()
                            }
                            break
                        }
                        val x = change.position.x
                        val y = change.position.y
                        val dx = x - downX
                        val dy = y - downY
                        if (!isDrag && !cancelled) {
                            if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                cancelled = true
                                break
                            }
                            if (dragEnabled && abs(dx) > slop && abs(dx) > abs(dy)) {
                                isDrag = true
                                dragging = true
                                follow = frac.value
                                grabOffset = follow - ((downX - innerPad) / itemW)
                                scope.launch { frac.stop() }
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                        if (isDrag) {
                            val raw = (x - innerPad) / itemW + grabOffset
                            val clamped = raw.coerceIn(0f, (count - 1).toFloat())
                            val nearest = clamped.roundToInt().toFloat()
                            val dist = abs(clamped - nearest)
                            follow = if (dist < 0.18f) {
                                clamped + (nearest - clamped) * (1f - dist / 0.18f) * 0.6f
                            } else {
                                clamped
                            }
                            val dt = (change.uptimeMillis - lastT).coerceAtLeast(1L)
                            val v = (x - lastX) / dt * 1000f
                            velocity = if (velocity == 0f) v else velocity * 0.6f + v * 0.4f
                            lastX = x
                            lastT = change.uptimeMillis
                            change.consume()
                        }
                    }
                }
            }
            .padding(3.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / count
            Box(
                modifier = Modifier
                    .offset { IntOffset((itemWidth.toPx() * displayFrac).roundToInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(colors.navThumb),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, label ->
                    val distance = abs(displayFrac - index).coerceIn(0f, 1f)
                    val textColor = lerp(colors.blue, colors.inkMuted, distance)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LcText(
                            text = label,
                            style = typography.body,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
