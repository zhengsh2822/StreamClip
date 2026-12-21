package com.pisces312.streamclip.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.util.ThemeManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * 主题揭示动画规格：丝滑缓出方案（550ms）。
 *
 * - 曲线 `cubic-bezier(0.22, 0.61, 0.36, 1)`（ease-out-cubic）：
 *   相比 expo 缓出不会在最初几十毫秒把圆撑得很大，而是从按钮位置自然放大；
 * - 中途反向打断时按剩余距离等比缩短时长（最短 110ms），保持同样收尾质感。
 */
private const val REVEAL_DURATION_MS = 550
private const val REVEAL_MIN_DURATION_MS = 110
private val RevealEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

/**
 * 主题切换圆形揭示（Compose 应用内状态驱动，可打断）。
 *
 * ## 层次
 * - 圆外：切换前捕获的旧界面快照（PixelCopy；失败时用旧主题画布色），代表旧主题；
 * - 圆内：实时渲染的当前主题界面（跟着 [ThemeManager.darkState] 即时换色）；
 * - 圆半径由同一个 [Animatable] 驱动：展开途中再点主题按钮，[ThemeManager.revealTargetLive]
 *   翻转，动画从当前进度反向收缩 / 再次展开，到达边界后由 [ThemeManager.settleReveal] 结算。
 *
 * ## 结构稳定
 * 内容始终渲染在固定位置的 Box 中（揭示前/中/后不更换父节点），避免切换主题时
 * 销毁重建 LcAppRoot 的 remember 状态；无揭示时绘制层直接透传、不拦截绘制。
 *
 * ## 沉浸式
 * 圆外快照与圆内界面都铺满整屏（含状态栏与小白条/手势条后方），
 * 圆形揭示整屏延伸，不在系统栏位置铺实色条；系统栏图标在动画期间沿用圆外旧主题明暗，
 * 结算时切到最终主题明暗（见 ThemeManager）。
 */
@Composable
fun LcThemeReveal(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val reveal = ThemeManager.revealState
    val targetLive = ThemeManager.revealTargetLive
    // 关键：每次新的揭示（reveal.id）都新建从 0 起步的 Animatable。
    // 不能复用上一次结束时的 1f，否则新揭示的第一帧会以满半径绘制（圆直接很大）。
    val progress = remember(reveal?.id) { Animatable(if (reveal == null) 1f else 0f) }
    val density = LocalDensity.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    // 揭示起点转为本组件局部坐标（起点由 MainActivity 以屏幕坐标传入）
    val localOrigin: Offset? = if (reveal != null) {
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        Offset(reveal.originX - loc[0], reveal.originY - loc[1])
    } else {
        null
    }
    val maxRadius: Float = if (localOrigin != null && boxSize.width > 0 && boxSize.height > 0) {
        // 半径越过最远角点多留一小段余量：避免圆形边界正好压在角落时抗锯齿让底层旧主题
        // 透出，结算瞬间角落闪一下（浅色切深色时左下角最明显）
        val marginPx = with(density) { 2.dp.toPx() }
        hypot(
            max(localOrigin.x, boxSize.width - localOrigin.x),
            max(localOrigin.y, boxSize.height - localOrigin.y),
        ) + marginPx
    } else {
        0f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 圆外：旧主题快照（铺满整屏，含系统栏后方），仅在揭示期间存在
        if (reveal != null) {
            val snapshotImage = remember(reveal.snapshot) { reveal.snapshot?.asImageBitmap() }
            if (snapshotImage != null) {
                Image(
                    bitmap = snapshotImage,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val fallbackColor = Color(ThemeManager.canvasColor(context, reveal.snapshotDark))
                Box(modifier = Modifier.fillMaxSize().background(fallbackColor))
            }
        }

        // 圆内：实时当前主题界面（始终在同一个组合位置，保证状态保活）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { boxSize = it }
                .drawWithContent {
                    val p = progress.value
                    if (reveal == null || localOrigin == null || maxRadius <= 0f || p >= 0.999f) {
                        drawContent()
                    } else if (p > 0f) {
                        val r = maxRadius * p
                        val path = Path().apply {
                            addOval(
                                Rect(
                                    localOrigin.x - r,
                                    localOrigin.y - r,
                                    localOrigin.x + r,
                                    localOrigin.y + r,
                                )
                            )
                        }
                        clipPath(path) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    // p <= 0：圆内不绘制，屏幕只显示圆外旧主题快照
                },
        ) {
            content()
        }
    }

    LaunchedEffect(reveal?.id, localOrigin, maxRadius, targetLive) {
        if (reveal == null || localOrigin == null || maxRadius <= 0f) return@LaunchedEffect
        val target = if (targetLive) 1f else 0f
        val remaining = abs(progress.value - target)
        if (remaining > 0.0005f) {
            // 打断重定向：从当前进度继续，按剩余距离等比缩短时长（最短 110ms）
            val durationMs = max(REVEAL_MIN_DURATION_MS, (REVEAL_DURATION_MS * remaining).toInt())
            progress.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = durationMs, easing = RevealEasing),
            )
        }
        ThemeManager.settleReveal(context, targetLive)
    }
}
