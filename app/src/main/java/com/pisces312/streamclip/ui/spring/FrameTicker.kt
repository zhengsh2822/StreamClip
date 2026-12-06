package com.pisces312.streamclip.ui.spring

import android.view.Choreographer
import kotlin.math.min

/**
 * 统一的逐帧驱动器。
 *
 * 内部用 [Choreographer] 跟随屏幕刷新率，回调里给出秒级 `dt`；
 * 回调返回 `true` 表示还需要下一帧，返回 `false` 自动停止。
 *
 * ## 为什么需要它
 * 早期顶部 tab 与底部导航各自写了一份 Choreographer 循环，行为不一致。
 * 统一到这里后，所有需要逐帧动画的自定义 View 共用同一套帧循环。
 *
 * ## 用法
 * ```kotlin
 * private val ticker = FrameTicker { dt ->
 *     spring.step(dt)
 *     invalidate()
 *     spring.isRunning      // 返回 false 即停止
 * }
 * ticker.start()
 * ```
 */
class FrameTicker(private val onFrame: (dtSeconds: Float) -> Boolean) {

    private var lastFrameNanos = 0L

    /** 是否正在运行。 */
    var isRunning: Boolean = false
        private set

    /** 启动（已在运行则不重复启动）。 */
    fun start() {
        if (isRunning) return
        isRunning = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    /** 停止。 */
    fun stop() {
        isRunning = false
        lastFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastFrameNanos == 0L) {
                // 首帧给一个 60fps 的估计值，避免积分步长异常
                1f / 60f
            } else {
                // 上限 1/30 秒：卡顿时不至于弹簧一步跳过头
                min((frameTimeNanos - lastFrameNanos) / 1_000_000_000f, 1f / 30f)
            }
            lastFrameNanos = frameTimeNanos

            val needMore = onFrame(dt)

            if (needMore && isRunning) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                isRunning = false
                lastFrameNanos = 0L
            }
        }
    }
}
