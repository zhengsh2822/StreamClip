package com.pisces312.streamclip.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.pisces312.streamclip.util.ThemeManager
import kotlin.math.hypot
import kotlin.math.max

/**
 * 主题切换圆形揭示（Compose 根层实现，替代 ViewAnimationUtils.createCircularReveal）。
 *
 * ## 为什么不用 View 级圆形揭示
 * `createCircularReveal` 作用在 `decorView` 上，与 Compose 的硬件渲染层叠加时，
 * 揭示区域会出现黑色/噪点矩形花屏（真机录屏复现）；且原先先设 `decor INVISIBLE`
 * 再等 preDraw，会拖慢系统栏图标切换，出现短暂浅底白图标。
 *
 * ## 现在做法
 * - 重建后由 [ThemeManager.consumeRevealSpec] 拿到起点（屏幕坐标）与旧主题画布底色；
 * - 外层先铺旧主题画布色（铺满整屏，含状态栏与小白条/手势条后方），
 *   新界面用圆形路径裁剪，半径 420ms FastOutSlowIn 展开——圆形动画是**整屏沉浸式**的，
 *   不在状态栏/导航栏单独铺实色条；
 * - 动画期间系统栏图标沿用旧主题明暗（见 BaseActivity），揭完再切新主题明暗；
 * - 进度在绘制阶段读取（`drawWithContent`），只触发重绘不重组，避免每帧重组整棵界面树。
 */
@Composable
fun LcThemeReveal(content: @Composable () -> Unit) {
    val spec = remember { ThemeManager.consumeRevealSpec() }
    if (spec == null) {
        content()
        return
    }
    val view = LocalView.current
    val context = LocalContext.current
    val progress = remember { Animatable(0f) }
    var origin by remember { mutableStateOf<Offset?>(null) }
    var maxRadius by remember { mutableStateOf(0f) }
    val background = remember { Color(spec.background) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .onGloballyPositioned { coords: LayoutCoordinates ->
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                val localOrigin = Offset(spec.x - loc[0], spec.y - loc[1])
                origin = localOrigin
                val w = coords.size.width.toFloat()
                val h = coords.size.height.toFloat()
                maxRadius = hypot(
                    max(localOrigin.x, w - localOrigin.x),
                    max(localOrigin.y, h - localOrigin.y),
                )
            }
            .drawWithContent {
                val p = progress.value
                if (p >= 1f) {
                    drawContent()
                } else {
                    // 整屏统一裁剪：状态栏与小白条区域同样参与圆形揭示（沉浸式，不铺实色条）
                    val o = origin
                    if (o != null && maxRadius > 0f) {
                        val r = maxRadius * p
                        val path = Path().apply {
                            addOval(Rect(o.x - r, o.y - r, o.x + r, o.y + r))
                        }
                        clipPath(path) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    // 还没完成布局测量（origin/maxRadius 为 0）时只显示旧主题底色
                }
            },
    ) {
        content()
    }

    LaunchedEffect(origin, maxRadius) {
        if (origin != null && maxRadius > 0f) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            // 揭示完成后再把系统栏图标切到新主题明暗（动画期间沿用旧主题，避免撞色）
            val activity = context.findActivity()
            if (activity != null && !activity.isFinishing) {
                val dark = ThemeManager.isDark(activity)
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
}
