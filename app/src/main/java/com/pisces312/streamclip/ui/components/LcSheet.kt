package com.pisces312.streamclip.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.pisces312.streamclip.ui.theme.LcSpring
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.ThemeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 越过展开位后的橡皮筋渐近上限：最多拉出约 12% 行程。 */
private const val SHEET_OVERSCROLL_LIMIT = 0.12f

/** 收起方向松手前允许略微越过收起位（避免硬切）。 */
private const val SHEET_HIDDEN_CLAMP = 1.04f

/** 松手速度限幅（p / s），避免超快甩动造成动画过冲。 */
private const val SHEET_MAX_ANIM_VELOCITY = 14f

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
 * 把拖拽位移映射为面板进度 p（1 隐藏 / 0 展开）：
 * - 展开位以内（raw >= 0）1:1 跟手；
 * - 越过展开位向上（raw < 0）走渐近橡皮筋，初始斜率与 1:1 无缝衔接。
 */
private fun mappedSheetP(startP: Float, dyPx: Float, travelPx: Float): Float {
    if (travelPx <= 0f) return 1f
    val raw = startP + dyPx / travelPx
    if (raw >= 0f) return raw.coerceIn(0f, SHEET_HIDDEN_CLAMP)
    val over = -raw
    return -(over / (1f + over / SHEET_OVERSCROLL_LIMIT))
}

private fun easeOutCubic(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    val inv = 1f - c
    return 1f - inv * inv * inv
}

