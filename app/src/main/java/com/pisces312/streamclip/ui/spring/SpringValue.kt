package com.pisces312.streamclip.ui.spring

import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * 弹簧手感预设。
 *
 * 阻尼比 < 1 时会过冲回弹（设计稿开关用的 `cubic-bezier(0.34,1.56,0.64,1)` 即带过冲），
 * 阻尼比接近 1 时为临界阻尼，收敛干脆不回弹。
 */
enum class SpringSpec(
    val stiffness: Float,
    val dampingRatio: Float
) {
    /** 干脆利落，几乎不回弹 —— 底部面板展开/回收。 */
    SNAPPY(stiffness = 900f, dampingRatio = 0.82f),

    /** 轻微过冲，手感"活" —— 卡片展开/收起、开关滑动。 */
    BOUNCY(stiffness = 520f, dampingRatio = 0.62f),

    /** 柔和舒缓 —— 淡入、位移微调。 */
    GENTLE(stiffness = 300f, dampingRatio = 0.9f),

    /** 极快，用于按压回弹。 */
    PRESS(stiffness = 1400f, dampingRatio = 0.7f)
}

/**
 * 可连续打断的弹簧数值。
 *
 * ## 打断语义
 * 动画进行中再次调用 [to]：
 * - 位置从**当前值**接续（不跳变）；
 * - 速度由 SpringAnimation 自动继承（不归零），因此反向打断时曲线自然回卷；
 * - 也可用 [to] 的 `startVelocity` 显式注入速度（跟手拖拽松手时使用）。
 *
 * 这就是「页面展开回收都可连续打断」的核心：任何时刻都能改目标，动效永不断档。
 *
 * ## 用法
 * ```kotlin
 * val spring = SpringValue(0f) { v -> panel.translationY = v }
 * spring.to(0f, SpringSpec.SNAPPY)      // 展开
 * spring.to(height, SpringSpec.SNAPPY)  // 展开途中打断 → 立刻回卷
 * ```
 */
class SpringValue(
    initial: Float = 0f,
    private val onUpdate: (Float) -> Unit
) {

    private val holder = FloatValueHolder(initial)
    private val animation = SpringAnimation(holder)
    private var endAction: ((Float) -> Unit)? = null

    /** 当前值。 */
    var value: Float = initial
        private set

    /** 当前速度（px/s）。拖拽松手时把它传回 [to] 即可实现速度继承。 */
    var velocity: Float = 0f
        private set

    /** 动画是否正在运行。 */
    val isRunning: Boolean get() = animation.isRunning

    init {
        animation.addUpdateListener { _, v, vel ->
            value = v
            velocity = vel
            onUpdate(v)
        }
        animation.addEndListener { _, _, v, _ ->
            value = v
            velocity = 0f
            endAction?.let { action ->
                endAction = null
                action(v)
            }
        }
    }

    /**
     * 动画到目标值。运行中调用即为**打断**，位置与速度连续。
     *
     * @param target       目标值
     * @param spec         弹簧手感
     * @param startVelocity 注入初速度（px/s）；[Float.NaN] 表示沿用当前速度
     * @param onEnd        本次动画自然结束时回调（被后续 [to] 打断则不触发）
     */
    fun to(
        target: Float,
        spec: SpringSpec = SpringSpec.SNAPPY,
        startVelocity: Float = Float.NaN,
        onEnd: ((Float) -> Unit)? = null
    ) {
        endAction = onEnd
        val force = SpringForce(target)
            .setStiffness(spec.stiffness)
            .setDampingRatio(spec.dampingRatio)
        animation.spring = force
        if (!startVelocity.isNaN()) {
            animation.setStartVelocity(startVelocity)
        }
        animation.animateToFinalPosition(target)
    }

    /** 立刻停止在当前值（保留位置，不回弹）。 */
    fun stop() {
        endAction = null
        animation.cancel()
    }

    /** 无动画直接设值（拖拽跟手时使用）。 */
    fun set(v: Float) {
        if (animation.isRunning) animation.cancel()
        endAction = null
        value = v
        velocity = 0f
        holder.value = v
        onUpdate(v)
    }
}
