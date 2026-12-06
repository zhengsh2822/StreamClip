package com.pisces312.streamclip.ui.squircle

import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * G2 连续圆角（Continuous Corner）路径生成器。
 *
 * ## 为什么普通圆角"看起来不行"
 * 普通圆角是一段圆弧：直边曲率 0，圆弧曲率 1/R，**曲率在衔接处突变**，
 * 视觉上能看出"直线撞上圆"的折痕；而且圆弧只占沿边 1.0R，过渡区很短。
 *
 * ## 本方案（iOS Continuous Corner 同构）
 * 每个角由三段组成，**曲率连续变化**：
 * 1. **缓和段**：三次贝塞尔，起点曲率 0（与直边相切且曲率相同），终点曲率 1/R；
 * 2. **圆弧段**：半径 R 的圆弧（贝塞尔拟合，30° 弧误差 < 0.001px）；
 * 3. **缓和段**：第 1 段关于角平分线的镜像。
 *
 * 沿边延伸量取 **L = 1.528665·R**（iOS 连续圆角系数），使 45° 处恰好落在半径 R 的圆上，
 * 圆角观感大小与设计稿数值一致，同时两端过渡平滑无折痕。
 *
 * ## 关键推导（单位半径，角顶点为原点，入边沿 -x，出边沿 +y）
 * 设缓和段转角 θ₁、沿边延伸 L：
 * - 圆弧起点 M₁ = (-1 + sin θ₁, 1 - cos θ₁)
 * - 缓和段贝塞尔 P₀=(-L,0), P₁=(-L+a,0), P₂=(x₂,0), P₃=M₁
 * - P₀P₁P₂ 共线（y=0）⇒ 起点曲率为 0
 * - 终点切线约束 ⇒ x₂ = M₁.x - k·cos θ₁，k = (1-cos θ₁)/sin θ₁
 * - 终点曲率 = 1 约束 ⇒ a = x₂ + L - k²/sin θ₁
 *
 * 全部为解析解，无数值迭代；单位曲线在类加载时一次性预计算。
 */
object SquirclePath {

    /** 沿边延伸系数（iOS 连续圆角取值）。 */
    private const val L_RATIO = 1.528665f

    /** 缓和段转角（弧度）。30° 时缓和段与圆弧段各占一半，过渡最均衡。 */
    private val THETA = (PI / 6).toFloat()

    /** 圆弧段贝塞尔拟合系数：4/3·tan(Δ/4)，Δ 为圆弧转角。 */
    private val ARC_KAPPA = (4.0 / 3.0 * tan((THETA / 4).toDouble())).toFloat()

    // ---- 单位曲线（圆心 (-1,1)、R = 1、角顶点为原点）的三段贝塞尔控制点 ----
    // 段 1：缓和段
    private val s1p1x: Float
    private val s1p2x: Float
    private val s1p3x: Float
    private val s1p3y: Float

    // 段 2：圆弧
    private val s2c1x: Float
    private val s2c1y: Float
    private val s2c2x: Float
    private val s2c2y: Float
    private val s2p3x: Float
    private val s2p3y: Float

    init {
        val sinT = sin(THETA)
        val cosT = cos(THETA)
        val k = (1f - cosT) / sinT

        // 圆弧起点 M₁
        val m1x = -1f + sinT
        val m1y = 1f - cosT

        // 缓和段控制点
        val x2 = m1x - k * cosT
        val a = x2 + L_RATIO - (k * k) / sinT

        s1p1x = -L_RATIO + a
        s1p2x = x2
        s1p3x = m1x
        s1p3y = m1y

        // 圆弧：圆心 (-1,1)，从 φ₁ 转到 φ₂ = φ₁ + (π/2 - 2θ₁)
        val phi1 = THETA - (PI / 2).toFloat()
        val phi2 = phi1 + ((PI / 2).toFloat() - 2f * THETA)

        val p0x = -1f + cos(phi1)
        val p0y = 1f + sin(phi1)
        val p3x = -1f + cos(phi2)
        val p3y = 1f + sin(phi2)

        s2c1x = p0x + ARC_KAPPA * (-sin(phi1))
        s2c1y = p0y + ARC_KAPPA * cos(phi1)
        s2c2x = p3x - ARC_KAPPA * (-sin(phi2))
        s2c2y = p3y - ARC_KAPPA * cos(phi2)
        s2p3x = p3x
        s2p3y = p3y
    }

    /**
     * 生成整个矩形的 G2 连续圆角路径（四角同半径）。
     */
    fun build(path: Path, rect: RectF, radius: Float) {
        build(path, rect.left, rect.top, rect.right, rect.bottom, radius)
    }