/**
 * 底部弹出面板骨架。
 *
 * - 青龙同款柔和弹簧入场（[LcSpring.SheetOpen]：ζ=0.78、k=230）与利落退场
 *   （[LcSpring.SheetClose]：ζ=0.73、k=290），面板从屏幕底部滑入，
 *   遮罩 ease-out-cubic 淡入；不做缩放变形，避免拖动时面板边缘露出底层内容造成重影；
 * - 顶部 120dp 热区可按住拖动：展开位以内 1:1 跟手，越界（向上）走渐近橡皮筋；
 *   展开 / 收起途中按住可立刻接住面板，松手继承最近 90ms 速度并统一由弹簧收尾；
 * - 按住拖动时顶部横条加宽变主色作反馈；返回键、点遮罩空白同样触发关闭；
 * - 面板点击自身消费（点面板内空白不会穿透到遮罩关闭）；
 * - 底部避让 = max(系统栏, IME)，默认 40dp 兜底；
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
    var dragging by remember { mutableStateOf(false) }
    var grabActive by remember { mutableStateOf(false) }
    var dragStartP by remember { mutableFloatStateOf(0f) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    // 由拖拽松手触发的关闭动画速度（p / s），供 LaunchedEffect(open=false) 消费
    var pendingVelocity by remember { mutableFloatStateOf(0f) }
    // 行程 = 面板高度 + 底部避让，保证 p=1 时面板完全滑出屏幕
    val travelPx = if (panelHeightPx > 0f) panelHeightPx + bottomInsetPx else screenH
    val travelState = rememberUpdatedState(travelPx)
    val currentOpen = rememberUpdatedState(open)
    val currentOnRequestClose = rememberUpdatedState(onRequestClose)
    val currentOnHidden = rememberUpdatedState(onHidden)

    fun effectiveP(): Float {
        val travel = travelState.value
        return if (dragging) mappedSheetP(dragStartP, dragDy, travel) else frac.value
    }

    /**
     * 拖拽松手后：先把 p 同步到松手位置再启动弹簧，避免跳变；被打断时静默结束。
     * 速度只继承朝目标方向的小幅分量：回弹展开不带向下速度、越界后从零速柔和归位，
     * 避免松手后先“砸一下”或过度上冲。
     */
    suspend fun settleFromDrag(relP: Float, target: Float, velocity: Float, hideAfter: Boolean) {
        try {
            val directedVelocity = when {
                target > 0.5f -> velocity.coerceIn(0f, 2f)
                relP > 0f -> velocity.coerceIn(-0.6f, 0f)
                else -> 0f
            }
            frac.stop()
            frac.snapTo(relP)
            dragging = false
            dragDy = 0f
            val spec = if (target > 0.5f) LcSpring.SheetClose else LcSpring.SheetOpen
            frac.animateTo(target, spec, initialVelocity = directedVelocity)
            if (hideAfter) currentOnHidden.value()
        } catch (_: CancellationException) {
            // 手势再次接住 / 新动画接管：保留当前进度
        }
    }

    fun animateSettle(target: Float, velocity: Float?, hideAfter: Boolean) {
        scope.launch {
            try {
                val spec = if (target > 0.5f) LcSpring.SheetClose else LcSpring.SheetOpen
                if (velocity != null) {
                    frac.animateTo(target, spec, initialVelocity = velocity)
                } else {
                    frac.animateTo(target, spec)
                }
                if (hideAfter) currentOnHidden.value()
            } catch (_: CancellationException) {
            }
        }
    }

    fun requestCloseFromUi() {
        val wasOpen = currentOpen.value
        currentOnRequestClose.value()
        // 父层 open 已是 false（收起途中被接住后又回弹展开）时，本地续播收起
        if (!wasOpen) animateSettle(1f, null, hideAfter = true)
    }

    LaunchedEffect(open) {
        if (dragging) return@LaunchedEffect
        if (open) {
            try {
                frac.animateTo(0f, LcSpring.SheetOpen)
            } catch (_: CancellationException) {
            }
        } else {
            val startVelocity = pendingVelocity
            pendingVelocity = 0f
            try {
                frac.animateTo(1f, LcSpring.SheetClose, initialVelocity = startVelocity.coerceIn(0f, 2f))
                currentOnHidden.value()
            } catch (_: CancellationException) {
            }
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

    BackHandler(enabled = cancelable) { requestCloseFromUi() }

    Box(modifier = Modifier.fillMaxSize()) {
        // 遮罩：点击空白关闭（不可取消时禁用点击）；透明度 ease-out-cubic
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = effectiveP().coerceIn(0f, 1f)
                    alpha = easeOutCubic(1f - p)
                }
                .background(colors.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = cancelable,
                    onClick = { requestCloseFromUi() },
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
                        translationY = effectiveP() * travelState.value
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
                        val dragZone = 120.dp.toPx()
                        val pressZone = 48.dp.toPx()
                        val dismissFling = 560.dp.toPx()
                        val upFling = 260.dp.toPx()
                        val maxReleaseVelocity = 2800.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.position.y > dragZone) return@awaitEachGesture
                            val caught = frac.isRunning
                            if (!caught && frac.value > 0.985f) return@awaitEachGesture
                            var active = caught
                            if (down.position.y <= pressZone) grabActive = true
                            if (caught) {
                                scope.launch { frac.stop() }
                                dragStartP = frac.value
                                dragDy = 0f
                                dragging = true
                                grabActive = true
                                down.consume()
                            }
                            var totalDy = 0f
                            var lastY = down.position.y
                            var lastT = down.uptimeMillis
                            val samples = ArrayList<Pair<Float, Long>>(8)
                            samples.add(0f to down.uptimeMillis)

                            fun release(atTime: Long) {
                                if (!active) return
                                val travel = travelState.value.coerceAtLeast(1f)
                                val relP = mappedSheetP(dragStartP, totalDy, travel)
                                var releaseV = 0f
                                if (samples.size >= 2) {
                                    val newest = samples.last()
                                    val oldest = samples.first()
                                    val dt = ((newest.second - oldest.second) / 1000f)
                                        .coerceAtLeast(0.016f)
                                    releaseV = (newest.first - oldest.first) / dt
                                    if (atTime - newest.second > 110L) releaseV = 0f
                                    releaseV = releaseV.coerceIn(-maxReleaseVelocity, maxReleaseVelocity)
                                }
                                val vNorm = (releaseV / travel)
                                    .coerceIn(-SHEET_MAX_ANIM_VELOCITY, SHEET_MAX_ANIM_VELOCITY)
                                val shouldDismiss = releaseV > dismissFling ||
                                    (releaseV > -upFling && relP > 0.35f)
                                val wasOpen = currentOpen.value
                                grabActive = false
                                scope.launch {
                                    if (shouldDismiss && wasOpen) {
                                        frac.stop()
                                        frac.snapTo(relP)
                                        dragging = false
                                        dragDy = 0f
                                        pendingVelocity = vNorm.coerceAtLeast(0f)
                                        currentOnRequestClose.value()
                                    } else if (shouldDismiss) {
                                        settleFromDrag(relP, 1f, vNorm, hideAfter = true)
                                    } else {
                                        settleFromDrag(relP, 0f, vNorm, hideAfter = false)
                                    }
                                }
                            }

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    if (active) {
                                        change?.consume()
                                        release(change?.uptimeMillis ?: lastT)
                                    } else {
                                        grabActive = false
                                    }
                                    break
                                }
                                val y = change.position.y
                                val dy = y - lastY
                                lastY = y
                                lastT = change.uptimeMillis
                                totalDy += dy
                                if (!active) {
                                    if (abs(totalDy) <= slop) continue
                                    active = true
                                    dragStartP = frac.value
                                    scope.launch { frac.stop() }
                                    dragging = true
                                    grabActive = true
                                }
                                dragDy = totalDy
                                samples.add(totalDy to lastT)
                                while (samples.size > 2 && lastT - samples.first().second > 90L) {
                                    samples.removeAt(0)
                                }
                                change.consume()
                            }
                        }
                    },
            ) {
                SheetGrabber(
                    active = grabActive,
                    modifier = Modifier
                        .padding(top = 10.dp)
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

/** 顶部拖拽指示条：按住拖动时加宽、变主色并轻微加粗。 */
@Composable
private fun SheetGrabber(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val shapes = LcTheme.shapes
    val easing = remember { CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f) }
    val barWidth by animateDpAsState(
        targetValue = if (active) 46.dp else 36.dp,
        animationSpec = tween(durationMillis = 220, easing = easing),
        label = "sheetGrabWidth",
    )
    val barColor by animateColorAsState(
        targetValue = if (active) colors.blue else colors.switchOff,
        animationSpec = tween(durationMillis = 200),
        label = "sheetGrabColor",
    )
    val barScaleY by animateFloatAsState(
        targetValue = if (active) 1.25f else 1f,
        animationSpec = tween(durationMillis = 220, easing = easing),
        label = "sheetGrabScale",
    )
    Box(
        modifier = modifier
            .size(barWidth, 4.dp)
            .graphicsLayer { scaleY = barScaleY }
            .clip(shapes.pill)
            .background(barColor),
    )
}
