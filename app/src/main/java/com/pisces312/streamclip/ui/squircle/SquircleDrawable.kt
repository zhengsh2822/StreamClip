package com.pisces312.streamclip.ui.squircle

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.MaskFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.sin

/**
 * G2 连续圆角（Squircle）背景 Drawable。
 *
 * 相比 XML `<shape>` 的普通圆角，本 Drawable 提供：
 * - **G2 连续圆角**（超椭圆 n=5），与直边衔接处曲率连续，无折痕；
 * - 纯色 / 线性渐变填充（支持任意角度）；
 * - 描边（含虚线）；
 * - 极轻环境阴影（颜色、模糊半径、偏移全可控，替代 Material 默认偏黑的 elevation）。
 *
 * 路径在 [onBoundsChange] 中重建并缓存，绘制时不做重复计算。
 *
 * ## 用法
 * ```kotlin
 * view.background = SquircleDrawable(
 *     fillColor = ContextCompat.getColor(ctx, R.color.lc_card),
 *     radius = 20.dp,
 *     strokeColor = ContextCompat.getColor(ctx, R.color.lc_border),
 *     strokeWidth = 1.dp,
 *     shadowColor = 0x0A0F172A,
 *     shadowBlur = 18.dp,
 *     shadowDy = 4.dp
 * )
 * ```
 */