    /**
     * 生成整个矩形的 G2 连续圆角路径（四角同半径）。
     */
    fun build(path: Path, left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
        path.reset()
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return

        val shortSide = min(w, h)
        val capsuleR = shortSide / 2f

        // 全圆头（胶囊形）：半径 ≥ 短边一半时，直边段长度为 0，
        // G2 缓和段退化为纯圆弧，必须直接画圆弧 —— 否则会被 L_RATIO 钳制而变成圆角矩形。
        if (radius >= capsuleR - 0.5f) {
            path.addRoundRect(left, top, right, bottom, capsuleR, capsuleR, Path.Direction.CW)
            return
        }

        // 沿边延伸 L·R 不能超过短边的一半，否则相邻角会相互侵入
        val maxR = shortSide / (2f * L_RATIO)
        val r = radius.coerceIn(0f, maxR)
        if (r <= 0.01f) {
            path.addRect(left, top, right, bottom, Path.Direction.CW)
            return
        }

        // 顺时针：上边 → 右上角 → 右边 → 右下角 → 下边 → 左下角 → 左边 → 左上角
        path.moveTo(left + r * L_RATIO, top)
        path.lineTo(right - r * L_RATIO, top)
        corner(path, right, top, r, ROT_NONE)
        path.lineTo(right, bottom - r * L_RATIO)
        corner(path, right, bottom, r, ROT_CW90)
        path.lineTo(left + r * L_RATIO, bottom)
        corner(path, left, bottom, r, ROT_180)
        path.lineTo(left, top + r * L_RATIO)
        corner(path, left, top, r, ROT_CCW90)
        path.close()
    }

    /**
     * 生成带四角独立半径的 G2 连续圆角路径。半径顺序：[左上, 右上, 右下, 左下]。
     */
    fun build(path: Path, rect: RectF, radii: FloatArray) {
        val left = rect.left
        val top = rect.top
        val right = rect.right
        val bottom = rect.bottom
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return

        val maxR = min(w, h) / (2f * L_RATIO)
        val rTL = radii.getOrElse(0) { 0f }.coerceIn(0f, maxR)
        val rTR = radii.getOrElse(1) { 0f }.coerceIn(0f, maxR)
        val rBR = radii.getOrElse(2) { 0f }.coerceIn(0f, maxR)
        val rBL = radii.getOrElse(3) { 0f }.coerceIn(0f, maxR)

        path.reset()
        path.moveTo(left + rTL * L_RATIO, top)
        path.lineTo(right - rTR * L_RATIO, top)
        if (rTR > 0.01f) corner(path, right, top, rTR, ROT_NONE)
        path.lineTo(right, bottom - rBR * L_RATIO)
        if (rBR > 0.01f) corner(path, right, bottom, rBR, ROT_CW90)
        path.lineTo(left + rBL * L_RATIO, bottom)
        if (rBL > 0.01f) corner(path, left, bottom, rBL, ROT_180)
        path.lineTo(left, top + rTL * L_RATIO)
        if (rTL > 0.01f) corner(path, left, top, rTL, ROT_CCW90)
        path.close()
    }

    // ---- 四象限旋转：把「入边 -x、出边 +y」的单位曲线映射到具体角 ----
    private const val ROT_NONE = 0
    private const val ROT_CW90 = 1
    private const val ROT_180 = 2
    private const val ROT_CCW90 = 3

    /**
     * 追加一个角的三段曲线。
     *
     * @param vx,vy 角顶点
     * @param r     半径
     * @param rot   象限旋转
     */
    private fun corner(path: Path, vx: Float, vy: Float, r: Float, rot: Int) {
        // 段 1：缓和段（起点曲率 0 → 终点曲率 1/R）
        cubic(path, vx, vy, r, rot, s1p1x, 0f, s1p2x, 0f, s1p3x, s1p3y)
        // 段 2：圆弧
        cubic(path, vx, vy, r, rot, s2c1x, s2c1y, s2c2x, s2c2y, s2p3x, s2p3y)
        // 段 3：缓和段（第 1 段关于角平分线 y = -x 的镜像）
        cubic(path, vx, vy, r, rot, 0f, -s1p2x, 0f, -s1p1x, 0f, L_RATIO)
    }

    /** 追加一段三次贝塞尔，控制点为相对角顶点的单位坐标。 */
    private fun cubic(
        path: Path,
        vx: Float,
        vy: Float,
        r: Float,
        rot: Int,
        c1x: Float, c1y: Float,
        c2x: Float, c2y: Float,
        ex: Float, ey: Float
    ) {
        val p1x: Float
        val p1y: Float
        val p2x: Float
        val p2y: Float
        val qx: Float
        val qy: Float
        when (rot) {
            ROT_NONE -> { // 右上角：恒等
                p1x = c1x; p1y = c1y; p2x = c2x; p2y = c2y; qx = ex; qy = ey
            }
            ROT_CW90 -> { // 右下角：(x,y) → (-y, x)
                p1x = -c1y; p1y = c1x; p2x = -c2y; p2y = c2x; qx = -ey; qy = ex
            }
            ROT_180 -> { // 左下角：(x,y) → (-x, -y)
                p1x = -c1x; p1y = -c1y; p2x = -c2x; p2y = -c2y; qx = -ex; qy = -ey
            }
            else -> { // 左上角：(x,y) → (y, -x)
                p1x = c1y; p1y = -c1x; p2x = c2y; p2y = -c2x; qx = ey; qy = -ex
            }
        }
        path.cubicTo(vx + p1x * r, vy + p1y * r, vx + p2x * r, vy + p2y * r, vx + qx * r, vy + qy * r)
    }
}
