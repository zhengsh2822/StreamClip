package com.pisces312.streamclip.ui.widget

import android.view.MotionEvent
import android.view.View
import com.pisces312.streamclip.ui.spring.SpringSpec
import com.pisces312.streamclip.ui.spring.SpringValue

/**
 * 给普通 View（`ImageButton` 等非 [LcButtonBase] 控件）加弹簧按压反馈。
 *
 * ## 与 LcButtonBase 同一套手感
 * 按下用 [SpringSpec.PRESS] 快速收缩，抬起用 [SpringSpec.BOUNCY] 带过冲回弹。
 * 动画可连续打断：按住不放时反复抬起/按下不会跳变。
 *
 * ## 为什么不消费事件
 * 触摸监听返回 `false`，点击仍由 View 自己的 `OnClickListener` 处理，
 * 只借用 ACTION_DOWN / UP 驱动缩放，不改变任何原有交互逻辑。
 *
 * ## 用法
 * ```kotlin
 * binding.btnThemeToggle.applyPressSpring()
 * ```
 */
fun View.applyPressSpring(scale: Float = 0.92f) {
    val spring = SpringValue(1f) { value ->
        scaleX = value
        scaleY = value
    }

    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit

        override fun onViewDetachedFromWindow(v: View) {
            spring.stop()
        }
    })

    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> spring.to(scale, SpringSpec.PRESS)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> spring.to(1f, SpringSpec.BOUNCY)
        }
        false
    }
}