class SquircleDrawable(
    fillColor: Int = Color.TRANSPARENT,
    radius: Float = 0f
) : Drawable() {

    // ---- 填充 ----
    /** 纯色填充。 */
    var fillColor: Int = fillColor
        set(value) {
            if (field != value) { field = value; invalidateSelf() }
        }

    /** 渐变起点色；为 [Color.TRANSPARENT] 时不启用渐变。 */
    var gradientStart: Int = Color.TRANSPARENT
        set(value) { field = value; rebuildShader(); invalidateSelf() }

    /** 渐变终点色。 */
    var gradientEnd: Int = Color.TRANSPARENT
        set(value) { field = value; rebuildShader(); invalidateSelf() }

    /** 渐变角度（度）。0 = 从左到右，90 = 从上到下，135 = 左上到右下（设计稿主 CTA 用 135）。 */
    var gradientAngle: Float = 135f
        set(value) { field = value; rebuildShader(); invalidateSelf() }

    // ---- 圆角 ----
    /** 统一圆角半径（px）。设置后覆盖 [radii]。 */
    var radius: Float = radius
        set(value) { field = value; radii = null; rebuildPath(); invalidateSelf() }

    /** 四角独立半径 [左上, 右上, 右下, 左下]；为 null 时使用 [radius]。 */
    var radii: FloatArray? = null
        set(value) { field = value; rebuildPath(); invalidateSelf() }

    // ---- 描边 ----
    var strokeColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidateSelf() }

    var strokeWidth: Float = 0f
        set(value) { field = value; rebuildPath(); invalidateSelf() }

    /** 虚线间隔（px）。为 0 时为实线。 */
    var dashInterval: Float = 0f
        set(value) { field = value; rebuildStrokeEffect(); invalidateSelf() }

    var dashPhase: Float = 0f
        set(value) { field = value; rebuildStrokeEffect(); invalidateSelf() }

    // ---- 内发光（已废弃：在纯白卡面上会被看成内阴影）----

    /** 顶部高光色（从顶边向下渐隐）。透明表示不绘制。 */
    var glowTopColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidateSelf() }

    /** 底部内发光色（从底边向上渐隐）。透明表示不绘制。 */
    var glowBottomColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidateSelf() }

    /** 高光带高度（px）。 */
    var glowSize: Float = 0f
        set(value) { field = value; invalidateSelf() }

    // ---- 渐变描边（高光卡片的正确做法：上亮下暗）----
    //
    // 光从上方来 → 卡片上边缘受光（纯白），下边缘背光（淡墨色）。
    // 这样卡片有立体高光感，而**内部完全干净**，不会出现"内阴影"。

    /** 描边顶部颜色。非透明时描边改用垂直渐变。 */
    var strokeTopColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidateSelf() }

    /** 描边底部颜色。 */
    var strokeBottomColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidateSelf() }

    // ---- 阴影 ----
    var shadowColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidateSelf() }

    /** 阴影模糊半径（px）。 */
    var shadowBlur: Float = 0f
        set(value) { field = value; rebuildShadowFilter(); invalidateSelf() }

    /** 阴影纵向偏移（px）。 */
    var shadowDy: Float = 0f
        set(value) { field = value; invalidateSelf() }

    private val path = Path()
    private val shadowPath = Path()
    private val rect = RectF()
    private val insetRect = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        fillPaint.color = fillColor
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rebuildPath()
        rebuildShader()
    }

    private fun rebuildPath() {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return

        // 描边向内收一半，保证描边不溢出 bounds
        val inset = strokeWidth / 2f
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        insetRect.set(
            b.left + inset,
            b.top + inset,
            b.right - inset,
            b.bottom - inset
        )

        val r = radii
        if (r != null) {
            SquirclePath.build(path, insetRect, r)
        } else {
            SquirclePath.build(path, insetRect, radius)
        }

        // 阴影路径（不内收，避免阴影被裁）
        if (shadowColor != Color.TRANSPARENT && shadowBlur > 0f) {
            shadowPath.reset()
            shadowPath.addPath(path)
            shadowPath.offset(0f, shadowDy)
        }
        rebuildShadowFilter()
    }

    private fun rebuildShader() {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        if (gradientStart == Color.TRANSPARENT && gradientEnd == Color.TRANSPARENT) {
            fillPaint.shader = null
            fillPaint.color = fillColor
            return
        }
        // 按角度计算渐变端点，使渐变铺满矩形
        val angle = Math.toRadians(gradientAngle.toDouble())
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val half = (kotlin.math.hypot(b.width().toFloat(), b.height().toFloat()) / 2f)
        val dx = (cos(angle) * half).toFloat()
        val dy = (sin(angle) * half).toFloat()
        fillPaint.shader = LinearGradient(
            cx - dx, cy - dy, cx + dx, cy + dy,
            gradientStart, gradientEnd, Shader.TileMode.CLAMP
        )
    }

    private fun rebuildStrokeEffect() {
        strokePaint.pathEffect = if (dashInterval > 0f) {
            DashPathEffect(floatArrayOf(dashInterval, dashInterval), dashPhase)
        } else {
            null
        }
    }

    private fun rebuildShadowFilter() {
        shadowPaint.maskFilter = if (shadowBlur > 0f) {
            BlurMaskFilter(shadowBlur, BlurMaskFilter.Blur.NORMAL)
        } else {
            null
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return

        // 注意：阴影不在此绘制。Drawable 只能在自己的 bounds 内绘制，
        // 偏移 + 模糊后的阴影会被裁成矩形边界（正是"方形影子"的成因）。
        // 阴影统一由 View.elevation + G2 outlineProvider 承担，见 SquircleExt.applySquircle。

        // 1) 填充层
        if (fillPaint.shader != null || fillColor != Color.TRANSPARENT) {
            canvas.drawPath(path, fillPaint)
        }

        // 2) 内发光：顶部高光带 + 底部内发光（裁剪在圆角内，不溢出）
        if (glowSize > 0f &&
            (glowTopColor != Color.TRANSPARENT || glowBottomColor != Color.TRANSPARENT)
        ) {
            val save = canvas.save()
            canvas.clipPath(path)

            if (glowTopColor != Color.TRANSPARENT) {
                glowPaint.shader = LinearGradient(
                    0f, b.top.toFloat(), 0f, b.top + glowSize,
                    glowTopColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
                )
                canvas.drawRect(
                    b.left.toFloat(), b.top.toFloat(),
                    b.right.toFloat(), b.top + glowSize, glowPaint
                )
            }

            if (glowBottomColor != Color.TRANSPARENT) {
                glowPaint.shader = LinearGradient(
                    0f, b.bottom - glowSize, 0f, b.bottom.toFloat(),
                    Color.TRANSPARENT, glowBottomColor, Shader.TileMode.CLAMP
                )
                canvas.drawRect(
                    b.left.toFloat(), b.bottom - glowSize,
                    b.right.toFloat(), b.bottom.toFloat(), glowPaint
                )
            }

            glowPaint.shader = null
            canvas.restoreToCount(save)
        }

        // 3) 描边层（支持垂直渐变：上亮下暗的高光边）
        if (strokeWidth > 0f &&
            (strokeColor != Color.TRANSPARENT ||
                strokeTopColor != Color.TRANSPARENT ||
                strokeBottomColor != Color.TRANSPARENT)
        ) {
            strokePaint.strokeWidth = strokeWidth
            strokePaint.shader = if (strokeTopColor != Color.TRANSPARENT ||
                strokeBottomColor != Color.TRANSPARENT
            ) {
                LinearGradient(
                    0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
                    strokeTopColor, strokeBottomColor, Shader.TileMode.CLAMP
                )
            } else {
                strokePaint.color = strokeColor
                null
            }
            canvas.drawPath(path, strokePaint)
            strokePaint.shader = null
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        shadowPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        shadowPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Drawable", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
