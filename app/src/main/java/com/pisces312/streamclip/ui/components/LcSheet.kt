package com.pisces312.streamclip.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.pisces312.streamclip.ui.theme.LcSpring
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.ThemeManager
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 从 Compose Context 中找到宿主 Activity（系统栏图标切换用）。 */
internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 底部弹出面板骨架（对应 View 版 SpringSheet）。
 *
 * - 弹簧入场 / 退场（SNAPPY），面板从屏幕底部滑入，遮罩同步淡入；
 * - 面板顶部 120dp 热区可跟手下拉（向上拖带 0.35 阻尼），松手按速度 / 位移决定
 *   回收或弹簧归位；返回键、点遮罩空白同样触发关闭；
 * - 面板点击自身消费（点面板内空白不会穿透到遮罩关闭）；
 * - 底部避让 = max(系统栏, IME)，默认 40dp 兜底（与 View 版一致）；
 * - 面板高度上限 = 屏幕可用高度 × 92%。
 *
 * @param open              true 展开；父层把它置 false 时播退场动画并在结束后回调 [onHidden]
 * @param onRequestClose    用户手势 / 返回键 / 点遮罩请求关闭（父层负责把 open 置 false）
 * @param onHidden          退场动画结束后回调（父层在此移除该弹层）
 */
@Composable
internal fun LcSheetFrame(
    open: Boolean,
    onRequestClose: () -> Unit,
    onHidden: () -> Unit,
    cancelable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LcTheme.colors
    val shapes = LcTheme.shapes
    val density = LocalDensity.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val screenH = with(density) { config.screenHeightDp.dp.toPx() }
    val maxPanelHeight = config.screenHeightDp.dp * 0.92f
    val navInsetPx = maxOf(
        WindowInsets.systemBars.getBottom(density),
        WindowInsets.ime.getBottom(density),
    ).toFloat()
    val bottomInsetPx = if (navInsetPx > 0f) navInsetPx else with(density) { 40.dp.toPx() }
    val bottomInsetDp = with(density) { bottomInsetPx.toDp() }

    var panelHeightPx by remember { mutableFloatStateOf(0f) }
    // 1 = 完全隐藏（面板在屏幕外），0 = 完全展开
    val frac = remember { Animatable(1f) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    fun effectiveFrac(): Float {
        val h = if (panelHeightPx > 0f) panelHeightPx else screenH
        val damped = if (dragPx < 0f) dragPx * 0.35f else dragPx
        return frac.value + damped / h
    }

    LaunchedEffect(open) {
        if (open) {
            frac.animateTo(0f, LcSpring.Snappy)
        } else {
            val startVelocity = dragVelocity
            dragVelocity = 0f
            dragPx = 0f
            frac.animateTo(1f, LcSpring.Snappy, initialVelocity = startVelocity)
            onHidden()
        }
    }

    // 弹层期间遮罩变暗：系统栏图标统一切为浅色；销毁时按当前主题恢复
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val controller = activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (activity != null && controller != null) {
                val dark = ThemeManager.isDark(activity)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }

    BackHandler(enabled = cancelable) { onRequestClose() }

    Box(modifier = Modifier.fillMaxSize()) {
        // 遮罩：点击空白关闭（不可取消时禁用点击）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - effectiveFrac()).coerceIn(0f, 1f) }
                .background(colors.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = cancelable,
                    onClick = onRequestClose,
                ),
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp)
                    .padding(bottom = bottomInsetDp)
                    .graphicsLayer {
                        val h = if (panelHeightPx > 0f) panelHeightPx else screenH
                        translationY = effectiveFrac() * h
                    }
                    .heightIn(max = maxPanelHeight)
                    .shadow(
                        elevation = 22.dp,
                        shape = shapes.sheet,
                        clip = false,
                        ambientColor = colors.inkPrimary.copy(alpha = 0.16f),
                        spotColor = colors.inkPrimary.copy(alpha = 0.16f),
                    )
                    .clip(shapes.sheet)
                    .background(colors.sheet)
                    .border(1.dp, colors.sheetBorder, shapes.sheet)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .onSizeChanged { panelHeightPx = it.height.toFloat() }
                    .pointerInput(cancelable) {
                        if (!cancelable) return@pointerInput
                        val slop = viewConfiguration.touchSlop
                        val minFling = viewConfiguration.minimumFlingVelocity
                        val dragZone = 120.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.position.y > dragZone) return@awaitEachGesture
                            var dragging = false
                            var totalDy = 0f
                            var lastY = down.position.y
                            var lastT = down.uptimeMillis
                            var velocityPx = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (dragging) {
                                        val h = if (panelHeightPx > 0f) panelHeightPx else screenH
                                        val cur = frac.value + dragPx / h
                                        val shouldDismiss = velocityPx > minFling * 1.5f ||
                                            (velocityPx > -minFling && cur > 0.35f)
                                        dragVelocity = velocityPx / h
                                        change.consume()
                                        scope.launch {
                                            frac.snapTo(frac.value + dragPx / h)
                                            dragPx = 0f
                                            if (shouldDismiss) {
                                                onRequestClose()
                                            } else {
                                                frac.animateTo(0f, LcSpring.Snappy)
                                            }
                                        }
                                    }
                                    break
                                }
                                val y = change.position.y
                                val dy = y - lastY
                                val dt = (change.uptimeMillis - lastT).coerceAtLeast(1L)
                                lastY = y
                                lastT = change.uptimeMillis
                                totalDy += dy
                                if (!dragging) {
                                    if (abs(totalDy) > slop) {
                                        dragging = true
                                        scope.launch { frac.stop() }
                                    } else {
                                        continue
                                    }
                                }
                                val v = dy / dt * 1000f
                                velocityPx = if (velocityPx == 0f) v else velocityPx * 0.6f + v * 0.4f
                                dragPx = totalDy
                                change.consume()
                            }
                        }
                    },
            ) {
                // 拖拽指示条
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .size(36.dp, 4.dp)
                        .clip(shapes.pill)
                        .background(colors.switchOff)
                        .align(Alignment.CenterHorizontally),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
                    content = content,
                )
            }
        }
    }
}
