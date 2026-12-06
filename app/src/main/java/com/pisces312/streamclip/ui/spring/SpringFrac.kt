package com.pisces312.streamclip.ui.spring

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 统一的欠阻尼弹簧（比例 / 索引位置）。
 *
 * 驱动 0..n-1 这类**连续位置值**（tab 索引、导航索引），
 * 采用 **240Hz 子步进**积分，参数对应设计规范的 ζ≈0.74、过冲约 3%。
 *
 * ## 为什么抽出来
 * 顶部可拖 tab 与底部悬浮导航都需要「滑块从一个位置弹到另一个位置」，
 * 之前各写一份导致手感不一致。统一到这里后两端物理完全相同。
 *
 * ## 可打断
 * [to] 保留当前速度改道：动画途中再次调用会**从当前位置与速度继续**奔向新目标，
 * 不跳变、不归零。
 *
 * ## 用法
 * ```kotlin
 * val spring = SpringFrac(0f)
 * spring.to(2f)                 // 奔向 2
 * // 每帧：
 * spring.step(dt)               // 推进
 * spring.isRunning              // 是否还在动
 * spring.value                  // 当前值
 * ```
 */
class SpringFrac(
    initial: Float = 0f,
    private val stiffness: Float = 300f,
    dampingRatio: Float = 0.74f
) {

    /** 当前值。 */
    var value: Float = initial
        private set

    /** 当前速度（单位/秒）。 */
    var velocity: Float = 0f
        private set

    /** 目标值。 */
    var target: Float = initial
        private set

    /** 是否仍在运动。 */
    var isRunning: Boolean = false
        private set

    /** 阻尼系数 c = 2ζ√k。 */
    private val damping = 2f * dampingRatio * sqrt(stiffness)

    /**
     * 奔向目标。默认继承当前速度（可打断改道）。
     */
    fun to(target: Float, inheritVelocity: Boolean = true) {
        this.target = target
        if (!inheritVelocity) velocity = 0f
        isRunning = true
    }

    /** 立即设值并停止（用于初始化 / 静默切换）。 */
    fun set(value: Float) {
        this.value = value
        this.target = value
        velocity = 0f
        isRunning = false
    }

    /** 停止在当前值。 */
    fun cancel() {
        target = value
        velocity = 0f
        isRunning = false
    }

    /**
     * 推进一帧。
     *
     * @param dt 帧间隔（秒）；内部按 240Hz 子步进，避免大步长导致弹簧越界。
     * @return 是否仍在运动
     */
    fun step(dt: Float): Boolean {
        if (!isRunning) return false

        var t = dt
        var px = value
        var pv = velocity
        while (t > 0f) {
            val s = min(SUB_STEP, t)
            val accel = -stiffness * (px - target) - damping * pv
            pv += accel * s
            px += pv * s
            t -= s
        }

        value = px
        velocity = pv

        if (abs(px - target) < SETTLE_VALUE && abs(pv) < SETTLE_VELOCITY) {
            value = target
            velocity = 0f
            isRunning = false
        }
        return isRunning
    }

    private companion object {
        /** 子步进：1/240 秒。 */
        const val SUB_STEP = 1f / 240f

        /** 收敛阈值：位移 0.002 单位、速度 0.02 单位/秒。 */
        const val SETTLE_VALUE = 0.002f
        const val SETTLE_VELOCITY = 0.02f
    }
}
