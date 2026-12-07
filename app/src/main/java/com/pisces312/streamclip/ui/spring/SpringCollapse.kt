package com.pisces312.streamclip.ui.spring

import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 卡片展开 / 收起的可打断弹簧动画。
 *
 * ## 特性
 * - 高度用弹簧驱动，带轻微过冲（[SpringSpec.BOUNCY]）；
 * - 展开途中再点一次 → **立刻打断并回卷**，位置与速度连续，不会跳变；
 * - 透明度同步过渡，避免内容突然出现/消失。
 *
 * ## 用法
 * ```kotlin
 * SpringCollapse.toggle(binding.panelAudioOptionsHw)   // 展开/收起切换
 * SpringCollapse.expand(view)
 * SpringCollapse.collapse(view)
 * ```
 */
object SpringCollapse {

    private const val TAG_KEY = -0x4C01

    private class State(
        val spring: SpringValue,
        var expandedHeight: Int = -1
    )

    private fun stateOf(view: View): State {
        (view.getTag(TAG_KEY) as? State)?.let { return it }
        val created = State(SpringValue(0f) { v -> applyHeight(view, v) })
        view.setTag(TAG_KEY, created)
        return created
    }

    private fun applyHeight(view: View, value: Float) {
        val lp = view.layoutParams ?: return
        // roundToInt 而非 toInt：截断会让高度在整数值之间"粘"更久，末段一顿一顿
        val h = value.roundToInt().coerceAtLeast(0)
        if (lp.height != h) {
            lp.height = h
            view.layoutParams = lp
        }
        // 透明度不能跟着高度线性走：线性映射下前半段内容几乎看不见（alpha 很低），
        // 展开看起来像"空一下才出内容"。用 easeOutCubic 让内容尽早可读、末段平滑收尾。
        val full = (view.getTag(TAG_KEY) as? State)?.expandedHeight?.takeIf { it > 0 } ?: 1
        val t = (value / full).coerceIn(0f, 1f)
        view.alpha = 1f - (1f - t).pow(3)
    }

    /** 测量内容自然高度（需在 View 已有宽度后调用）。 */
    private fun measureNaturalHeight(view: View): Int {
        val parent = view.parent as? ViewGroup
        val width = when {
            view.width > 0 -> view.width
            parent != null && parent.width > 0 -> parent.width
            else -> 0
        }
        val wSpec = if (width > 0) {
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        } else {
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        }
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(wSpec, hSpec)
        return view.measuredHeight
    }

    /**
     * 展开。展开途中调用会**打断**当前动画并继续展开（位置/速度连续）。
     */
    fun expand(view: View, spec: SpringSpec = SpringSpec.BOUNCY) {
        val st = stateOf(view)
        val lp = view.layoutParams ?: return

        if (st.expandedHeight <= 0) {
            // 先让 View 可见并测出自然高度
            val savedHeight = lp.height
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            view.layoutParams = lp
            view.isVisible = true
            view.alpha = 0f
            st.expandedHeight = measureNaturalHeight(view).coerceAtLeast(1)
            // 回到当前动画值
            lp.height = st.spring.value.toInt()
            view.layoutParams = lp
        } else {
            view.isVisible = true
        }

        st.spring.to(st.expandedHeight.toFloat(), spec)
    }

    /**
     * 收起。收起途中调用会**打断**当前动画并继续收起。
     * 完全收起后自动置为 [View.GONE]。
     */
    fun collapse(view: View, spec: SpringSpec = SpringSpec.BOUNCY) {
        val st = stateOf(view)
        if (view.layoutParams == null) return
        if (st.expandedHeight <= 0) {
            // 从未展开过：直接隐藏
            view.isVisible = false
            return
        }
        st.spring.to(0f, spec) { final ->
            if (final <= 0.5f) {
                view.isVisible = false
                view.alpha = 1f
                st.spring.set(0f)
                // 复位 alpha，避免下次展开起点异常
                val lp = view.layoutParams
                if (lp != null) {
                    lp.height = 0
                    view.layoutParams = lp
                }
                view.alpha = 1f
            }
        }
    }

    /** 展开/收起切换。 */
    fun toggle(view: View, spec: SpringSpec = SpringSpec.BOUNCY) {
        if (isExpanded(view)) collapse(view, spec) else expand(view, spec)
    }

    /**
     * 当前是否处于展开态（含动画进行中的判断）。
     * 以弹簧目标方向为准：正在展开或已展开即为 true。
     */
    fun isExpanded(view: View): Boolean {
        val st = view.getTag(TAG_KEY) as? State ?: return view.isVisible
        return st.spring.value > (st.expandedHeight / 2f).coerceAtLeast(0.5f)
    }

    /** 内容变化后刷新展开高度缓存（下次展开生效）。 */
    fun invalidate(view: View) {
        (view.getTag(TAG_KEY) as? State)?.expandedHeight = -1
    }
}
