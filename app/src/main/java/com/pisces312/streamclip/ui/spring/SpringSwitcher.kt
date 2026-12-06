package com.pisces312.streamclip.ui.spring

import android.view.View
import android.view.ViewGroup
import com.pisces312.streamclip.ui.squircle.dp

/**
 * 内容切换器：多个面板叠放在同一容器内，切换时**交叉淡化 + 容器高度单次弹簧过渡**。
 *
 * ## 为什么不用高度伸缩（SpringCollapse）
 * 早期版本让每个面板各自做高度弹簧动画（一个展开、一个收起），实测有三个严重问题：
 * 1. **内容被挤压**：高度动画会压缩子 View，文字挤成一团；
 * 2. **布局跳动**：两个面板高度叠加变化，下方元素（主按钮）位置剧烈跳动；
 * 3. **中间态空白**：两个面板都接近 0 高度时，页面出现大片空白。
 *
 * ## 本方案
 * - 所有面板**保持自然高度**重叠在容器里，容器高度由**单个弹簧**过渡到目标面板高度；
 * - 面板之间用 alpha + 轻微位移做交叉淡化，内容不挤压、不重排；
 * - 下方元素只跟随一次容器高度变化，位置平滑；
 * - 动画途中再次切换会**连续打断**（弹簧从当前值与速度继续）。
 *
 * ## 用法
 * ```kotlin
 * val switcher = SpringSwitcher(container, listOf(panelHw, panelSw))
 * switcher.show(0, animate = false)
 * segmented.onSelected = { switcher.show(it) }
 * ```
 */
class SpringSwitcher(
    private val container: ViewGroup,
    private val panels: List<View>,
    initialIndex: Int = 0
) {

    /** 容器高度弹簧。 */
    private val heightSpring = SpringValue(0f) { v ->
        val lp = container.layoutParams ?: return@SpringValue
        val h = v.toInt().coerceAtLeast(0)
        if (lp.height != h) {
            lp.height = h
            container.layoutParams = lp
        }
    }

    /** 交叉淡化进度：0 = 旧面板完全显示，1 = 新面板完全显示。 */
    private val fadeSpring = SpringValue(1f) { p -> applyFade(p) }

    private var current = -1
    private var fadingOut: List<View> = emptyList()
    private var fadingIn: View? = null

    /** 当前显示的面板索引。 */
    val currentIndex: Int get() = current

    init {
        // 所有面板保持自然高度，叠放在容器内
        panels.forEachIndexed { i, panel ->
            val lp = panel.layoutParams
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            panel.layoutParams = lp
            panel.visibility = if (i == initialIndex) View.VISIBLE else View.GONE
            panel.alpha = if (i == initialIndex) 1f else 0f
        }
        // 容器高度由弹簧驱动，初始取首个面板的自然高度
        container.post {
            val h = measurePanel(panels.getOrNull(initialIndex))
            heightSpring.set(h.toFloat())
            current = initialIndex
        }
    }

    /** 测量面板自然高度。 */
    private fun measurePanel(panel: View?): Int {
        if (panel == null) return 0
        val parent = container.parent as? ViewGroup
        val width = when {
            container.width > 0 -> container.width
            parent != null && parent.width > 0 -> parent.width
            else -> 0
        }
        val wSpec = if (width > 0) {
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        } else {
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        }
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        panel.measure(wSpec, hSpec)
        return panel.measuredHeight.coerceAtLeast(0)
    }

    private fun applyFade(p: Float) {
        val clamped = p.coerceIn(0f, 1f)
        val dy = 6f.dp
        // 旧面板：淡出 + 轻微上移
        fadingOut.forEach { v ->
            v.alpha = 1f - clamped
            v.translationY = -dy * clamped
        }
        // 新面板：淡入 + 从下方轻微上移归位
        fadingIn?.let { v ->
            v.alpha = clamped
            v.translationY = dy * (1f - clamped)
        }
    }

    /**
     * 切换到指定面板。
     *
     * @param animate  是否播放动画；动画途中再次调用会连续打断
     */
    fun show(index: Int, animate: Boolean = true, spec: SpringSpec = SpringSpec.SNAPPY) {
        if (index !in panels.indices || index == current) return

        val next = panels[index]
        // 正在显示的所有面板（含动画进行中的）都作为淡出对象
        val prevs = panels.filterIndexed { i, v -> i != index && v.visibility == View.VISIBLE }

        // 新面板立即可见（alpha 由弹簧驱动）
        next.visibility = View.VISIBLE
        fadingOut = prevs
        fadingIn = next

        val targetH = measurePanel(next)

        if (animate && current >= 0) {
            heightSpring.to(targetH.toFloat(), spec)
            // 从"新面板不可见"开始推进到 1
            fadeSpring.set(0f)
            fadeSpring.to(1f, SpringSpec.GENTLE) {
                // 动画自然结束：隐藏旧面板并归位
                fadingOut.forEach { v ->
                    v.visibility = View.GONE
                    v.alpha = 0f
                    v.translationY = 0f
                }
                fadingOut = emptyList()
                fadingIn = null
            }
        } else {
            heightSpring.set(targetH.toFloat())
            fadeSpring.set(1f)
            panels.forEachIndexed { i, v ->
                v.visibility = if (i == index) View.VISIBLE else View.GONE
                v.alpha = if (i == index) 1f else 0f
                v.translationY = 0f
            }
            fadingOut = emptyList()
            fadingIn = null
        }

        current = index
    }

    /** 内容变化后刷新当前面板高度（下次切换生效）。 */
    fun invalidate() {
        val panel = panels.getOrNull(current) ?: return
        container.post {
            heightSpring.to(measurePanel(panel).toFloat(), SpringSpec.GENTLE)
        }
    }
}
